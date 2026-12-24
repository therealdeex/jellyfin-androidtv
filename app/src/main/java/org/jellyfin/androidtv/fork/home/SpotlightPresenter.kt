package org.jellyfin.androidtv.fork.home

import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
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
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.AsyncImage
import org.jellyfin.androidtv.ui.itemhandling.BaseRowItem
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemBackdropImages
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.getActivity
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType
import org.koin.compose.koinInject

/**
 * Presents a [BaseRowItem] as a wide card with its backdrop and logo, see [HomeFragmentSpotlightRow]. The stage
 * shows the details.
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
		viewHolder.item.value = (item as? BaseRowItem)?.baseItem
		viewHolder.focused.value = viewHolder.view.isFocused
	}

	override fun onUnbindViewHolder(viewHolder: ViewHolder) {
		if (viewHolder !is SpotlightViewHolder) return
		viewHolder.item.value = null
		viewHolder.focused.value = false
	}

	private class SpotlightViewHolder(composeView: ComposeView) : ViewHolder(composeView) {
		val item = MutableStateFlow<BaseItemDto?>(null)
		val focused = MutableStateFlow(false)

		init {
			composeView.setContent {
				val item by item.collectAsState()
				val focused by focused.collectAsState()
				item?.let { SpotlightCard(it, focused) }
			}
			composeView.onFocusChangeListener = { _, hasFocus -> focused.value = hasFocus }
		}
	}
}

@Composable
private fun SpotlightCard(item: BaseItemDto, focused: Boolean) {
	val api = koinInject<ApiClient>()
	val density = LocalDensity.current
	val shape = JellyfinTheme.shapes.medium
	val backdrop = item.itemBackdropImages.firstOrNull()
	val logo = item.itemImages[ImageType.LOGO]

	Box(
		modifier = Modifier
			.size(CARD_WIDTH, CARD_HEIGHT)
			.clip(shape)
			.background(JellyfinTheme.colorScheme.surface, shape)
			.then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
			.semantics { contentDescription = item.name.orEmpty() }
	) {
		if (backdrop != null) {
			AsyncImage(
				url = backdrop.getUrl(api, maxWidth = with(density) { CARD_WIDTH.roundToPx() }),
				blurHash = backdrop.blurHash,
				aspectRatio = CARD_WIDTH / CARD_HEIGHT,
				scaleType = ImageView.ScaleType.CENTER_CROP,
				modifier = Modifier.fillMaxSize(),
			)
		}

		// Only two colors, see StageScrims
		Box(
			Modifier
				.align(Alignment.BottomStart)
				.fillMaxWidth()
				.height(CARD_HEIGHT * SCRIM_FRACTION)
				.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = SCRIM_ALPHA))))
		)

		if (logo != null) {
			AsyncImage(
				url = logo.getUrl(api, maxHeight = with(density) { LOGO_HEIGHT.roundToPx() }),
				scaleType = ImageView.ScaleType.FIT_START,
				modifier = Modifier
					.align(Alignment.BottomStart)
					.padding(12.dp)
					.size(CARD_WIDTH * LOGO_WIDTH_FRACTION, LOGO_HEIGHT),
			)
		} else {
			Text(
				text = item.name.orEmpty(),
				color = Color.White,
				fontSize = 16.sp,
				fontWeight = FontWeight.Bold,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
			)
		}
	}
}

private val CARD_WIDTH = 231.dp
private val CARD_HEIGHT = 130.dp
private val LOGO_HEIGHT = 36.dp
private const val LOGO_WIDTH_FRACTION = 0.6f
private const val SCRIM_FRACTION = 0.6f
private const val SCRIM_ALPHA = 0.75f
