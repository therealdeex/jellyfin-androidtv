package org.jellyfin.androidtv.fork.integration

/** Pure Watch Next row planner, decoupled from Android ContentResolver for unit tests. */

data class ExistingWatchNext(
	val rowId: Long,
	val providerId: String?,
	val isBrowsable: Boolean,
	val positionMs: Long,
	val durationMs: Long,
)

data class DesiredWatchNext(
	val providerId: String,
	val positionMs: Long,
	val durationMs: Long,
)

data class WatchNextPlan(
	/** Existing row ids to delete (stale, duplicates, and rows the user removed). */
	val deleteRowIds: List<Long>,
	/** Desired items to insert. */
	val toInsert: List<DesiredWatchNext>,
	/** Existing row id to (newPositionMs, newDurationMs) progress updates for rows we keep. */
	val progressUpdates: Map<Long, Pair<Long, Long>>,
	/** Newly dismissed provider ids to persist (union with incoming dismissedIds). */
	val dismissedIds: Set<String>,
)

const val WATCH_NEXT_PROGRESS_DELTA_MS = 5_000L

/**
 * Computes a minimal diff for the Android TV Watch Next row so untouched items keep their order and
 * engagement ranking, user-dismissed items are not re-added, and resume positions stay current.
 */
fun planWatchNextUpdate(
	existing: List<ExistingWatchNext>,
	desired: List<DesiredWatchNext>,
	dismissedIds: Set<String> = emptySet(),
): WatchNextPlan {
	val dismissed = HashSet(dismissedIds)
	val desiredMap = desired.associateBy { it.providerId }
	val deleteIds = ArrayList<Long>()
	val kept = LinkedHashMap<String, ExistingWatchNext>()

	for (row in existing) {
		val pid = row.providerId
		if (!row.isBrowsable) {
			// User swiped this away on the launcher: never re-add it
			if (pid != null) dismissed.add(pid)
			deleteIds.add(row.rowId)
			continue
		}
		if (pid == null || pid !in desiredMap || pid in dismissed || kept.containsKey(pid)) {
			deleteIds.add(row.rowId)
		} else {
			kept[pid] = row
		}
	}

	val toInsert = desired.filter { it.providerId !in dismissed && it.providerId !in kept }

	val updates = LinkedHashMap<Long, Pair<Long, Long>>()
	for ((pid, row) in kept) {
		val d = desiredMap[pid] ?: continue
		if (d.positionMs > 0 && kotlin.math.abs(d.positionMs - row.positionMs) >= WATCH_NEXT_PROGRESS_DELTA_MS) {
			updates[row.rowId] = d.positionMs to d.durationMs
		}
	}

	return WatchNextPlan(
		deleteRowIds = deleteIds,
		toInsert = toInsert,
		progressUpdates = updates,
		dismissedIds = dismissed,
	)
}

fun decodeDismissedIds(raw: String?): Set<String> =
	raw?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(200)?.toSet() ?: emptySet()

fun encodeDismissedIds(ids: Set<String>): String = ids.take(200).joinToString("\n")
