package org.jellyfin.androidtv.fork.trailer

import android.view.View

/** How a preview attempt ended. */
enum class PreviewOutcome {
	/** Played to the end. */
	DONE,

	/** Trying this trailer again won't help (removed, private, embedding refused, unsupported file). Try another one. */
	UNAVAILABLE,

	/** Might play if tried again (network, startup timeout, renderer crash). */
	RETRY,
}

/** Plays one trailer once. Main thread only. */
interface TrailerPlayer {
	/** Add this to the window before calling [play]. */
	val view: View

	/** Plays and suspends until the trailer ends or fails. [onStarted] is called when the first frame shows. */
	suspend fun play(onStarted: () -> Unit): PreviewOutcome

	fun togglePause()

	/** Frees the player and its [view]. It can't be used afterwards. */
	fun release()
}
