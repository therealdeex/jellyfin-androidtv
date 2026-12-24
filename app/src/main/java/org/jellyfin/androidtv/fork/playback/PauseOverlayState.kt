package org.jellyfin.androidtv.fork.playback

import android.view.KeyEvent

data class PauseCastUi(
	val id: String,
	val name: String,
	val role: String?,
	val imageUrl: String?,
)

data class PauseChapterUi(
	val startMs: Long,
	val name: String,
	val timeLabel: String,
	val imageUrl: String?,
)

data class PauseOverlayUi(
	val visible: Boolean = false,
	val title: String = "",
	val subtitle: String = "",
	val cast: List<PauseCastUi> = emptyList(),
	val chapters: List<PauseChapterUi> = emptyList(),
	/** 0 = Resume button, 1..chapters.size = chapter cards. */
	val focusedIndex: Int = 0,
)

fun shouldShowPauseOverlay(
	uiEnabled: Boolean,
	isPaused: Boolean,
	isLiveTv: Boolean,
	durationMs: Long,
	positionMs: Long,
	controlsVisible: Boolean,
	nextCardVisible: Boolean,
	dismissedThisPause: Boolean,
): Boolean = uiEnabled &&
	isPaused &&
	!isLiveTv &&
	durationMs > 0L &&
	positionMs in 5_000L until durationMs &&
	!controlsVisible &&
	!nextCardVisible &&
	!dismissedThisPause

fun nextPauseFocus(current: Int, chapterCount: Int, delta: Int): Int =
	(current + delta).coerceIn(0, chapterCount.coerceAtLeast(0))

fun formatChapterTime(ms: Long): String {
	val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
	val hours = totalSeconds / 3600
	val minutes = (totalSeconds % 3600) / 60
	val seconds = totalSeconds % 60
	return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

/**
 * Routes player keys to the pause overlay before the leanback overlay or player surface consumes them,
 * and owns screen Back when the pause overlay is open. Mirrors NextEpisodeCardKeyRouter.
 */
object PauseOverlayKeyRouter {
	@Volatile
	private var owner: Any? = null

	@Volatile
	private var handler: ((android.view.KeyEvent) -> Boolean)? = null

	fun register(owner: Any, handler: (android.view.KeyEvent) -> Boolean) {
		this.owner = owner
		this.handler = handler
	}

	fun clear(owner: Any) {
		if (this.owner === owner) {
			this.owner = null
			this.handler = null
		}
	}

	fun dispatch(event: android.view.KeyEvent): Boolean = handler?.invoke(event) ?: false
}
