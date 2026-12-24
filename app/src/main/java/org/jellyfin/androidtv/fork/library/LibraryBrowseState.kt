package org.jellyfin.androidtv.fork.library

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID

@Serializable
enum class LibraryResolutionFilter { ALL, HD, UHD4K }

@Serializable
data class LibraryBrowseFilter(
	val sortBy: String = "SORT_NAME",
	val sortDescending: Boolean = false,
	val genres: List<String> = emptyList(),
	val officialRatings: List<String> = emptyList(),
	val years: List<Int> = emptyList(),
	val unwatchedOnly: Boolean = false,
	val favoritesOnly: Boolean = false,
	val resolution: LibraryResolutionFilter = LibraryResolutionFilter.ALL,
	val hasSubtitlesOnly: Boolean = false,
) {
	val activeFilterCount: Int
		get() = (if (unwatchedOnly) 1 else 0) +
			(if (favoritesOnly) 1 else 0) +
			(if (resolution != LibraryResolutionFilter.ALL) 1 else 0) +
			(if (hasSubtitlesOnly) 1 else 0) +
			genres.size + officialRatings.size + years.size

	fun toGetItemsRequest(
		parentId: UUID,
		userId: UUID?,
		includeItemTypes: List<BaseItemKind>?,
		startIndex: Int,
		limit: Int,
	): GetItemsRequest {
		val parsedSort = runCatching { ItemSortBy.valueOf(sortBy) }.getOrDefault(ItemSortBy.SORT_NAME)
		return GetItemsRequest(
			userId = userId,
			parentId = parentId,
			recursive = true,
			includeItemTypes = includeItemTypes,
			sortBy = listOf(parsedSort),
			sortOrder = listOf(if (sortDescending) SortOrder.DESCENDING else SortOrder.ASCENDING),
			startIndex = startIndex,
			limit = limit,
			enableTotalRecordCount = true,
			fields = listOf(ItemFields.SORT_NAME, ItemFields.OVERVIEW, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO),
			genres = genres.ifEmpty { null },
			officialRatings = officialRatings.ifEmpty { null },
			years = years.ifEmpty { null },
			isPlayed = if (unwatchedOnly) false else null,
			isFavorite = if (favoritesOnly) true else null,
			isHd = if (resolution == LibraryResolutionFilter.HD) true else null,
			is4k = if (resolution == LibraryResolutionFilter.UHD4K) true else null,
			hasSubtitles = if (hasSubtitlesOnly) true else null,
		)
	}
}

/** Default direction that makes sense per sort field (newest first for dates/ratings, A–Z for names). */
fun defaultSortDescending(sortBy: String): Boolean = sortBy in setOf(
	"DATE_CREATED", "PREMIERE_DATE", "COMMUNITY_RATING", "CRITIC_RATING", "PLAY_COUNT", "DATE_PLAYED",
)

fun stripLeadingArticles(name: String): String {
	val trimmed = name.trimStart()
	for (prefix in listOf("The ", "the ", "A ", "a ", "An ", "an ")) {
		if (trimmed.startsWith(prefix)) return trimmed.removePrefix(prefix).trimStart()
	}
	return trimmed
}

fun sortLabelFor(item: BaseItemDto): String = item.sortName?.takeIf { it.isNotBlank() } ?: stripLeadingArticles(item.name.orEmpty())

/** Letter on the A–Z rail for this item ('A'..'Z', or '#' for non-letters). */
fun letterForItem(item: BaseItemDto): Char {
	val c = sortLabelFor(item).firstOrNull()?.uppercaseChar() ?: return '#'
	return if (c in 'A'..'Z') c else '#'
}

/**
 * Index of the first item on [letter] (or the nearest letter after it when absent). Falls back to the
 * last item so pressing a late letter never jumps to the top unexpectedly.
 */
fun firstIndexForLetter(items: List<BaseItemDto>, letter: Char): Int {
	if (items.isEmpty()) return -1
	val target = letter.uppercaseChar()
	val exact = items.indexOfFirst { letterForItem(it) == target }
	if (exact >= 0) return exact
	val after = items.indexOfFirst { letterForItem(it) >= target }
	return if (after >= 0) after else items.lastIndex
}

fun lettersPresent(items: List<BaseItemDto>): Set<Char> = items.mapTo(mutableSetOf(), ::letterForItem)

private val filterJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

fun encodeLibraryFilter(filter: LibraryBrowseFilter): String = filterJson.encodeToString(LibraryBrowseFilter.serializer(), filter)

fun decodeLibraryFilter(raw: String?): LibraryBrowseFilter =
	raw?.let { runCatching { filterJson.decodeFromString(LibraryBrowseFilter.serializer(), it) }.getOrNull() } ?: LibraryBrowseFilter()

/** Per-library saved filter/sort state, local to the device. */
class LibraryBrowseStore(context: Context) {
	private val prefs = context.getSharedPreferences("fork_library_browse", Context.MODE_PRIVATE)

	fun load(libraryId: UUID): LibraryBrowseFilter = decodeLibraryFilter(prefs.getString(libraryId.toString(), null))

	fun save(libraryId: UUID, filter: LibraryBrowseFilter) {
		prefs.edit().putString(libraryId.toString(), encodeLibraryFilter(filter)).apply()
	}
}
