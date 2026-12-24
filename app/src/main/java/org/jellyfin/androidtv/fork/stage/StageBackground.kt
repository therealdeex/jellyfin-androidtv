package org.jellyfin.androidtv.fork.stage

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.size
import androidx.compose.ui.viewinterop.AndroidView
import org.koin.compose.koinInject

/**
 * Draws what the [StageController] shows. Goes behind all screens; [content] is the background of screens that
 * don't use the stage.
 */
@Composable
fun StageBackground(controller: StageController = koinInject(), content: @Composable () -> Unit) {
	val context = LocalContext.current
	val windowInfo = LocalWindowInfo.current
	val layout by controller.layout.collectAsState()
	val art by controller.art.collectAsState()
	val playback by controller.playback.collectAsState()
	val fullScreen by controller.fullScreen.collectAsState()
	val obscured by controller.obscured.collectAsState()

	val hosts = remember(context) { StageHosts(createHost(context), createHost(context)) }
	DisposableEffect(hosts) {
		controller.attach(hosts)
		onDispose { controller.detach(hosts) }
	}
	LaunchedEffect(windowInfo.isWindowFocused) { controller.setWindowFocused(windowInfo.isWindowFocused) }

	val screen = with(Density(context)) { windowInfo.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) } }
	// Keep the players at a fixed place while no screen uses the stage
	val current = layout ?: StageLayout.HERO
	val artRect = if (fullScreen) DpRect(DpOffset.Zero, screen) else StageMetrics.art(current, screen)
	val panelRect = if (fullScreen) DpRect(DpOffset.Zero, screen) else StageMetrics.panel(current, screen)
	val background = animateColorAsState(
		targetValue = if (fullScreen) Color.Black else art?.ambient ?: StageBaseColor,
		animationSpec = tween(AMBIENT_MS),
		label = "ambient",
	)
	val artAlpha by animateFloatAsState(
		targetValue = when {
			fullScreen -> 0f
			obscured || (playback == StagePlayback.YOUTUBE && current != StageLayout.PANE) -> ART_DIMMED
			else -> 1f
		},
		label = "art",
	)

	if (layout == null) content()
	else Box(Modifier.fillMaxSize().drawBehind { drawRect(background.value) }) {
		StageArtImage(art, Modifier.rect(artRect, current, fullScreen).alpha(artAlpha))
	}

	Box(Modifier.fillMaxSize()) {
		// The hosts stay in the composition, a player can start before the first frame of a layout
		AndroidView(factory = { hosts.file }, modifier = Modifier.rect(artRect, current, fullScreen))
		if (layout != null && layout != StageLayout.PANE && !fullScreen) StageScrims(background, Modifier.rect(artRect))
		AndroidView(factory = { hosts.youTube }, modifier = Modifier.rect(panelRect))

		val info = StageMetrics.info(current, screen)
		if (layout != null && info != null && !fullScreen) StageInfo(controller, current, Modifier.rect(info))
	}
}

private fun createHost(context: Context) = FrameLayout(context).apply {
	isFocusable = false
	descendantFocusability = FrameLayout.FOCUS_BLOCK_DESCENDANTS
}

@Composable
private fun StageArtImage(art: StageArt?, modifier: Modifier) = Crossfade(
	targetState = art?.image,
	modifier = modifier,
	animationSpec = tween(ART_FADE_MS),
	label = "art",
) { image ->
	if (image != null) {
		Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
	} else {
		Box(Modifier.fillMaxSize())
	}
}

/**
 * Blends the art into the background on the left and bottom, and darkens it a little behind the clock.
 *
 * Only two color gradients: the Android TV emulator (API 36) crashes drawing one with three stops.
 */
@Composable
private fun StageScrims(background: State<Color>, modifier: Modifier) = Box(
	modifier.drawWithContent {
		val color = background.value
		val clear = color.copy(alpha = 0f)
		// One pixel extra hides the edge of the art
		drawRect(Brush.horizontalGradient(listOf(color, clear), startX = 0f, endX = size.width * SCRIM_START), Offset(-1f, 0f))
		val bottom = size.height * SCRIM_BOTTOM
		drawRect(
			brush = Brush.verticalGradient(listOf(clear, color), startY = size.height - bottom, endY = size.height),
			topLeft = Offset(0f, size.height - bottom),
			size = Size(size.width, bottom + 1f),
		)
		val top = SCRIM_TOP.toPx()
		drawRect(
			brush = Brush.verticalGradient(listOf(color.copy(alpha = SCRIM_TOP_ALPHA), clear), startY = 0f, endY = top),
			size = Size(size.width, top),
		)
	}
)

private fun Modifier.rect(rect: DpRect) = offset(rect.left, rect.top).size(rect.size)

/** The picture next to a grid is a card, the others run into the background. */
private fun Modifier.rect(rect: DpRect, layout: StageLayout, fullScreen: Boolean) = rect(rect)
	.then(if (layout == StageLayout.PANE && !fullScreen) Modifier.clip(PanelShape).background(PanelColor) else Modifier)

private val PanelShape = RoundedCornerShape(10.dp)
private val PanelColor = Color.White.copy(alpha = 0.04f)
private val SCRIM_TOP = 90.dp

private const val AMBIENT_MS = 700
private const val ART_FADE_MS = 450
private const val ART_DIMMED = 0.3f
private const val SCRIM_START = 0.6f
private const val SCRIM_BOTTOM = 0.55f
private const val SCRIM_TOP_ALPHA = 0.7f
