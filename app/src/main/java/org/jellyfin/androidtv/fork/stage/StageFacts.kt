package org.jellyfin.androidtv.fork.stage

import android.content.Context
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.util.sdk.getSeasonEpisodeName
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.SeriesStatus
import org.jellyfin.sdk.model.extensions.ticks
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

private const val MAX_GENRES = 2
private val stageTitleTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.SEASON, BaseItemKind.EPISODE, BaseItemKind.VIDEO)

/** Whether the item is something to watch that the stage has all details of. Music, live TV and people are not. */
fun BaseItemDto.isStageTitle() = type in stageTitleTypes

internal fun Context.stageFacts(item: BaseItemDto): List<String> = buildList {
	if (item.type == BaseItemKind.EPISODE) item.getSeasonEpisodeName(this@stageFacts).takeIf { it.isNotBlank() }?.let(::add)
	yearText(item)?.let(::add)
	if (item.type != BaseItemKind.SERIES && item.type != BaseItemKind.SEASON) {
		item.runTimeTicks?.ticks?.takeIf { it.inWholeMinutes > 0 }?.let { add(formatRuntime(it)) }
	}
	addAll(item.genres.orEmpty().take(MAX_GENRES))
}

/** "2019", for series "2016 – 2025", or "2022 –" while it is still running. */
internal fun yearText(item: BaseItemDto): String? {
	val year = item.productionYear ?: item.premiereDate?.year ?: return null
	if (item.type != BaseItemKind.SERIES) return year.toString()
	val end = item.endDate?.year
	return when {
		item.status?.let(SeriesStatus::fromNameOrNull) == SeriesStatus.CONTINUING -> "$year –"
		end != null && end != year -> "$year – $end"
		else -> year.toString()
	}
}

internal fun Context.formatRuntime(runtime: Duration): String {
	val hours = runtime.inWholeHours.toInt()
	val minutes = (runtime.inWholeMinutes % 1.hours.inWholeMinutes).toInt()
	return if (hours > 0) getString(R.string.runtime_hours_minutes, hours, minutes)
	else getString(R.string.runtime_minutes, minutes)
}

internal data class WatchProgress(val fraction: Float, val left: Duration)

/** Null unless [item] was started and not finished. */
internal fun watchProgress(item: BaseItemDto): WatchProgress? {
	val total = item.runTimeTicks?.takeIf { it > 0 } ?: return null
	val position = item.userData?.playbackPositionTicks?.takeIf { it in 1 until total } ?: return null
	return WatchProgress(position.toFloat() / total, (total - position).ticks)
}
