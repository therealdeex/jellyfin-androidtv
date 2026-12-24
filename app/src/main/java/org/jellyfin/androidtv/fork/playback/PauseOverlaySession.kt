package org.jellyfin.androidtv.fork.playback

import android.content.Context
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.primaryImage
import org.jellyfin.androidtv.util.sdk.getDisplayName
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID

class PauseOverlaySession(
	private val context: Context,
	private val scope: CoroutineScope,
	private val api: ApiClient,
) {
	private val _ui = MutableStateFlow(PauseOverlayUi())
	val ui: StateFlow<PauseOverlayUi> = _ui.asStateFlow()

	var playbackControllerProvider: (() -> PlaybackController?)? = null
	var controlsVisibleProvider: (() -> Boolean)? = null
	var nextCardVisibleProvider: (() -> Boolean)? = null
	var uiEnabledProvider: (() -> Boolean)? = null
	var onUiChanged: ((PauseOverlayUi) -> Unit)? = null

	private var pollJob: Job? = null
	private var loadJob: Job? = null
	private var loadedItemId: UUID? = null
	private var dismissedThisPause = false
	private var cardConsumedDown = false
	private var cachedCast: List<PauseCastUi> = emptyList()
	private var cachedChapters: List<PauseChapterUi> = emptyList()

	init {
		PauseOverlayKeyRouter.register(this) { event -> handleRemoteKey(event.keyCode, event.action, event.repeatCount) }
		pollJob = scope.launch(Dispatchers.Main) {
			while (isActive) {
				tick()
				delay(350)
			}
		}
	}

	fun close() {
		pollJob?.cancel()
		loadJob?.cancel()
		PauseOverlayKeyRouter.clear(this)
		onUiChanged = null
	}

	private fun tick() {
		val pc = playbackControllerProvider?.invoke()
		if (pc == null) {
			hideIfVisible()
			return
		}

		val isPaused = pc.isPaused
		if (!isPaused) dismissedThisPause = false

		val item = pc.currentlyPlayingItem
		if (item != null && item.id != loadedItemId) {
			loadedItemId = item.id
			dismissedThisPause = false
			cachedCast = emptyList()
			cachedChapters = emptyList()
			loadMetadata(item.id)
		}

		val duration = pc.duration
		val position = pc.currentPosition.coerceAtLeast(0L)
		val visible = shouldShowPauseOverlay(
			uiEnabled = uiEnabledProvider?.invoke() == true,
			isPaused = isPaused,
			isLiveTv = pc.isLiveTv,
			durationMs = duration,
			positionMs = position,
			controlsVisible = controlsVisibleProvider?.invoke() == true,
			nextCardVisible = nextCardVisibleProvider?.invoke() == true,
			dismissedThisPause = dismissedThisPause,
		)

		if (!visible) {
			hideIfVisible()
			return
		}

		val title = item?.let {
			if (it.type == BaseItemKind.EPISODE && !it.seriesName.isNullOrBlank()) "${it.seriesName} — ${it.name.orEmpty()}" else it.getDisplayName(context)
		}.orEmpty()
		val subtitle = item?.productionYear?.let { it.toString() }.orEmpty()

		emit(
			_ui.value.copy(
				visible = true,
				title = title,
				subtitle = subtitle,
				cast = cachedCast,
				chapters = cachedChapters,
				focusedIndex = _ui.value.focusedIndex.coerceIn(0, cachedChapters.size),
			)
		)
	}

	private fun hideIfVisible() {
		if (_ui.value.visible) emit(_ui.value.copy(visible = false))
	}

	private fun emit(value: PauseOverlayUi) {
		_ui.value = value
		onUiChanged?.invoke(value)
	}

	fun dismiss() {
		dismissedThisPause = true
		emit(_ui.value.copy(visible = false))
	}

	fun select(index: Int) {
		val pc = playbackControllerProvider?.invoke()
		if (pc == null || !_ui.value.visible) return
		dismiss()
		if (index <= 0) {
			if (pc.isPaused) pc.playPause()
		} else {
			val chapter = cachedChapters.getOrNull(index - 1) ?: return
			pc.seek(chapter.startMs)
			if (pc.isPaused) pc.playPause()
		}
	}

	private fun handleRemoteKey(keyCode: Int, action: Int, repeatCount: Int): Boolean {
		if (action == KeyEvent.ACTION_UP) {
			val consumed = cardConsumedDown
			cardConsumedDown = false
			return consumed
		}
		if (action != KeyEvent.ACTION_DOWN) return false
		if (!_ui.value.visible || controlsVisibleProvider?.invoke() == true) return false

		return when (keyCode) {
			KeyEvent.KEYCODE_DPAD_LEFT -> {
				emit(_ui.value.copy(focusedIndex = nextPauseFocus(_ui.value.focusedIndex, _ui.value.chapters.size, -1)))
				true
			}
			KeyEvent.KEYCODE_DPAD_RIGHT -> {
				emit(_ui.value.copy(focusedIndex = nextPauseFocus(_ui.value.focusedIndex, _ui.value.chapters.size, 1)))
				true
			}
			KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
			KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
				if (repeatCount == 0) select(_ui.value.focusedIndex)
				true
			}
			else -> false
		}.also { handled -> cardConsumedDown = handled }
	}

	private fun loadMetadata(itemId: UUID) {
		loadJob?.cancel()
		loadJob = scope.launch(Dispatchers.IO) {
			try {
				val item = api.itemsApi.getItems(
					GetItemsRequest(
						ids = listOf(itemId),
						fields = listOf(ItemFields.CHAPTERS, ItemFields.PEOPLE, ItemFields.OVERVIEW),
					)
				).content.items.firstOrNull() ?: return@launch
				if (item.id != loadedItemId) return@launch

				val cast = item.people.orEmpty()
					.filter { it.name != null }
					.let { people -> people.filter { it.type == PersonKind.ACTOR }.ifEmpty { people } }
					.take(8)
					.map { p ->
						PauseCastUi(
							id = p.id.toString(),
							name = p.name.orEmpty(),
							role = p.role,
							imageUrl = p.primaryImage?.getUrl(api, maxHeight = 120),
						)
					}

				val chapters = item.chapters.orEmpty().mapIndexed { index, ch ->
					PauseChapterUi(
						startMs = ch.startPositionTicks / 10_000L,
						name = ch.name?.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}",
						timeLabel = formatChapterTime(ch.startPositionTicks / 10_000L),
						imageUrl = ch.imageTag?.let { api.imageApi.getItemImageUrl(
							itemId = item.id,
							imageType = ImageType.CHAPTER,
							maxWidth = 240,
							maxHeight = 135,
							tag = ch.imageTag,
							imageIndex = index,
						) }
					)
				}

				withContext(Dispatchers.Main) {
					if (item.id == loadedItemId) {
						cachedCast = cast
						cachedChapters = chapters
						if (_ui.value.visible) emit(_ui.value.copy(cast = cast, chapters = chapters, focusedIndex = 0))
					}
				}
			} catch (_: Exception) {
				// Cast and chapters are optional decoration; pause overlay still offers Resume
			}
		}
	}
}
