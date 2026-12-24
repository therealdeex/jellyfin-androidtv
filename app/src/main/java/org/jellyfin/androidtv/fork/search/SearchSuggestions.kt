package org.jellyfin.androidtv.fork.search

import android.content.Context

const val MAX_RECENT_SEARCHES = 10

val FALLBACK_SEARCH_SUGGESTIONS = listOf(
	"Comedy", "Action", "Drama", "Family", "Animation", "Sci-Fi", "Thriller", "Documentary",
)

fun addRecentSearch(current: List<String>, query: String, max: Int = MAX_RECENT_SEARCHES): List<String> {
	val trimmed = query.trim()
	if (trimmed.isBlank()) return current.take(max)
	return (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) }).take(max)
}

/**
 * Search hints: with a blank query show recents then genre suggestions; while typing or on no-results
 * show candidates containing the typed text (excluding an exact match), case-insensitively.
 */
fun matchingSearchHints(
	query: String,
	recent: List<String>,
	suggestions: List<String>,
	max: Int = 8,
): List<String> {
	val q = query.trim()
	val pool = (if (q.isBlank()) recent + suggestions else (recent + suggestions).filter { it.contains(q, ignoreCase = true) })
		.filterNot { q.isNotBlank() && it.equals(q, ignoreCase = true) }
	val deduped = ArrayList<String>()
	val seen = HashSet<String>()
	for (item in pool) {
		val key = item.trim()
		if (key.isNotEmpty() && seen.add(key.lowercase())) deduped.add(key)
		if (deduped.size >= max) break
	}
	return deduped
}

fun parseRecentSearches(raw: String?): List<String> =
	raw?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinctBy { it.lowercase() }?.take(MAX_RECENT_SEARCHES)?.toList()
		.orEmpty()

fun encodeRecentSearches(list: List<String>): String = list.joinToString("\n")

class RecentSearchStore(context: Context) {
	private val prefs = context.getSharedPreferences("fork_search_prefs", Context.MODE_PRIVATE)

	fun load(userId: String?): List<String> = parseRecentSearches(prefs.getString("recent_${userId ?: "none"}", null))

	fun record(userId: String?, query: String) {
		val updated = addRecentSearch(load(userId), query)
		prefs.edit().putString("recent_${userId ?: "none"}", encodeRecentSearches(updated)).apply()
	}

	fun clear(userId: String?) {
		prefs.edit().remove("recent_${userId ?: "none"}").apply()
	}
}
