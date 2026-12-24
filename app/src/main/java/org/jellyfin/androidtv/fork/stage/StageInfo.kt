package org.jellyfin.androidtv.fork.stage

import android.content.Context
import android.util.AttributeSet
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Icon
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.browsing.composable.inforow.BaseItemInfoRow
import org.jellyfin.androidtv.util.MarkdownRenderer
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentImages
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType
import org.koin.compose.koinInject

/** The title on the stage with its details. */
@Composable
internal fun StageInfo(controller: StageController, layout: StageLayout, modifier: Modifier) {
	val subject by controller.subject.collectAsState()
	val alpha = remember { Animatable(0f) }

	// Fade in from the text's own change, so a fast scroll never piles up animations
	LaunchedEffect(subject?.item?.id, subject?.title) {
		alpha.snapTo(0f)
		alpha.animateTo(1f, tween(INFO_FADE_MS))
	}

	Column(modifier.graphicsLayer { this.alpha = alpha.value }) {
		val current = subject ?: return@Column
		StageTitle(
			item = current.item,
			title = current.title.orEmpty(),
			overline = current.overline,
			logoHeight = if (layout == StageLayout.PANE) 46 else 62,
		)
		current.item?.let { item ->
			Spacer(Modifier.height(8.dp))
			StageFacts(item)
			StageProgress(item)
		}
		val markdown = koinInject<MarkdownRenderer>()
		val text = remember(current.summary) { current.summary?.let { markdown.toMarkdownSpanned(it).toString().trim() } }
		text?.takeIf { it.isNotEmpty() }?.let { summary ->
			Spacer(Modifier.height(8.dp))
			Text(
				text = summary,
				color = Color.White.copy(alpha = 0.78f),
				fontSize = 13.sp,
				lineHeight = 19.sp,
				maxLines = if (layout == StageLayout.PANE) 5 else 3,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

/** The logo of [item], or [title] when it has none or while it doesn't load. */
@Composable
fun StageTitle(item: BaseItemDto?, title: String, overline: String?, logoHeight: Int, modifier: Modifier = Modifier) {
	val api = koinInject<ApiClient>()
	val partOfSeries = overline != null
	val logo = item?.run { itemImages[ImageType.LOGO] ?: parentImages[ImageType.LOGO].takeIf { partOfSeries } }
	val maxHeight = with(LocalDensity.current) { logoHeight.dp.roundToPx() }
	val painter = rememberAsyncImagePainter(remember(logo) { logo?.getUrl(api, maxHeight = maxHeight) })
	val state by painter.state.collectAsState()
	val showLogo = logo != null && state !is AsyncImagePainter.State.Error

	Column(modifier) {
		if (showLogo) {
			Image(
				painter = painter,
				contentDescription = overline ?: title,
				alignment = Alignment.BottomStart,
				contentScale = ContentScale.Fit,
				modifier = Modifier.height(logoHeight.dp).widthIn(max = 280.dp),
			)
		} else if (overline != null) {
			Text(
				text = overline,
				color = Color.White.copy(alpha = 0.7f),
				fontSize = 14.sp,
				fontWeight = FontWeight.W600,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
		if (!showLogo || partOfSeries) {
			if (showLogo) Spacer(Modifier.height(6.dp))
			Text(
				text = title,
				color = Color.White,
				fontSize = if (partOfSeries) 20.sp else 30.sp,
				lineHeight = if (partOfSeries) 25.sp else 35.sp,
				fontWeight = FontWeight.Bold,
				maxLines = if (partOfSeries) 1 else 2,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

/** Ratings, year, runtime and genres on one line. */
@Composable
fun StageFacts(item: BaseItemDto, modifier: Modifier = Modifier) {
	if (!item.isStageTitle()) {
		// Music, live TV and people have their own details
		Box(modifier.height(20.dp)) { BaseItemInfoRow(item, null, true) }
		return
	}

	val context = LocalContext.current
	val facts = remember(item) { context.stageFacts(item) }
	Row(
		modifier = modifier.height(20.dp),
		horizontalArrangement = Arrangement.spacedBy(10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		item.communityRating?.let { rating ->
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
				Icon(ImageVector.vectorResource(R.drawable.ic_star), stringResource(R.string.lbl_community_rating), Modifier.size(15.dp), RatingColor)
				FactText("%.1f".format(rating))
			}
		}
		item.criticRating?.let { rating ->
			val fresh = rating >= FRESH_RATING
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
				Image(
					imageVector = ImageVector.vectorResource(if (fresh) R.drawable.ic_rt_fresh else R.drawable.ic_rt_rotten),
					contentDescription = stringResource(R.string.lbl_critic_rating),
					modifier = Modifier.size(15.dp),
				)
				FactText("${rating.toInt()}%")
			}
		}
		item.officialRating?.takeIf { it.isNotBlank() }?.let { rating ->
			Text(
				text = rating,
				color = Color.White.copy(alpha = 0.85f),
				fontSize = 11.sp,
				fontWeight = FontWeight.W600,
				maxLines = 1,
				modifier = Modifier
					.border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(3.dp))
					.padding(horizontal = 5.dp, vertical = 1.dp),
			)
		}
		if (facts.isNotEmpty()) FactText(facts.joinToString("  ·  "))
	}
}

@Composable
private fun FactText(text: String) =
	Text(
		text = text,
		color = Color.White.copy(alpha = 0.88f),
		fontSize = 13.sp,
		fontWeight = FontWeight.W500,
		maxLines = 1,
		overflow = TextOverflow.Ellipsis,
	)

/** How far the title was watched, only while it is being watched. */
@Composable
fun StageProgress(item: BaseItemDto, modifier: Modifier = Modifier) {
	val progress = watchProgress(item) ?: return
	val context = LocalContext.current
	Row(
		modifier = modifier.padding(top = 8.dp),
		horizontalArrangement = Arrangement.spacedBy(10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(Modifier.width(150.dp).height(4.dp).background(Color.White.copy(alpha = 0.25f), CircleShape)) {
			Box(Modifier.fillMaxWidth(progress.fraction).fillMaxHeight().background(Color.White, CircleShape))
		}
		Text(
			text = stringResource(R.string.fork_time_left, context.formatRuntime(progress.left)),
			color = Color.White.copy(alpha = 0.7f),
			fontSize = 12.sp,
			maxLines = 1,
		)
	}
}

/** [StageTitle], [StageFacts] and [StageProgress] for layouts. */
class StageInfoView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AbstractComposeView(context, attrs) {
	private val item = MutableStateFlow<BaseItemDto?>(null)

	init {
		isFocusable = false
		descendantFocusability = FOCUS_BLOCK_DESCENDANTS
	}

	fun setItem(item: BaseItemDto?) {
		this.item.value = item
	}

	@Composable
	override fun Content() {
		val item = item.collectAsState().value ?: return
		val subject = remember(item) { StageSubject.of(context, item) }
		Column {
			StageTitle(item, subject.title.orEmpty(), subject.overline, logoHeight = 62)
			Spacer(Modifier.height(8.dp))
			StageFacts(item)
			StageProgress(item)
		}
	}
}

private val RatingColor = Color(0xFFF5C518)
private const val FRESH_RATING = 60
private const val INFO_FADE_MS = 220
