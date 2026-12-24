package org.jellyfin.androidtv.fork.playback

import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import coil3.compose.rememberAsyncImagePainter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.NEXTUP_TIMER_DISABLED
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.composable.FixedMotionDurationScale
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.PlaybackLauncher
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.seriesPrimaryImage
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.request.GetSimilarItemsRequest
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.compose.koinInject
import java.util.UUID

class MovieEndFragment : Fragment() {
	companion object {
		const val ARGUMENT_ITEM_ID = "item_id"
	}

	override fun onCreateView(inflater: android.view.LayoutInflater, container: android.view.ViewGroup?, savedInstanceState: Bundle?) = content {
		val id = remember(arguments) { arguments?.getString(ARGUMENT_ITEM_ID)?.toUUIDOrNull() }
		if (id != null) MovieEndScreen(itemId = id)
	}
}

private data class MovieEndUi(
	val current: BaseItemDto,
	val similar: List<BaseItemDto>,
)

@Composable
fun MovieEndScreen(itemId: UUID) {
	val context = LocalContext.current
	val api = koinInject<ApiClient>()
	val navigationRepository = koinInject<NavigationRepository>()
	val playbackLauncher = koinInject<PlaybackLauncher>()
	val forkPreferences = koinInject<ForkPreferences>()
	val userPreferences = koinInject<UserPreferences>()

	var ui by remember(itemId) { mutableStateOf<MovieEndUi?>(null) }

	LaunchedEffect(itemId) {
		val loaded = withContext(Dispatchers.IO) {
			val current = runCatching { api.userLibraryApi.getItem(itemId = itemId).content }.getOrNull() ?: return@withContext null
			val similar = runCatching {
				api.libraryApi.getSimilarItems(GetSimilarItemsRequest(itemId = itemId, limit = 16)).content.items
			}.getOrDefault(emptyList())
			MovieEndUi(current, rankSimilarForMovieEnd(similar))
		}
		ui = loaded
	}

	val data = ui ?: return

	fun play(item: BaseItemDto) {
		playbackLauncher.launch(context, listOf(item), position = 0, replace = true, itemsPosition = 0)
	}

	val topPick = data.similar.firstOrNull()
	val countdownEnabled = forkPreferences[ForkPreferences.movieEndCountdown] && topPick != null
	val timeoutMs = userPreferences[UserPreferences.nextUpTimeout]
	val firstFocus = remember { FocusRequester() }

	LaunchedEffect(firstFocus) { firstFocus.requestFocus() }

	Box(
		modifier = Modifier
			.fillMaxSize()
			.background(Color(0xEB0E0E12))
			.padding(horizontal = 48.dp, vertical = 32.dp),
	) {
		Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
			Column {
				Text("Movie finished", color = Color(0xFFBDBDBD), fontSize = 15.sp)
				Text(
					text = data.current.name.orEmpty(),
					color = Color.White,
					fontSize = 34.sp,
					fontWeight = FontWeight.Bold,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}

			if (data.similar.isNotEmpty()) {
				Text("More like this", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
				LazyRow(
					modifier = Modifier.focusRestorer(),
					horizontalArrangement = Arrangement.spacedBy(16.dp),
					contentPadding = PaddingValues(vertical = 6.dp),
				) {
					itemsIndexed(data.similar, key = { _, item -> item.id }) { index, movie ->
						SimilarMovieCard(
							movie = movie,
							modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
							onClick = { play(movie) },
						)
					}
				}
			}

			Spacer(Modifier.height(4.dp))

			Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
				Button(onClick = { play(data.current) }) {
					Text("Play again")
				}
				Button(onClick = { navigationRepository.goBack() }) {
					Text("Close")
				}
			}

			if (countdownEnabled && topPick != null) {
				CountdownPlayButton(
					key = topPick.id.toString(),
					label = "Next similar: ${topPick.name.orEmpty()}",
					timeoutMs = if (timeoutMs == NEXTUP_TIMER_DISABLED) 15_000 else timeoutMs,
					onConfirm = { play(topPick) },
				)
			}
		}
	}
}

@Composable
private fun SimilarMovieCard(movie: BaseItemDto, modifier: Modifier = Modifier, onClick: () -> Unit) {
	val api = koinInject<ApiClient>()
	var focused by remember { mutableStateOf(false) }
	val image = movie.itemImages[ImageType.PRIMARY] ?: movie.seriesPrimaryImage

	Column(
		modifier = modifier
			.width(150.dp)
			.onFocusChanged { focused = it.isFocused }
			.clickable(onClick = onClick),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(2f / 3f)
				.clip(RoundedCornerShape(8.dp))
				.border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
				.background(Color(0xFF26262B)),
		) {
			if (image != null) {
				Image(
					painter = rememberAsyncImagePainter(image.getUrl(api, maxWidth = 300)),
					contentDescription = movie.name,
					contentScale = ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
			}
		}
		Text(text = movie.name.orEmpty(), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
		val year = movie.productionYear?.toString().orEmpty()
		if (year.isNotEmpty()) Text(text = year, color = Color(0xFFBDBDBD), fontSize = 11.sp)
	}
}

@Composable
private fun CountdownPlayButton(key: String, label: String, timeoutMs: Int, onConfirm: () -> Unit) {
	val timer = remember(key) { Animatable(0f) }
	LaunchedEffect(key) {
		timer.snapTo(0f)
		withContext(FixedMotionDurationScale) {
			timer.animateTo(1f, animationSpec = tween(durationMillis = timeoutMs.coerceAtLeast(1000), easing = LinearEasing))
		}
		onConfirm()
	}
	Button(onClick = onConfirm) {
		Text("$label  (${(1f - timer.value).coerceIn(0f, 1f).times(timeoutMs).div(1000).toInt() + 1}s)")
	}
}
