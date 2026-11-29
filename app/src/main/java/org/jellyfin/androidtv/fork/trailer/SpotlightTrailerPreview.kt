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
	val id = remember(item) { item.firstYouTubeTrailerId() }
	var playing by remember(item, binding) { mutableStateOf(false) }
	DisposableEffect(owner) {
		onDispose { TrailerPreviewController.stop(owner) }
	}
	LaunchedEffect(item, binding, focused, lifecycle, tracker) {
		if (focused && id != null && TrailerPreviewController.eligible(container.context, id)) {
			lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
				tracker.visible.collectLatest { screensaver ->
					try {
						if (!screensaver) {
							delay(FOCUS_DWELL_MS)
							TrailerPreviewController.start(owner, container, id) { playing = it }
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
