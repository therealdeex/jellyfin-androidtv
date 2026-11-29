package org.jellyfin.androidtv.fork.home

import android.content.Context
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.leanback.widget.Presenter
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.fork.trailer.SpotlightTrailerSurface
import org.jellyfin.androidtv.fork.trailer.TrailerPreviewController
import org.jellyfin.androidtv.fork.trailer.rememberTrailerContainer
import org.jellyfin.androidtv.fork.trailer.spotlightTrailerPlaying
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.AsyncImage
import org.jellyfin.androidtv.ui.itemhandling.BaseRowItem
import org.jellyfin.androidtv.util.apiclient.JellyfinImage
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemBackdropImages
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.getActivity
import org.jellyfin.design.Tokens
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.extensions.ticks
import org.koin.compose.koinInject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Presents a [BaseRowItem] as a large spotlight card, see [HomeFragmentSpotlightRow].
 */
class SpotlightPresenter : Presenter() {
	override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
		val view = ComposeView(parent.context).apply {
			setParentCompositionContext(parent.findViewTreeCompositionContext())
			setViewTreeLifecycleOwner(parent.findViewTreeLifecycleOwner())
			setViewTreeSavedStateRegistryOwner(parent.findViewTreeSavedStateRegistryOwner())
			isFocusable = true
			isFocusableInTouchMode = true

			// Long press opens the item menu, like the other cards
			setOnLongClickListener {
				context.getActivity()?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)) ?: false
			}
		}

		return SpotlightViewHolder(view)
	}

	override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
		if (viewHolder !is SpotlightViewHolder) return
		TrailerPreviewController.stop(viewHolder)
		viewHolder.binding.value++
		viewHolder.item.value = (item as? BaseRowItem)?.baseItem
		viewHolder.focused.value = viewHolder.view.isFocused
	}

	override fun onUnbindViewHolder(viewHolder: ViewHolder) {
		if (viewHolder !is SpotlightViewHolder) return
		TrailerPreviewController.stop(viewHolder)
		viewHolder.binding.value++
		viewHolder.item.value = null
		viewHolder.focused.value = false
	}

	private class SpotlightViewHolder(composeView: ComposeView) : ViewHolder(composeView) {
		val item = MutableStateFlow<BaseItemDto?>(null)
		val focused = MutableStateFlow(false)
		val binding = MutableStateFlow(0L)

		init {
			composeView.setContent {
				val item by item.collectAsState()
				val focused by focused.collectAsState()
				val binding by binding.collectAsState()
				item?.let { SpotlightCard(it, focused, this, binding) }
			}
			composeView.onFocusChangeListener = { _, hasFocus ->
				if (!hasFocus) TrailerPreviewController.stop(this)
				binding.value++
				focused.value = hasFocus
			}
		}
	}
}

@Composable
private fun SpotlightCard(item: BaseItemDto, focused: Boolean, owner: Any, binding: Long) {
	val api = koinInject<ApiClient>()
	val context = LocalContext.current
	val density = LocalDensity.current
	val shape = JellyfinTheme.shapes.medium
	// Wide enough to lead the screen, narrow enough that the next title and the row below still show
	val cardWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } * CARD_WIDTH_FRACTION
	val cardHeight = cardWidth / CARD_ASPECT_RATIO
	val container = rememberTrailerContainer()
	val playing = spotlightTrailerPlaying(item, focused, owner, binding, container)
	val videoHeight = cardHeight - PLAYER_INSET * 2
	val videoWidth = videoHeight * BACKDROP_ASPECT_RATIO
	val infoWidth = if (playing) (cardWidth - videoWidth - PLAYER_INSET) / cardWidth else INFO_WIDTH_FRACTION
	val overviewAlpha by animateFloatAsState(if (playing) 0f else 1f, tween(OVERVIEW_FADE_MS), label = "overview")

	val backdrop = item.itemBackdropImages.firstOrNull()
	val logo = item.itemImages[ImageType.LOGO]
	val details = remember(item) { item.spotlightDetails { runtime -> context.formatRuntime(runtime) } }

	Box(
		modifier = Modifier
			.size(cardWidth, cardHeight)
			.clip(shape)
			.background(JellyfinTheme.colorScheme.surface, shape)
			.then(if (focused) Modifier.border(2.dp, Tokens.Color.colorWhite, shape) else Modifier)
	) {
		SpotlightTrailerSurface(
			container,
			Modifier.align(Alignment.CenterEnd).padding(end = PLAYER_INSET).size(videoWidth, videoHeight),
		)
		if (!playing && backdrop != null) {
			AsyncImage(
				url = backdrop.getUrl(api, maxWidth = with(density) { cardWidth.roundToPx() }),
				blurHash = backdrop.blurHash,
				aspectRatio = BACKDROP_ASPECT_RATIO,
				scaleType = ImageView.ScaleType.CENTER_CROP,
				modifier = Modifier.fillMaxSize(),
			)
		}

		// Darken the text side so it stays readable on any backdrop: solid behind the text, then a fade. Keep the
		// fade a two color gradient, the Android TV emulator (API 36) crashes drawing a three stop one.
		if (!playing) Row(modifier = Modifier.fillMaxSize()) {
			val scrim = Color.Black.copy(alpha = SCRIM_ALPHA)
			Box(
				modifier = Modifier
					.fillMaxHeight()
					.fillMaxWidth(INFO_WIDTH_FRACTION)
					.background(scrim)
			)
			Box(
				modifier = Modifier
					.fillMaxHeight()
					.fillMaxWidth(SCRIM_FADE_FRACTION)
					.background(Brush.horizontalGradient(listOf(scrim, Color.Transparent)))
			)
		}

		if (playing) Box(Modifier.fillMaxHeight().fillMaxWidth(infoWidth).background(Color.Black))
		SpotlightInfo(item, logo, details, infoWidth, overviewAlpha)
	}
}

