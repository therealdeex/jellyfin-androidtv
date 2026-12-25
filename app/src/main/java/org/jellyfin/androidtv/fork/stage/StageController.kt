package org.jellyfin.androidtv.fork.stage

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.getSystemService
import androidx.media3.datasource.HttpDataSource
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.data.service.BackgroundService
import org.jellyfin.androidtv.fork.memory.DeviceMemory
import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.androidtv.fork.preference.TrailerPreviewMode
import org.jellyfin.androidtv.fork.trailer.LocalTrailerPlayer
import org.jellyfin.androidtv.fork.trailer.PreviewOutcome
import org.jellyfin.androidtv.fork.trailer.TrailerPlayer
import org.jellyfin.androidtv.fork.trailer.TrailerRepository
import org.jellyfin.androidtv.fork.trailer.TrailerSource
import org.jellyfin.androidtv.fork.trailer.YouTubeTrailerPlayer
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.BackdropBehavior
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.util.apiclient.JellyfinImage
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemBackdropImages
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentBackdropImages
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber
import java.util.UUID

/** Where the art and trailer go, see [StageMetrics]. */
enum class StageLayout {
	/** Across the top right with the title on the left, above the rows. */
	HERO,

	/** Like [HERO], but the screen shows the title itself. */
	DETAILS,

	/** A picture and the title next to a grid of posters. */
	PANE,
}

data class StageArt(val url: String?, val image: ImageBitmap?, val ambient: Color)

enum class StagePlayback { IDLE, LOADING, FILE, YOUTUBE }

/** The views the players are put in, owned by [StageBackground]. */
class StageHosts(val file: FrameLayout, val youTube: FrameLayout)

/**
 * The backdrop, details and trailer of the title that has the focus. There is one stage for the whole app, drawn
 * behind the screens, so there is never more than one full size image and one trailer player, and a trailer keeps
 * playing when its title is opened.
 *
 * Screens use it through a [StageBinding]. Main thread only.
 */
