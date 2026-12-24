package org.jellyfin.androidtv.fork.library

import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import coil3.compose.rememberAsyncImagePainter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.constant.Extras
import org.jellyfin.androidtv.fork.nav.NavBar
import org.jellyfin.androidtv.fork.nav.NavTab
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.dialog.DialogBase
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.NameGuidPair
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject
import java.util.UUID

class ForkLibraryGridFragment : Fragment() {
	override fun onCreateView(inflater: android.view.LayoutInflater, container: android.view.ViewGroup?, savedInstanceState: Bundle?) = content {
		val folder = remember(arguments) {
			arguments?.getString(Extras.Folder)?.let { runCatching { Json.decodeFromString(BaseItemDto.serializer(), it) }.getOrNull() }
		}
		folder?.let { LibraryFilterGridScreen(it) }
	}
}

private val SORT_CHOICES = listOf(
	Triple("SORT_NAME", "Name", false),
	Triple("DATE_CREATED", "Date added", true),
	Triple("PREMIERE_DATE", "Release date", true),
	Triple("COMMUNITY_RATING", "Rating", true),
	Triple("RUNTIME", "Runtime", false),
	Triple("RANDOM", "Random", false),
)

private fun sortChoiceLabelRes(sortBy: String): String = when (sortBy) {
	"SORT_NAME", "NAME" -> "Name"
	"DATE_CREATED" -> "Date added"
	"PREMIERE_DATE" -> "Release date"
	"COMMUNITY_RATING" -> "Rating"
	"CRITIC_RATING" -> "Critic rating"
	"RUNTIME" -> "Runtime"
	"RANDOM" -> "Random"
	else -> sortBy
}

private fun includeKindsFor(folder: BaseItemDto): List<BaseItemKind>? = when (folder.collectionType) {
	CollectionType.MOVIES -> listOf(BaseItemKind.MOVIE)
	CollectionType.TVSHOWS -> listOf(BaseItemKind.SERIES)
	else -> null
}

