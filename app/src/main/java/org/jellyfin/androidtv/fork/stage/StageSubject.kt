package org.jellyfin.androidtv.fork.stage

import android.content.Context
import org.jellyfin.androidtv.ui.itemhandling.BaseRowItem
import org.jellyfin.androidtv.util.sdk.getFullName
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/**
 * What the stage shows: a title from the library, or only text for things without an item (buttons, sections).
 */
data class StageSubject(
	val title: String?,
	/** Small line above the title, like the series of an episode. */
	val overline: String? = null,
	val summary: String? = null,
	val item: BaseItemDto? = null,
) {
	companion object {
		fun of(context: Context, rowItem: BaseRowItem): StageSubject {
			val item = rowItem.baseItem ?: return StageSubject(
				title = rowItem.getFullName(context) ?: rowItem.getName(context),
				summary = rowItem.getSummary(context),
			)
			return of(context, item)
		}

		fun of(context: Context, item: BaseItemDto): StageSubject {
			// The series is shown as logo or overline, so the title doesn't have to repeat it
			val partOfSeries = item.type == BaseItemKind.EPISODE || item.type == BaseItemKind.SEASON
			return StageSubject(
				title = if (partOfSeries) item.name else item.getFullName(context) ?: item.name,
				overline = if (partOfSeries) item.seriesName else null,
				summary = item.overview,
				item = item,
			)
		}
	}
}
