package org.jellyfin.androidtv.fork.trailer

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.compose.koinInject

/** The effect owns the dwell as well as the player, so every gate closing cancels both. */
@Composable
fun spotlightTrailerPlaying(item: BaseItemDto, focused: Boolean, owner: Any, binding: Long, container: FrameLayout): Boolean {
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	val tracker = koinInject<InteractionTrackerViewModel>()
	val ids = remember(item) { item.youTubeTrailerIds() }
	var playing by remember(item, binding) { mutableStateOf(false) }
	DisposableEffect(owner) {
		onDispose { TrailerPreviewController.stop(owner) }
	}
	LaunchedEffect(item, binding, focused, lifecycle, tracker) {
		if (focused && ids.isNotEmpty()) {
			lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
				tracker.visible.collectLatest { screensaver ->
					try {
						if (!screensaver) {
							delay(FOCUS_DWELL_MS)
							playTrailers(owner, container, ids) { playing = it }
							awaitCancellation()
						}
					} finally {
						TrailerPreviewController.stop(owner)
					}
				}
			}
		}
	}
	return playing
}

/**
 * Tries each trailer in turn, skipping unavailable ones. Transient failures retry with a backoff a few times;
 * after that the next focus tries again.
 */
private suspend fun playTrailers(owner: Any, container: FrameLayout, ids: List<String>, playing: (Boolean) -> Unit) {
	var retries = 0
	while (true) {
		val id = ids.firstOrNull { TrailerPreviewController.eligible(container.context, it) } ?: return
		when (TrailerPreviewController.play(owner, container, id, playing)) {
			PreviewOutcome.DONE -> return
			PreviewOutcome.UNAVAILABLE -> Unit
			PreviewOutcome.RETRY -> {
				if (++retries > MAX_RETRIES) return
				delay(RETRY_BACKOFF_MS * retries)
			}
		}
	}
}

@Composable
fun rememberTrailerContainer(): FrameLayout {
	val context = LocalContext.current
	return remember(context) {
		FrameLayout(context).apply {
			descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
			isFocusable = false
			isFocusableInTouchMode = false
		}
	}
}

@Composable
fun SpotlightTrailerSurface(container: FrameLayout, modifier: Modifier) {
	AndroidView(factory = { container }, modifier = modifier)
}

private const val FOCUS_DWELL_MS = 1500L
private const val MAX_RETRIES = 2
private const val RETRY_BACKOFF_MS = 2000L
