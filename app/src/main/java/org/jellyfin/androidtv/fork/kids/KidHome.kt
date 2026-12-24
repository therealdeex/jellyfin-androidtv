package org.jellyfin.androidtv.fork.kids

import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import coil3.compose.rememberAsyncImagePainter
import androidx.compose.foundation.background
import androidx.fragment.compose.content
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.fork.nav.NavBar
import org.jellyfin.androidtv.fork.nav.NavTab
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentImages
import org.jellyfin.androidtv.util.apiclient.seriesPrimaryImage
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import org.koin.compose.koinInject
import java.util.UUID

private data class KidRowData(val title: String, val items: List<BaseItemDto>, val isProgress: Boolean)

/** Simplified home for kid-flagged profiles: a few large poster rows and tap-to-play cards. */
@Composable
fun KidHomeScreen() {
	val context = LocalContext.current
	val lifecycleOwner = LocalLifecycleOwner.current
	val api = koinInject<ApiClient>()
	val playbackHelper = koinInject<PlaybackHelper>()
	val kidsMode = koinInject<KidsModeManager>()

	val userRepository = koinInject<org.jellyfin.androidtv.auth.repository.UserRepository>()
	val currentUser by userRepository.currentUser.collectAsState()
	val uid = currentUser?.id
	var reloadTick by remember { mutableIntStateOf(0) }
	var rows by remember { mutableStateOf<List<KidRowData>>(emptyList()) }

	DisposableEffect(lifecycleOwner) {
		val observer = LifecycleEventObserver { _, event ->
			if (event == Lifecycle.Event.ON_RESUME) reloadTick++
		}
		lifecycleOwner.lifecycle.addObserver(observer)
		onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
	}

	LaunchedEffect(uid, reloadTick) {
		if (uid == null) return@LaunchedEffect
		rows = withContext(Dispatchers.IO) { coroutineScope {
			val fields = listOf(ItemFields.OVERVIEW, ItemFields.SORT_NAME)
			val resume = async {
				runCatching {
					api.itemsApi.getResumeItems(
						GetResumeItemsRequest(userId = uid, limit = 12, fields = fields, enableUserData = true)
					).content.items
				}.getOrDefault(emptyList())
			}
			val nextUp = async {
				runCatching {
					api.tvShowsApi.getNextUp(GetNextUpRequest(userId = uid, limit = 12, enableUserData = true))
						.content.items
				}.getOrDefault(emptyList())
			}
			val favorites = async {
				runCatching {
					api.itemsApi.getItems(
						GetItemsRequest(
							userId = uid,
							recursive = true,
							includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
							filters = listOf(ItemFilter.IS_FAVORITE),
							sortBy = listOf(ItemSortBy.SORT_NAME),
							sortOrder = listOf(SortOrder.ASCENDING),
							limit = 20,
							fields = fields,
						)
					).content.items
				}.getOrDefault(emptyList())
			}
			val fresh = async {
				runCatching {
					api.itemsApi.getItems(
						GetItemsRequest(
							userId = uid,
							recursive = true,
							includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
							isPlayed = false,
							sortBy = listOf(ItemSortBy.DATE_CREATED),
							sortOrder = listOf(SortOrder.DESCENDING),
							limit = 20,
							fields = fields,
						)
					).content.items
				}.getOrDefault(emptyList())
			}
			listOfNotNull(
				resume.await().takeIf { it.isNotEmpty() }?.let { KidRowData(context.getString(R.string.fork_kid_row_continue), it, true) },
				nextUp.await().takeIf { it.isNotEmpty() }?.let { KidRowData(context.getString(R.string.fork_kid_row_next), it, true) },
				fresh.await().takeIf { it.isNotEmpty() }?.let { KidRowData(context.getString(R.string.fork_kid_row_new), it, false) },
				favorites.await().takeIf { it.isNotEmpty() }?.let { KidRowData(context.getString(R.string.fork_kid_row_favorites), it, false) },
			)
		} }
	}

	Column(modifier = Modifier.fillMaxSize()) {
		Box(Modifier.fillMaxWidth().padding(horizontal = 0.dp)) { NavBar(NavTab.Home) }

		LazyColumn(
			modifier = Modifier.fillMaxSize().padding(top = 8.dp),
			verticalArrangement = Arrangement.spacedBy(18.dp),
			contentPadding = PaddingValues(bottom = 36.dp),
		) {
			itemsIndexed(rows, key = { _, row -> row.title }) { rowIndex, row ->
				KidPosterRow(
					row = row,
					focusFirstCard = rowIndex == 0,
					onPlay = { item -> playbackHelper.retrieveAndPlay(item.id, false, context) },
				)
			}
		}
	}
}

