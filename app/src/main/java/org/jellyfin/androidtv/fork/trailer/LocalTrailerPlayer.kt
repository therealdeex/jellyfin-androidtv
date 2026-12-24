package org.jellyfin.androidtv.fork.trailer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlin.coroutines.resume

/**
 * Plays a trailer file from the server. Not reported to the server, so trailers never show up as watched.
 *
 * Draws in a [TextureView], which can sit between the backdrop and its scrim, and buffers a few seconds only:
 * the file is on the local network and most previews are cut short.
 */
@OptIn(UnstableApi::class)
class LocalTrailerPlayer(
	context: Context,
	dataSourceFactory: DataSource.Factory,
	private val url: String,
	private val sound: Boolean,
) : TrailerPlayer {
	private val main = Handler(Looper.getMainLooper())
	private var fade: ValueAnimator? = null
	private var videoRatio = 0f

	private val player = ExoPlayer.Builder(context)
		.setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
		.setLoadControl(
			DefaultLoadControl.Builder()
				.setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, START_BUFFER_MS, REBUFFER_MS)
				.setTargetBufferBytes(MAX_BUFFER_BYTES)
				.setPrioritizeTimeOverSizeThresholds(false)
				.build()
		)
		.build()

	override val view = TextureView(context).apply {
		alpha = 0f
		addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> cropToFill() }
	}

	override suspend fun play(onStarted: () -> Unit): PreviewOutcome = suspendCancellableCoroutine { continuation ->
		val watchdog = Runnable {
			Timber.w("Trailer file took too long to start")
			if (continuation.isActive) continuation.resume(PreviewOutcome.RETRY)
		}
		continuation.invokeOnCancellation { main.removeCallbacks(watchdog) }
		main.postDelayed(watchdog, START_TIMEOUT_MS)

		fun finish(outcome: PreviewOutcome) {
			main.removeCallbacks(watchdog)
			if (continuation.isActive) continuation.resume(outcome)
		}

		player.addListener(object : Player.Listener {
			override fun onRenderedFirstFrame() {
				main.removeCallbacks(watchdog)
				view.animate().alpha(1f).setDuration(FADE_MS).start()
				if (sound) fadeIn()
				onStarted()
			}

			override fun onVideoSizeChanged(videoSize: VideoSize) {
				videoRatio = if (videoSize.height == 0) 0f
				else videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
				cropToFill()
			}

			override fun onPlaybackStateChanged(playbackState: Int) {
				if (playbackState == Player.STATE_ENDED) finish(PreviewOutcome.DONE)
			}

			override fun onPlayerError(error: PlaybackException) {
				Timber.w("Trailer file failed: %s", error.errorCodeName)
				finish(outcomeOf(error.errorCode))
			}
		})

		player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
			.setMaxVideoSize(MAX_WIDTH, MAX_HEIGHT)
			.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
			.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !sound)
			.build()
		if (sound) {
			val attributes = AudioAttributes.Builder()
				.setUsage(C.USAGE_MEDIA)
				.setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
				.build()
			player.setAudioAttributes(attributes, true)
		}
		player.volume = 0f
		player.setVideoTextureView(view)
		player.setMediaItem(MediaItem.fromUri(url))
		player.playWhenReady = true
		player.prepare()
	}

	override fun togglePause() {
		player.playWhenReady = !player.playWhenReady
	}

	override fun release() {
		fade?.cancel()
		view.animate().cancel()
		player.release()
	}

	private fun fadeIn() {
		if (fade != null) return
		fade = ValueAnimator.ofFloat(0f, 1f).apply {
			duration = SOUND_FADE_MS
			addUpdateListener { player.volume = it.animatedValue as Float }
			start()
		}
	}

	/** A TextureView stretches the video to its bounds. Trailers in other ratios are cropped like the backdrop. */
	private fun cropToFill() {
		if (videoRatio <= 0f || view.width == 0 || view.height == 0) return
		val (scaleX, scaleY) = cropScale(videoRatio, view.width.toFloat() / view.height)
		view.setTransform(Matrix().apply { setScale(scaleX, scaleY, view.width / 2f, view.height / 2f) })
	}

	private companion object {
		private const val MIN_BUFFER_MS = 3_000
		private const val MAX_BUFFER_MS = 10_000
		private const val START_BUFFER_MS = 500
		private const val REBUFFER_MS = 1_500
		private const val MAX_BUFFER_BYTES = 12 * 1024 * 1024
		private const val START_TIMEOUT_MS = 8_000L
		private const val FADE_MS = 500L
		private const val SOUND_FADE_MS = 1_200L
		private const val MAX_WIDTH = 1920
		private const val MAX_HEIGHT = 1080
	}
}

/** How much to scale a video that was stretched to a view, so that it fills the view undistorted. */
internal fun cropScale(videoRatio: Float, viewRatio: Float): Pair<Float, Float> =
	if (videoRatio > viewRatio) videoRatio / viewRatio to 1f
	else 1f to viewRatio / videoRatio

@OptIn(UnstableApi::class)
internal fun outcomeOf(errorCode: Int): PreviewOutcome = when (errorCode) {
	PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
	PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
	PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
	PlaybackException.ERROR_CODE_TIMEOUT,
	// Decoders are shared with the rest of the system, so they can be busy for a moment
	PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> PreviewOutcome.RETRY

	else -> PreviewOutcome.UNAVAILABLE
}
