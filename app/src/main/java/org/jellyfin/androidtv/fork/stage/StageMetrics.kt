package org.jellyfin.androidtv.fork.stage

import android.content.Context
import android.util.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Sizes of the stage. The screens in front of it leave this space free, see also dimens_fork.xml. */
object StageMetrics {
	private const val VIDEO_RATIO = 16f / 9f
	private const val HERO_ART_FRACTION = 0.65f

	private val SCREEN_MARGIN = 48.dp

	/** The rows start here. */
	private val INFO_START = 56.dp

	/** Below the navigation bar. */
	private val CONTENT_TOP = 72.dp
	private val HERO_PANEL_HEIGHT = 218.dp
	private val PANE_WIDTH = 360.dp
	private val INFO_GAP = 14.dp

	val heroInfo = DpRect(DpOffset(INFO_START, CONTENT_TOP), DpSize(430.dp, 214.dp))

	/** Large enough for any screen density, with four bytes a pixel under 4 MB. */
	fun artSize(context: Context): Size {
		val width = (context.resources.displayMetrics.widthPixels * HERO_ART_FRACTION).roundToInt()
		return Size(width, (width / VIDEO_RATIO).roundToInt())
	}

	/** Where the backdrop goes, and trailer files on top of it. */
	fun art(layout: StageLayout, screen: DpSize): DpRect = when (layout) {
		StageLayout.HERO, StageLayout.DETAILS -> {
			val width = screen.width * HERO_ART_FRACTION
			DpRect(DpOffset(screen.width - width, 0.dp), DpSize(width, width / VIDEO_RATIO))
		}

		StageLayout.PANE -> panel(layout, screen)
	}

	/** Where YouTube plays. Its player must not be covered by anything, so it can't fill the whole art. */
	fun panel(layout: StageLayout, screen: DpSize): DpRect {
		val size = when (layout) {
			StageLayout.HERO, StageLayout.DETAILS -> DpSize(HERO_PANEL_HEIGHT * VIDEO_RATIO, HERO_PANEL_HEIGHT)
			StageLayout.PANE -> DpSize(PANE_WIDTH, PANE_WIDTH / VIDEO_RATIO)
		}
		return DpRect(DpOffset(screen.width - SCREEN_MARGIN - size.width, CONTENT_TOP), size)
	}

	/** Where the title and its details go, null when the screen shows them. */
	fun info(layout: StageLayout, screen: DpSize): DpRect? = when (layout) {
		StageLayout.HERO -> heroInfo
		StageLayout.DETAILS -> null
		StageLayout.PANE -> panel(layout, screen).let { panel ->
			val top: Dp = panel.bottom + INFO_GAP
			DpRect(DpOffset(panel.left, top), DpSize(PANE_WIDTH, screen.height - top - 24.dp))
		}
	}
}