@Composable
fun LibraryFilterGridScreen(folder: BaseItemDto) {
	val context = LocalContext.current
	val api = koinInject<ApiClient>()
	val navigationRepository = koinInject<NavigationRepository>()
	val userRepository = koinInject<UserRepository>()
	val currentUser by userRepository.currentUser.collectAsState()
	val uid = currentUser?.id
	val kinds = remember(folder.id) { includeKindsFor(folder) }

	val store = remember { LibraryBrowseStore(context) }
	var filter by remember(folder.id) { mutableStateOf(store.load(folder.id)) }

	var items by remember(folder.id) { mutableStateOf<List<BaseItemDto>>(emptyList()) }
	var total by remember(folder.id) { mutableIntStateOf(0) }
	var loading by remember(folder.id) { mutableStateOf(true) }
	var loadError by remember(folder.id) { mutableStateOf(false) }
	var focusedItem by remember(folder.id) { mutableStateOf<BaseItemDto?>(null) }

	var genres by remember(folder.id) { mutableStateOf<List<String>>(emptyList()) }
	var officialRatings by remember(folder.id) { mutableStateOf<List<String>>(emptyList()) }
	var years by remember(folder.id) { mutableStateOf<List<Int>>(emptyList()) }

	var showFilters by remember { mutableStateOf(false) }
	var showSort by remember { mutableStateOf(false) }

	val gridState = rememberLazyGridState()
	val gridFocusRequester = remember { FocusRequester() }
	val cardFocusRequesters = remember { mutableMapOf<UUID, FocusRequester>() }
	val scope = rememberCoroutineScope()

	LaunchedEffect(uid, folder.id) {
		val uidVal = uid ?: return@LaunchedEffect
		withContext(Dispatchers.IO) {
			val f2 = runCatching {
				api.filterApi.getQueryFilters(
					userId = uidVal,
					parentId = folder.id,
					includeItemTypes = kinds ?: emptyList(),
					recursive = true,
				).content
			}.getOrNull()
			val legacy = runCatching {
				api.filterApi.getQueryFiltersLegacy(
					userId = uidVal,
					parentId = folder.id,
					includeItemTypes = kinds ?: emptyList(),
					mediaTypes = listOf(MediaType.VIDEO),
				).content
			}.getOrNull()

			val g = f2?.genres?.mapNotNull(NameGuidPair::name)?.distinct()?.sorted() ?: emptyList()
			genres = if (g.isNotEmpty()) g else legacy?.genres?.distinct()?.sorted().orEmpty()
			officialRatings = legacy?.officialRatings?.filter { it.isNotBlank() }?.distinct()?.sorted().orEmpty()
			years = legacy?.years?.distinct()?.sortedDescending().orEmpty()
		}
	}

	LaunchedEffect(filter, uid, folder.id) {
		store.save(folder.id, filter)
		loading = true
		loadError = false
		try {
			val loaded = withContext(Dispatchers.IO) {
				val pageSize = 200
				val out = ArrayList<BaseItemDto>()
				var start = 0
				var expected = Int.MAX_VALUE
				while (start < expected) {
					val res = api.itemsApi.getItems(
						filter.toGetItemsRequest(
							parentId = folder.id,
							userId = uid,
							includeItemTypes = kinds,
							startIndex = start,
							limit = pageSize,
						)
					).content
					if (start == 0) expected = res.totalRecordCount
					out.addAll(res.items)
					start += pageSize
					if (res.items.size < pageSize) break
					if (out.size >= 20_000) break
					yield()
				}
				out to maxOf(out.size, expected)
			}
			items = loaded.first
			total = loaded.second
		} catch (e: Exception) {
			if (e is kotlinx.coroutines.CancellationException) throw e
			loadError = true
			items = emptyList()
			total = 0
		} finally {
			loading = false
		}
	}

	val presentLetters = remember(items) { lettersPresent(items) }
	val columns = 6

	Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101014))) {
		NavBar(NavTab.Library(folder.id))

		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 48.dp)
				.padding(top = 4.dp)
				.focusGroup(),
			horizontalArrangement = Arrangement.spacedBy(10.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(
				text = folder.name.orEmpty(),
				color = Color.White,
				fontSize = 20.sp,
				fontWeight = FontWeight.Bold,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = "${if (loading && items.isEmpty()) "…" else total} items",
				color = Color(0xFFBDBDBD),
				fontSize = 13.sp,
			)

			Spacer(Modifier.weight(1f))

			Button(onClick = { showFilters = true }) {
				val count = filter.activeFilterCount
				Text(if (count > 0) "Filters ($count)" else "Filters")
			}
			Button(onClick = { showSort = true }) {
				Text("Sort: ${sortChoiceLabelRes(filter.sortBy)}")
			}
			Button(onClick = { filter = filter.copy(sortDescending = !filter.sortDescending) }) {
				Text(if (filter.sortDescending) "↓ Z–A" else "↑ A–Z")
			}
			if (filter.activeFilterCount > 0) {
				Button(onClick = { filter = LibraryBrowseFilter() }) {
					Text("Reset")
				}
			}
		}

		Box(modifier = Modifier.height(24.dp).padding(horizontal = 48.dp), contentAlignment = Alignment.CenterStart) {
			val info = focusedItem
			if (info != null) {
				val rating = info.officialRating?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
				val year = info.productionYear?.let { "$it · " }.orEmpty()
				Text(text = "${info.name.orEmpty()}  —  $rating$year${info.communityRating?.let { "%.1f".format(it) } ?: ""}".trimEnd(' ', '—'),
					color = Color(0xFFD0D0D0), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
			}
		}

		Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
			Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
				if (items.isEmpty() && !loading) {
					Column(
						modifier = Modifier.fillMaxSize(),
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.Center,
					) {
						Text(
							text = stringResource(if (loadError) R.string.fork_filter_load_error else R.string.fork_filter_empty),
							color = Color.White,
							fontSize = 16.sp,
						)
						if (filter.activeFilterCount > 0) {
							Button(onClick = { filter = LibraryBrowseFilter() }) { Text("Reset filters") }
						}
					}
				} else {
					LazyVerticalGrid(
						columns = GridCells.Fixed(columns),
						state = gridState,
						modifier = Modifier
							.fillMaxSize()
							.focusRequester(gridFocusRequester)
							.focusRestorer(),
						horizontalArrangement = Arrangement.spacedBy(12.dp),
						verticalArrangement = Arrangement.spacedBy(12.dp),
						contentPadding = PaddingValues(start = 48.dp, bottom = 28.dp),
					) {
						items(items, key = { it.id }) { item ->
							val cardFr = cardFocusRequesters.getOrPut(item.id) { FocusRequester() }
							PosterTile(
								item = item,
								focusRequester = cardFr,
								onFocused = { if (it) focusedItem = item },
								onClick = { navigationRepository.navigate(Destinations.itemDetails(item.id)) },
							)
						}
					}
				}
			}

			// A–Z jump rail: D-pad Up/Down walks letters (auto-scrolling), Left returns to the grid
			LazyColumn(
				modifier = Modifier.width(40.dp).fillMaxHeight().padding(end = 10.dp, top = 4.dp, bottom = 8.dp),
				horizontalAlignment = Alignment.CenterHorizontally,
			) {
				items((listOf('#') + ('A'..'Z').toList())) { letter ->
					var focused by remember { mutableStateOf(false) }
					val active = letter in presentLetters
					Box(
						modifier = Modifier
							.fillMaxWidth()
							.height(22.dp)
							.clip(RoundedCornerShape(4.dp))
							.background(if (focused) Color.White else Color.Transparent)
							.clickable {
								val idx = firstIndexForLetter(items, letter)
								if (idx >= 0) {
									val targetId = items[idx].id
									scope.launch {
										gridState.scrollToItem(idx)
										withFrameNanos { }
										withFrameNanos { }
										runCatching { cardFocusRequesters[targetId]?.requestFocus() }
									}
								}
							},
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = letter.toString(),
							color = when {
								focused -> Color.Black
								active -> Color.White
								else -> Color(0xFF777777)
							},
							fontSize = 12.sp,
							fontWeight = FontWeight.Bold,
						)
					}
				}
			}
		}
	}

	if (showFilters) {
		LibraryFilterDialog(
			filter = filter,
			genres = genres,
			officialRatings = officialRatings,
			years = years,
			onDismiss = { showFilters = false },
			onApply = {
				filter = it
				showFilters = false
			},
		)
	}

	if (showSort) {
		DialogBase(visible = showSort, onDismissRequest = { showSort = false }) {
			Column(
				modifier = Modifier
					.clip(RoundedCornerShape(12.dp))
					.background(Color(0xFF1B1B1B))
					.padding(24.dp)
					.width(360.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text("Sort by", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
				SORT_CHOICES.forEach { (sortBy, label, defaultDesc) ->
					val selected = filter.sortBy == sortBy || (sortBy == "SORT_NAME" && filter.sortBy == "NAME")
					Button(
						onClick = {
							filter = filter.copy(
								sortBy = sortBy,
								sortDescending = if (sortBy == filter.sortBy) !filter.sortDescending else defaultDesc,
							)
							showSort = false
						},
						modifier = Modifier.fillMaxWidth(),
					) {
						Text(if (selected) "✓ $label" else label)
					}
				}
			}
		}
	}
}

@Composable
private fun PosterTile(item: BaseItemDto, focusRequester: FocusRequester, onFocused: (Boolean) -> Unit, onClick: () -> Unit) {
	val api = koinInject<ApiClient>()
	var focused by remember { mutableStateOf(false) }
	val image = item.itemImages[ImageType.PRIMARY]
	val label = item.name.orEmpty()

	Box(
		modifier = Modifier
			.fillMaxWidth()
			.aspectRatio(2f / 3f)
			.onFocusChanged {
				focused = it.isFocused
				onFocused(it.isFocused)
			}
			.focusRequester(focusRequester)
			.clickable(onClick = onClick),
	) {
		Box(
			modifier = Modifier
				.fillMaxSize()
				.padding(2.dp)
				.clip(RoundedCornerShape(8.dp))
				.border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
				.background(Color(0xFF26262B)),
		) {
			if (image != null) {
				Image(
					painter = rememberAsyncImagePainter(image.getUrl(api, maxWidth = 320)),
					contentDescription = label,
					contentScale = ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
			} else {
				Text(
					text = label,
					color = Color(0xFFD0D0D0),
					fontSize = 12.sp,
					modifier = Modifier.align(Alignment.Center).padding(8.dp),
					maxLines = 3,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
	}
}

@Composable
private fun LibraryFilterDialog(
	filter: LibraryBrowseFilter,
	genres: List<String>,
	officialRatings: List<String>,
	years: List<Int>,
	onDismiss: () -> Unit,
	onApply: (LibraryBrowseFilter) -> Unit,
) {
	var draft by remember(filter) { mutableStateOf(filter) }

	DialogBase(visible = true, onDismissRequest = onDismiss) {
		Column(
			modifier = Modifier
				.clip(RoundedCornerShape(14.dp))
				.background(Color(0xFF1B1B1B))
				.padding(24.dp)
				.width(880.dp)
				.height(470.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			Text("Filters", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

			Column(
				modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				FilterSectionTitle("Availability")
				ChipRow(
					options = listOf("Unwatched only" to draft.unwatchedOnly, "Favorites only" to draft.favoritesOnly),
					onToggle = { index, _ ->
						draft = if (index == 0) draft.copy(unwatchedOnly = !draft.unwatchedOnly)
						else draft.copy(favoritesOnly = !draft.favoritesOnly)
					},
					perRow = 4,
				)

				FilterSectionTitle("Resolution")
				ChipRow(
					options = listOf(
						"All" to (draft.resolution == LibraryResolutionFilter.ALL),
						"HD" to (draft.resolution == LibraryResolutionFilter.HD),
						"4K" to (draft.resolution == LibraryResolutionFilter.UHD4K),
					),
					onToggle = { index, _ ->
						val r = when (index) {
							1 -> LibraryResolutionFilter.HD
							2 -> LibraryResolutionFilter.UHD4K
							else -> LibraryResolutionFilter.ALL
						}
						draft = draft.copy(resolution = r)
					},
					perRow = 5,
				)

				FilterSectionTitle("Subtitles")
				ChipRow(
					options = listOf("Has subtitles" to draft.hasSubtitlesOnly),
					onToggle = { _, _ -> draft = draft.copy(hasSubtitlesOnly = !draft.hasSubtitlesOnly) },
					perRow = 5,
				)

				if (genres.isNotEmpty()) {
					FilterSectionTitle("Genres")
					ChipRows(
						labels = genres,
						isSelected = { it in draft.genres },
						onToggle = { label ->
							draft = draft.copy(genres = if (label in draft.genres) draft.genres - label else draft.genres + label)
						},
						perRow = 4,
					)
				}

				if (officialRatings.isNotEmpty()) {
					FilterSectionTitle("Official rating")
					ChipRows(
						labels = officialRatings,
						isSelected = { it in draft.officialRatings },
						onToggle = { label ->
							draft = draft.copy(
								officialRatings = if (label in draft.officialRatings) draft.officialRatings - label else draft.officialRatings + label
							)
						},
						perRow = 6,
					)
				}

				if (years.isNotEmpty()) {
					FilterSectionTitle("Year")
					ChipRows(
						labels = years.map { it.toString() },
						isSelected = { it.toIntOrNull() in draft.years },
						onToggle = { label ->
							label.toIntOrNull()?.let { y ->
								draft = draft.copy(years = if (y in draft.years) draft.years - y else draft.years + y)
							}
						},
						perRow = 8,
					)
				}
			}

			Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
				Button(onClick = { draft = LibraryBrowseFilter() }) { Text("Reset") }
				Button(onClick = onDismiss) { Text("Cancel") }
				Button(onClick = { onApply(draft) }) { Text("Apply") }
			}
		}
	}
}

@Composable
private fun FilterSectionTitle(text: String) {
	Text(text, color = Color(0xFFBDBDBD), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ChipRow(options: List<Pair<String, Boolean>>, onToggle: (Int, Boolean) -> Unit, perRow: Int) {
	Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
		options.withIndex().toList().chunked(perRow).forEach { group ->
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				group.forEach { (index, option) ->
					val (label, selected) = option
					Button(onClick = { onToggle(index, selected) }) {
						Text(if (selected) "✓ $label" else label, fontSize = 13.sp)
					}
				}
			}
		}
	}
}

@Composable
private fun ChipRows(labels: List<String>, isSelected: (String) -> Boolean, onToggle: (String) -> Unit, perRow: Int) {
	Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
		labels.chunked(perRow).forEach { group ->
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				group.forEach { label ->
					Button(onClick = { onToggle(label) }) {
						Text(if (isSelected(label)) "✓ $label" else label, fontSize = 13.sp)
					}
				}
			}
		}
	}
}
