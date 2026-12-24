package org.jellyfin.androidtv.fork.picks

import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import coil3.compose.rememberAsyncImagePainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.fork.nav.NavBar
import org.jellyfin.androidtv.fork.nav.NavTab
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.dialog.DialogBase
import org.jellyfin.androidtv.ui.playback.PlaybackLauncher
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.koin.compose.koinInject

class TonightPickFragment : Fragment() {
	override fun onCreateView(inflater: android.view.LayoutInflater, container: android.view.ViewGroup?, savedInstanceState: Bundle?) = content {
		TonightPickScreen()
	}
}

@Composable
fun TonightPickScreen() {
	val context = LocalContext.current
	val api = koinInject<ApiClient>()
	val playbackHelper = koinInject<PlaybackHelper>()
	val playbackLauncher = koinInject<PlaybackLauncher>()
	val userRepository = koinInject<UserRepository>()
	val currentUser by userRepository.currentUser.collectAsState()
	val uid = currentUser?.id

	val store = remember { TonightPickStore(context) }
	var criteria by remember(uid) { mutableStateOf(store.loadCriteria(uid)) }
	var picks by remember(uid) { mutableStateOf<List<BaseItemDto>>(emptyList()) }
	var loading by remember(uid) { mutableStateOf(true) }
	var reloadToken by remember { mutableIntStateOf(0) }
	var genres by remember { mutableStateOf<List<String>>(emptyList()) }
	var showGenres by remember { mutableStateOf(false) }
	var showLengths by remember { mutableStateOf(false) }

	val firstCardFocus = remember { FocusRequester() }
	var initialFocusSet by remember(uid) { mutableStateOf(false) }

	LaunchedEffect(criteria, uid) {
		store.saveCriteria(uid, criteria)
	}

	LaunchedEffect(Unit) {
		val loaded = withContext(Dispatchers.IO) {
			runCatching {
				api.filterApi.getQueryFilters(includeItemTypes = listOf(BaseItemKind.MOVIE), recursive = true)
					.content.genres.orEmpty().mapNotNull { it.name }.filter { it.isNotBlank() }.distinct().sorted()
			}.getOrDefault(emptyList())
		}
		genres = loaded
	}

	LaunchedEffect(criteria, reloadToken, uid) {
		loading = true
		val fetched = withContext(Dispatchers.IO) {
			runCatching { api.itemsApi.getItems(toPickRequest(criteria, uid)).content.items }.getOrDefault(emptyList())
		}
		// On manual re-roll also avoid current cards so pressing Pick again always feels fresh
		val excludeNow = (store.loadRecent(uid) + if (reloadToken > 0) picks.map { it.id.toString() } else emptyList()).distinct()
		val chosen = chooseTonightPicks(fetched, criteria, excludeNow)
		val updatedRecent = pushRecentIds(store.loadRecent(uid), chosen.map { it.id.toString() })
		store.saveRecent(uid, updatedRecent)
		picks = chosen
		loading = false
	}

	LaunchedEffect(picks, initialFocusSet) {
		if (!initialFocusSet && picks.isNotEmpty()) {
			val focused = withTimeoutOrNull(2000L) {
				while (true) {
					if (runCatching { firstCardFocus.requestFocus() }.getOrDefault(false)) return@withTimeoutOrNull true
					delay(40)
				}
				@Suppress("UNREACHABLE_CODE") false
			}
			if (focused == true) initialFocusSet = true
		}
	}

	Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101014))) {
		NavBar(NavTab.TonightPick)

		Row(
			modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp).padding(top = 4.dp),
			horizontalArrangement = Arrangement.spacedBy(10.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(stringResource(R.string.fork_tonights_pick_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
			Button(onClick = { showGenres = true }) {
				Text(stringResource(R.string.fork_pick_genre_label, criteria.genre ?: stringResource(R.string.fork_pick_all)), fontSize = 13.sp)
			}
			Button(onClick = { showLengths = true }) {
				Text(runtimeOptionLabel(criteria.maxMinutes), fontSize = 13.sp)
			}
			Button(onClick = { criteria = criteria.copy(unwatchedOnly = !criteria.unwatchedOnly) }) {
				Text(
					stringResource(if (criteria.unwatchedOnly) R.string.fork_pick_unwatched_on else R.string.fork_pick_unwatched_off),
					fontSize = 13.sp,
				)
			}
			Button(onClick = { reloadToken++ }) {
				Text(stringResource(R.string.fork_pick_new_ones), fontSize = 13.sp)
			}
			if (picks.size > 1) {
				Button(onClick = { playbackLauncher.launch(context, picks, position = 0, replace = false, itemsPosition = 0, shuffle = true) }) {
					Text(stringResource(R.string.fork_pick_shuffle_play), fontSize = 13.sp)
				}
			}
		}

		// Focused movie details strip
		var focusedId by remember { mutableStateOf<String?>(null) }
		val info = picks.firstOrNull { it.id.toString() == focusedId } ?: picks.firstOrNull()
		Column(
			modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 48.dp).padding(top = 6.dp),
			verticalArrangement = Arrangement.spacedBy(2.dp),
		) {
			if (loading) {
				Text(stringResource(R.string.fork_pick_loading), color = Color(0xFFBDBDBD), fontSize = 13.sp)
			} else if (info != null) {
				val meta = listOfNotNull(
					info.productionYear?.toString(),
					runtimeMinutes(info)?.let { "${it} min" },
					info.communityRating?.let { "%.1f".format(it) + " ★" },
				).joinToString(" · ")
				Text("${info.name.orEmpty()}   ($meta)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
				Text(info.overview.orEmpty(), color = Color(0xFFBDBDBD), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
			} else {
				Text(stringResource(R.string.fork_pick_none), color = Color(0xFFBDBDBD), fontSize = 13.sp)
			}
		}

		Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
			Row(
				modifier = Modifier.width(640.dp).padding(top = 8.dp),
				horizontalArrangement = Arrangement.spacedBy(24.dp),
			) {
				picks.take(3).forEachIndexed { index, movie ->
					PickCard(
						movie = movie,
						modifier = (if (index == 0) Modifier.focusRequester(firstCardFocus) else Modifier)
							.weight(1f)
							.onFocusChanged { if (it.isFocused) focusedId = movie.id.toString() },
						onClick = { playbackHelper.retrieveAndPlay(movie.id, false, context) },
					)
				}
			}
		}
	}

	if (showGenres) {
		DialogBase(visible = showGenres, onDismissRequest = { showGenres = false }) {
			Column(
				modifier = Modifier
					.clip(RoundedCornerShape(12.dp))
					.background(Color(0xFF1B1B1B))
					.padding(22.dp)
					.width(440.dp)
					.height(450.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(stringResource(R.string.fork_pick_genre_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
				Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Button(onClick = { criteria = criteria.copy(genre = null); showGenres = false }) {
						Text(if (criteria.genre == null) "✓ ${stringResource(R.string.fork_pick_all)}" else stringResource(R.string.fork_pick_all))
					}
					genres.forEach { g ->
						Button(onClick = { criteria = criteria.copy(genre = g); showGenres = false }) {
							Text(if (criteria.genre == g) "✓ $g" else g)
						}
					}
				}
			}
		}
	}

	if (showLengths) {
		DialogBase(visible = showLengths, onDismissRequest = { showLengths = false }) {
			Column(
				modifier = Modifier
					.clip(RoundedCornerShape(12.dp))
					.background(Color(0xFF1B1B1B))
					.padding(22.dp)
					.width(360.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(stringResource(R.string.fork_pick_length_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
				RUNTIME_OPTIONS.forEach { (minutes, label) ->
					Button(onClick = { criteria = criteria.copy(maxMinutes = minutes); showLengths = false }) {
						Text(if (criteria.maxMinutes == minutes) "✓ $label" else label)
					}
				}
			}
		}
	}
}

@Composable
private fun PickCard(movie: BaseItemDto, modifier: Modifier = Modifier, onClick: () -> Unit) {
	val api = koinInject<ApiClient>()
	var focused by remember { mutableStateOf(false) }
	val image = movie.itemImages[ImageType.PRIMARY]

	Column(
		modifier = modifier.onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(2f / 3f)
				.clip(RoundedCornerShape(10.dp))
				.border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
				.background(Color(0xFF232329)),
		) {
			if (image != null) {
				Image(
					painter = rememberAsyncImagePainter(image.getUrl(api, maxWidth = 420)),
					contentDescription = movie.name,
					contentScale = ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
			}
		}
		Text(text = movie.name.orEmpty(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
	}
}