@Composable
private fun KidPosterRow(row: KidRowData, focusFirstCard: Boolean, onPlay: (BaseItemDto) -> Unit) {
	val api = koinInject<ApiClient>()
	val firstFocus = remember { FocusRequester() }

	LaunchedEffect(focusFirstCard) {
		if (focusFirstCard) firstFocus.requestFocus()
	}

	Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text(
			text = row.title,
			color = Color.White,
			fontSize = 20.sp,
			fontWeight = FontWeight.Bold,
			modifier = Modifier.padding(start = 48.dp),
		)
		LazyRow(
			modifier = Modifier.focusRestorer().focusGroup(),
			horizontalArrangement = Arrangement.spacedBy(16.dp),
			contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
		) {
			itemsIndexed(row.items, key = { _, item -> item.id }) { index, item ->
				KidPosterCard(
					item = item,
					api = api,
					isProgress = row.isProgress,
					modifier = if (focusFirstCard && index == 0) Modifier.focusRequester(firstFocus) else Modifier,
					onClick = { onPlay(item) },
				)
			}
		}
	}
}

@Composable
private fun KidPosterCard(
	item: BaseItemDto,
	api: ApiClient,
	isProgress: Boolean,
	modifier: Modifier = Modifier,
	onClick: () -> Unit,
) {
	var focused by remember { mutableStateOf(false) }
	val image = item.itemImages[ImageType.PRIMARY] ?: item.parentImages[ImageType.PRIMARY] ?: item.seriesPrimaryImage
	val subtitle = when (item.type) {
		BaseItemKind.EPISODE -> item.seriesName ?: ""
		else -> item.productionYear?.toString().orEmpty()
	}

	Column(
		modifier = modifier
			.width(176.dp)
			.onFocusChanged { focused = it.isFocused }
			.clickable(onClick = onClick),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(2f / 3f)
				.clip(RoundedCornerShape(10.dp))
				.border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
				.background(Color(0xFF222222)),
		) {
			if (image != null) {
				Image(
					painter = rememberAsyncImagePainter(image.getUrl(api, maxWidth = 352)),
					contentDescription = item.name,
					contentScale = ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
			}
		}
		Text(text = item.name.orEmpty(), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
		if (isProgress) {
			val pos = item.userData?.playbackPositionTicks ?: 0L
			val dur = item.runTimeTicks ?: 0L
			val progress = if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
			Box(modifier = Modifier.fillMaxWidth(0.9f).padding(top = 2.dp).height(4.dp).background(Color(0xFF444444))) {
				Box(modifier = Modifier.fillMaxWidth(progress).height(4.dp).background(Color(0xFFAA5CC3)))
			}
		} else if (subtitle.isNotEmpty()) {
			Text(text = subtitle, color = Color(0xFFBDBDBD), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
	}
}

class KidHomeFragment : androidx.fragment.app.Fragment() {
	override fun onCreateView(
		inflater: android.view.LayoutInflater,
		container: android.view.ViewGroup?,
		savedInstanceState: android.os.Bundle?,
	) = content {
		KidHomeScreen()
	}
}

/** Picks KidHomeFragment for kid-flagged profiles when navigating to the default home destination. */
fun homeDestinationForUser(default: org.jellyfin.androidtv.ui.navigation.Destination.Fragment): org.jellyfin.androidtv.ui.navigation.Destination.Fragment {
	val kidsMode = org.koin.java.KoinJavaComponent.get<KidsModeManager>(KidsModeManager::class.java)
	return if (kidsMode.isCurrentUserKid.value) {
		org.jellyfin.androidtv.ui.navigation.fragmentDestination<KidHomeFragment>()
	} else default
}
