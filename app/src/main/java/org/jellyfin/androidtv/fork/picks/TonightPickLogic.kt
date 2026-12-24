package org.jellyfin.androidtv.fork.picks

import android.content.Context
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import kotlin.random.Random
import java.util.UUID

const val PICK_POOL_LIMIT = 80
const val MAX_RECENT_PICK_IDS = 36

data class PickCriteria(
	val genre: String? = null,
	val maxMinutes: Int? = null,
	val unwatchedOnly: Boolean = true,
)

val RUNTIME_OPTIONS = listOf(
	null to "Any length",
	90 to "Under 90 min",
	120 to "Under 2 hours",
	150 to "Under 2.5 hours",
)

fun runtimeOptionLabel(maxMinutes: Int?): String = RUNTIME_OPTIONS.firstOrNull { it.first == maxMinutes }?.second ?: "Any length"

fun runtimeMinutes(item: BaseItemDto): Int? = item.runTimeTicks?.let { (it / 10_000L / 60_000L).toInt() }?.takeIf { it > 0 }

fun matchesPickCriteria(item: BaseItemDto, criteria: PickCriteria): Boolean {
	if (item.type != null && item.type != BaseItemKind.MOVIE) return false
	if (criteria.unwatchedOnly && item.userData?.played == true) return false
	val max = criteria.maxMinutes
	if (max != null) {
		val mins = runtimeMinutes(item) ?: return false
		if (mins > max) return false
	}
	return true
}

/**
 * Chooses up to [count] picks: unwatched/length rules and fresh (not recently offered) titles first.
 * Relaxes recent-history exclusion when the matching pool is too small to fill [count] without repeats,
 * but never returns duplicate items.
 */
fun chooseTonightPicks(
	candidates: List<BaseItemDto>,
	criteria: PickCriteria,
	recentIds: Collection<String>,
	count: Int = 3,
	random: Random = Random.Default,
): List<BaseItemDto> {
	val recent = recentIds.toSet()
	val matching = candidates.distinctBy { it.id }.filter { matchesPickCriteria(it, criteria) }
	val result = LinkedHashMap<UUID, BaseItemDto>()

	for (item in matching.filter { it.id.toString() !in recent }.shuffled(random)) {
		result[item.id] = item
		if (result.size >= count) break
	}
	if (result.size < count) {
		for (item in matching.shuffled(random)) {
			if (!result.containsKey(item.id)) result[item.id] = item
			if (result.size >= count) break
		}
	}
	return result.values.toList()
}

fun toPickRequest(criteria: PickCriteria, userId: UUID?, limit: Int = PICK_POOL_LIMIT): GetItemsRequest = GetItemsRequest(
	userId = userId,
	recursive = true,
	includeItemTypes = listOf(BaseItemKind.MOVIE),
	genres = criteria.genre?.let { listOf(it) },
	isPlayed = if (criteria.unwatchedOnly) false else null,
	sortBy = listOf(ItemSortBy.RANDOM),
	sortOrder = listOf(SortOrder.ASCENDING),
	limit = limit,
	enableTotalRecordCount = false,
	fields = listOf(ItemFields.OVERVIEW, ItemFields.SORT_NAME),
)

fun pushRecentIds(current: List<String>, added: List<String>, max: Int = MAX_RECENT_PICK_IDS): List<String> =
	(added + current).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(max)

fun parseRecentIds(raw: String?): List<String> = pushRecentIds(emptyList(), raw?.lineSequence()?.toList().orEmpty())

/** Per-user local store for Tonight's Pick criteria and recently offered titles. */
class TonightPickStore(context: Context) {
	private val prefs = context.getSharedPreferences("fork_tonights_pick", Context.MODE_PRIVATE)

	fun loadCriteria(userId: UUID?): PickCriteria {
		val key = userId?.toString() ?: "none"
		return PickCriteria(
			genre = prefs.getString("genre_$key", null)?.takeIf { it.isNotBlank() },
			maxMinutes = prefs.getInt("max_${key}", 0).takeIf { it > 0 },
			unwatchedOnly = prefs.getBoolean("unwatched_$key", true),
		)
	}

	fun saveCriteria(userId: UUID?, criteria: PickCriteria) {
		val key = userId?.toString() ?: "none"
		prefs.edit()
			.putString("genre_$key", criteria.genre)
			.putInt("max_$key", criteria.maxMinutes ?: 0)
			.putBoolean("unwatched_$key", criteria.unwatchedOnly)
			.apply()
	}

	fun loadRecent(userId: UUID?): List<String> =
		parseRecentIds(prefs.getString("recent_${userId ?: "none"}", null))

	fun saveRecent(userId: UUID?, ids: List<String>) {
		prefs.edit().putString("recent_${userId ?: "none"}", ids.joinToString("\n")).apply()
	}
}
