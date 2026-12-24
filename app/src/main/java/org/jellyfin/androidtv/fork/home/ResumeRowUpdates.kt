package org.jellyfin.androidtv.fork.home

import org.jellyfin.sdk.model.api.UserItemDataDto
import java.util.UUID

data class ResumeRowUpdate(val removeIds: Set<UUID>, val refreshIds: Set<UUID>)

/**
 * For Continue Watching rows, the server resume query includes items with playbackPositionTicks > 0.
 * When progress is cleared (0 ticks) the item should leave the row immediately; other changes refresh in place.
 */
fun resumeRowUpdate(changes: List<UserItemDataDto>): ResumeRowUpdate {
	val remove = LinkedHashSet<UUID>()
	val refresh = LinkedHashSet<UUID>()
	for (c in changes) {
		val id = c.itemId ?: continue
		if (c.playbackPositionTicks <= 0L) remove.add(id) else refresh.add(id)
	}
	refresh.removeAll(remove)
	return ResumeRowUpdate(remove, refresh)
}