@Composable
private fun SpotlightInfo(
	item: BaseItemDto,
	logo: JellyfinImage?,
	details: String,
	infoWidth: Float,
	overviewAlpha: Float,
) {
	val api = koinInject<ApiClient>()
	val density = LocalDensity.current

	Column(
		verticalArrangement = Arrangement.spacedBy(6.dp, alignment = Alignment.Bottom),
		modifier = Modifier
			.fillMaxHeight()
			.fillMaxWidth(infoWidth)
			.clipToBounds()
			.padding(20.dp),
	) {
		if (logo != null) {
			AsyncImage(
				url = logo.getUrl(api, maxHeight = with(density) { LOGO_HEIGHT.dp.roundToPx() }),
				aspectRatio = LOGO_ASPECT_RATIO,
				scaleType = ImageView.ScaleType.FIT_START,
				modifier = Modifier
					.fillMaxWidth()
					.height(LOGO_HEIGHT.dp)
					.semantics { contentDescription = item.name.orEmpty() },
			)
		} else {
			Text(
				text = item.name.orEmpty(),
				color = Tokens.Color.colorWhite,
				fontSize = 26.sp,
				fontWeight = FontWeight.Bold,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
		}

		if (details.isNotEmpty()) {
			Text(
				text = details,
				color = Tokens.Color.colorWhite.copy(alpha = DETAILS_ALPHA),
				fontSize = 13.sp,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}

		item.overview?.let { overview ->
			Text(
				text = overview,
				modifier = Modifier.alpha(overviewAlpha),
				color = Tokens.Color.colorWhite.copy(alpha = OVERVIEW_ALPHA),
				fontSize = 13.sp,
				lineHeight = 18.sp,
				maxLines = OVERVIEW_LINES,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

private val PLAYER_INSET = 4.dp

private const val OVERVIEW_FADE_MS = 300
private const val CARD_WIDTH_FRACTION = 0.58f
private const val CARD_ASPECT_RATIO = 2.5f
private const val LOGO_HEIGHT = 64
private const val LOGO_ASPECT_RATIO = 3f
private const val BACKDROP_ASPECT_RATIO = 16f / 9f
// Of the width the solid part leaves
private const val SCRIM_FADE_FRACTION = 0.6f
private const val SCRIM_ALPHA = 0.85f
private const val INFO_WIDTH_FRACTION = 0.55f
private const val DETAILS_ALPHA = 0.8f
private const val OVERVIEW_ALPHA = 0.9f
private const val OVERVIEW_LINES = 3
private const val MAX_GENRES = 3

private fun Context.formatRuntime(runtime: Duration): String {
	val hours = runtime.inWholeHours.toInt()
	val minutes = (runtime.inWholeMinutes % 1.hours.inWholeMinutes).toInt()
	return if (hours > 0) getString(R.string.runtime_hours_minutes, hours, minutes)
	else getString(R.string.runtime_minutes, minutes)
}

/**
 * The line under the title: year, age rating, runtime for movies and up to three genres.
 */
internal fun BaseItemDto.spotlightDetails(formatRuntime: (Duration) -> String): String = buildList {
	productionYear?.let { add(it.toString()) }
	officialRating?.takeIf { it.isNotBlank() }?.let(::add)
	if (type == BaseItemKind.MOVIE) runTimeTicks?.ticks?.takeIf { it.inWholeMinutes > 0 }?.let { add(formatRuntime(it)) }
	genres.orEmpty().take(MAX_GENRES).forEach(::add)
}.joinToString(" · ")
