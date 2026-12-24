package org.jellyfin.androidtv.fork.library

import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID

const val GRID_COLUMNS = 6
const val GRID_PAGE_SIZE = 48
const val INDEX_PAGE_SIZE = 1000

fun pageStartForIndex(index: Int, pageSize: Int = GRID_PAGE_SIZE): Int =
	(index.coerceAtLeast(0) / pageSize) * pageSize

/** Page start indices covering visible items plus a small forward prefetch buffer. */
fun pagesToLoadForVisibleRange(
	firstVisible: Int,
	lastVisible: Int,
	total: Int,
	pageSize: Int = GRID_PAGE_SIZE,
	prefetchPages: Int = 1,
): List<Int> {
	if (total <= 0) return emptyList()
	val first = pageStartForIndex(firstVisible.coerceAtLeast(0), pageSize)
	val last = pageStartForIndex((lastVisible.coerceAtLeast(0) + prefetchPages * pageSize).coerceAtMost(total - 1), pageSize)
	val out = ArrayList<Int>()
	var p = first
	while (p <= last && p < total) {
		out.add(p)
		p += pageSize
	}
	return out
}

fun letterForLabel(label: String): Char {
	val c = stripLeadingArticles(label).trimStart().firstOrNull()?.uppercaseChar() ?: return '#'
	return if (c in 'A'..'Z') c else '#'
}

/** First index for each letter in the list — works for both name and non-name sort orders. */
fun buildLetterIndex(labels: List<String>): Map<Char, Int> {
	val map = LinkedHashMap<Char, Int>()
	labels.forEachIndexed { index, label ->
		val ch = letterForLabel(label)
		if (!map.containsKey(ch)) map[ch] = index
	}
	return map
}

/** Exact letter index, else nearest later letter, else last item; -1 when total is 0. */
fun targetIndexForLetter(letterIndex: Map<Char, Int>, letter: Char, total: Int): Int {
	if (total <= 0) return -1
	val target = letter.uppercaseChar()
	letterIndex[target]?.let { return it }
	val later = letterIndex.keys.filter { it > target }.minOrNull()
	if (later != null) return letterIndex[later] ?: 0
	return total - 1
}

/** Light request for building the A–Z index (no images, user data or heavy fields). */
fun LibraryBrowseFilter.toIndexRequest(
	parentId: UUID,
	userId: UUID?,
	includeItemTypes: List<org.jellyfin.sdk.model.api.BaseItemKind>?,
	startIndex: Int,
	limit: Int,
): GetItemsRequest = toGetItemsRequest(parentId, userId, includeItemTypes, startIndex, limit).copy(
	fields = listOf(ItemFields.SORT_NAME),
	enableUserData = false,
	enableImages = false,
)