@Suppress("LongParameterList", "TooManyFunctions")
class StageController(
	private val context: Context,
	private val api: ApiClient,
	private val imageLoader: ImageLoader,
	private val trailers: TrailerRepository,
	private val forkPreferences: ForkPreferences,
	private val userPreferences: UserPreferences,
	private val mediaManager: MediaManager,
	private val backgroundService: BackgroundService,
	private val dataSourceFactory: HttpDataSource.Factory,
	interactionTracker: InteractionTrackerViewModel,
) {
	private data class Preview(val itemId: UUID, val fullScreen: Boolean = false)

	private val main = Handler(Looper.getMainLooper())

	// Immediate, so a player is gone before the code that ended its preview continues
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	private val activityManager = context.getSystemService<ActivityManager>()

	private val _layout = MutableStateFlow<StageLayout?>(null)
	private val _subject = MutableStateFlow<StageSubject?>(null)
	private val _art = MutableStateFlow<StageArt?>(null)
	private val _playback = MutableStateFlow(StagePlayback.IDLE)
	private val _fullScreen = MutableStateFlow(false)
	private val _obscured = MutableStateFlow(false)

	/** Null while the current screen doesn't use the stage. */
	val layout: StateFlow<StageLayout?> = _layout.asStateFlow()
	val subject: StateFlow<StageSubject?> = _subject.asStateFlow()
	val art: StateFlow<StageArt?> = _art.asStateFlow()
	val playback: StateFlow<StagePlayback> = _playback.asStateFlow()

	/** The trailer covers the whole screen, the screen in front of it is hidden. */
	val fullScreen: StateFlow<Boolean> = _fullScreen.asStateFlow()

	/** The screen scrolled over the stage. */
	val obscured: StateFlow<Boolean> = _obscured.asStateFlow()

	private val preview = MutableStateFlow<Preview?>(null)
	private val hosts = MutableStateFlow<StageHosts?>(null)
	private val windowFocused = MutableStateFlow(false)
	private var owner: StageBinding? = null
	private var artJob: Job? = null
	private var player: TrailerPlayer? = null
	private var onFullScreenUnavailable: (() -> Unit)? = null
	private var pausedUntil = 0L
	private var visits = 0

	init {
		val allowed = combine(hosts, windowFocused, interactionTracker.visible, _obscured) { hosts, focused, screensaver, obscured ->
			hosts.takeIf { focused && !screensaver && !obscured }
		}
		scope.launch {
			combine(preview, allowed) { preview, hosts -> preview to hosts }
				.distinctUntilChanged()
				// Ends and releases the previous trailer before starting the next
				.collectLatest { (preview, hosts) -> if (preview != null && hosts != null) play(preview, hosts) }
		}
	}

	// Drawing side

	fun attach(hosts: StageHosts) {
		this.hosts.value = hosts
	}

	fun detach(hosts: StageHosts) {
		if (this.hosts.value === hosts) this.hosts.value = null
	}

	/** Dialogs, menus and other apps take the window focus, a trailer must not play below them. */
	fun setWindowFocused(focused: Boolean) {
		if (!focused && _fullScreen.value) closeFullScreen()
		windowFocused.value = focused
	}

	// Screen side

	/**
	 * Hand the stage to a screen. A trailer goes on if the screen is about to show the same title, [expected].
	 */
	internal fun enter(binding: StageBinding, expected: UUID?) {
		owner = binding
		visits++
		// Not visible behind the stage, so free it
		backgroundService.clearBackgrounds()
		if (expected == null || _subject.value?.item?.id != expected) {
			preview.value = null
			_subject.value = null
		}
		_obscured.value = false
		_layout.value = binding.layout
	}

	internal fun leave(binding: StageBinding) {
		// The next screen, or this one again, enters in the same frame. Wait for it, so there's no gap between the two.
		val visit = visits
		main.post {
			if (owner !== binding || visits != visit) return@post
			owner = null
			artJob?.cancel()
			preview.value = null
			_fullScreen.value = false
			_layout.value = null
			_subject.value = null
			_art.value = null
		}
	}

	internal fun show(binding: StageBinding, subject: StageSubject?, allowPreview: Boolean) {
		if (owner !== binding) return
		val item = subject?.item
		// The same title again is a refresh, its trailer goes on or was already shown
		val refreshed = item != null && item.id == _subject.value?.item?.id
		_subject.value = subject
		if (!refreshed) preview.value = item?.takeIf { allowPreview && trailers.supports(it) }?.let { Preview(it.id) }

		loadArt(item)
	}

	internal fun setObscured(binding: StageBinding, obscured: Boolean) {
		if (owner === binding) _obscured.value = obscured
	}

	/** Play the trailer of the current title over the whole screen, with sound. */
	internal fun playFullScreen(binding: StageBinding, itemId: UUID, onUnavailable: () -> Unit) {
		if (owner !== binding) return
		onFullScreenUnavailable = onUnavailable
		_fullScreen.value = true
		preview.value = Preview(itemId, fullScreen = true)
	}

	/** Back to the screen that was hidden by the trailer. */
	fun closeFullScreen() {
		onFullScreenUnavailable = null
		preview.value = null
		_fullScreen.value = false
	}

	/** While a trailer covers the screen it gets every key except volume. Returns whether [event] was used. */
	fun handleKey(event: KeyEvent): Boolean {
		if (!_fullScreen.value) return false
		when (event.keyCode) {
			KeyEvent.KEYCODE_VOLUME_UP,
			KeyEvent.KEYCODE_VOLUME_DOWN,
			KeyEvent.KEYCODE_VOLUME_MUTE -> return false

			KeyEvent.KEYCODE_BACK,
			KeyEvent.KEYCODE_ESCAPE,
			KeyEvent.KEYCODE_MEDIA_STOP -> if (event.action == KeyEvent.ACTION_UP) closeFullScreen()

			KeyEvent.KEYCODE_DPAD_CENTER,
			KeyEvent.KEYCODE_ENTER,
			KeyEvent.KEYCODE_SPACE,
			KeyEvent.KEYCODE_MEDIA_PLAY,
			KeyEvent.KEYCODE_MEDIA_PAUSE,
			KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) player?.togglePause()
		}
		return true
	}

	// Art

	private fun loadArt(item: BaseItemDto?) {
		artJob?.cancel()
		val image = item?.stageImage
		val size = StageMetrics.artSize(context)
		val url = image?.getUrl(api, maxWidth = size.width)
			.takeIf { userPreferences[UserPreferences.backdropBehavior] != BackdropBehavior.DISABLED }
		val ambient = ambientColor(image?.blurHash)
		if (url != null && url == _art.value?.url) return

		artJob = scope.launch {
			// Skip the titles that are only passed
			delay(ART_DELAY_MS)
			val bitmap = url?.let {
				imageLoader.execute(ImageRequest.Builder(context).data(it).size(size.width, size.height).build()).image?.toBitmap()
			}
			_art.value = StageArt(url, bitmap?.asImageBitmap(), ambient)
		}
	}

	// Trailers

	private suspend fun play(preview: Preview, hosts: StageHosts) {
		val mode = forkPreferences[ForkPreferences.trailerPreview]
		if (!preview.fullScreen) {
			if (mode == TrailerPreviewMode.OFF || activityManager?.isLowRamDevice == true) return
			delay(FOCUS_DWELL_MS)
			if (SystemClock.elapsedRealtime() < pausedUntil) return
		}

		// The user's own music goes first
		val sound = (preview.fullScreen || mode == TrailerPreviewMode.SOUND) && !mediaManager.isPlayingAudio
		val giveUpAt = SystemClock.elapsedRealtime() + SEARCH_TIME_MS
		val played = trailers.find(preview.itemId).take(MAX_SOURCES)
			.any { SystemClock.elapsedRealtime() < giveUpAt && play(it, sound, hosts) }

		if (preview.fullScreen) {
			val onUnavailable = onFullScreenUnavailable.takeIf { !played }
			closeFullScreen()
			onUnavailable?.invoke()
		} else {
			// Once is enough, also after a dialog
			this.preview.value = null
		}
	}

	/** Plays [source] with one retry, returns whether it played. */
	private suspend fun play(source: TrailerSource, sound: Boolean, hosts: StageHosts): Boolean {
		repeat(ATTEMPTS) { attempt ->
			if (attempt > 0) delay(RETRY_DELAY_MS)
			if (source is TrailerSource.YouTube) {
				// Images of rows that scrolled away, so there is less to swap for the WebView
				if (DeviceMemory.isSwapLow()) DeviceMemory.releaseImages(imageLoader)
				if (!hasMemoryForWebView()) return false
			}
			when (attempt(source, sound, hosts)) {
				PreviewOutcome.DONE -> return true
				PreviewOutcome.RETRY -> Unit
				PreviewOutcome.UNAVAILABLE -> {
					trailers.markUnavailable(source)
					return false
				}
			}
		}
		return false
	}

	// Providers throw different RuntimeException subclasses when there's no usable WebView
	@Suppress("TooGenericExceptionCaught")
	private suspend fun attempt(source: TrailerSource, sound: Boolean, hosts: StageHosts): PreviewOutcome {
		val host = if (source is TrailerSource.Local) hosts.file else hosts.youTube
		val player = try {
			when (source) {
				is TrailerSource.Local -> LocalTrailerPlayer(
					context = host.context,
					dataSourceFactory = dataSourceFactory,
					url = api.videosApi.getVideoStreamUrl(itemId = source.itemId, mediaSourceId = source.mediaSourceId, static = true),
					sound = sound,
				)

				is TrailerSource.YouTube -> YouTubeTrailerPlayer(host.context, source.videoId, sound)
			}
		} catch (error: RuntimeException) {
			Timber.w(error, "Unable to create a trailer player")
			return PreviewOutcome.UNAVAILABLE
		}

		val memoryWatcher = scope.launch { watchMemory() }
		this.player = player
		try {
			_playback.value = StagePlayback.LOADING
			host.addView(player.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
			return player.play(onStarted = {
				Timber.d("Playing trailer %s", source)
				_playback.value = if (source is TrailerSource.Local) StagePlayback.FILE else StagePlayback.YOUTUBE
			})
		} finally {
			this.player = null
			memoryWatcher.cancel()
			host.removeView(player.view)
			player.release()
			_playback.value = StagePlayback.IDLE
		}
	}

	private fun memoryInfo() = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }

	/** Don't push the rest of the system out of memory for a preview. */
	private fun hasMemoryForWebView(): Boolean {
		val info = memoryInfo()
		val enough = !info.lowMemory && info.availMem >= info.threshold + WEB_VIEW_MEMORY
		if (!enough) Timber.i("Not enough memory for a YouTube trailer, %d MB available", info.availMem / BYTES_PER_MB)
		return enough
	}

	/**
	 * Stops the trailer when memory stays low. Asks for it instead of using ComponentCallbacks2: Fire TV sticks report
	 * critical memory for a moment whenever a WebView starts, and Android 14 and later report nothing.
	 *
	 * Low swap is no reason to stop: it is normal on those sticks, and Android closes unused apps for it first.
	 */
	private suspend fun watchMemory() {
		var low = 0
		while (low < MEMORY_CHECKS) {
			delay(MEMORY_CHECK_MS)
			low = if (memoryInfo().lowMemory) low + 1 else 0
		}
		Timber.i("Memory is low, no trailers for a minute")
		pausedUntil = SystemClock.elapsedRealtime() + MEMORY_PAUSE_MS
		if (_fullScreen.value) closeFullScreen() else preview.value = null
	}

	/** The backdrop, or the still of an episode without one. */
	private val BaseItemDto.stageImage: JellyfinImage?
		get() = itemBackdropImages.firstOrNull()
			?: parentBackdropImages.firstOrNull()
			?: itemImages[ImageType.PRIMARY]?.takeIf { (it.aspectRatio ?: 0f) >= MIN_ART_RATIO }

	private companion object {
		private const val MIN_ART_RATIO = 1.5f
		private const val ART_DELAY_MS = 180L
		private const val FOCUS_DWELL_MS = 1_200L
		private const val ATTEMPTS = 2

		// Every YouTube attempt starts a WebView, and YouTube refuses devices that try a lot
		private const val MAX_SOURCES = 4
		private const val SEARCH_TIME_MS = 30_000L
		private const val RETRY_DELAY_MS = 1_500L
		private const val MEMORY_PAUSE_MS = 60_000L
		private const val MEMORY_CHECK_MS = 3_000L
		private const val MEMORY_CHECKS = 2
		private const val BYTES_PER_MB = 1024L * 1024

		// On top of the point where Android starts to close other apps. A WebView takes more, but Android can swap and
		// watchMemory() stops it when that isn't enough.
		private const val WEB_VIEW_MEMORY = 100 * BYTES_PER_MB
	}
}
