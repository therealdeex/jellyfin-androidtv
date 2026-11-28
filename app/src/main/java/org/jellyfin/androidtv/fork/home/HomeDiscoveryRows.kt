package org.jellyfin.androidtv.fork.home

import android.content.Context
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.ui.browsing.BrowseRowDef
import org.jellyfin.androidtv.ui.home.HomeFragmentBrowseRowDefRow
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetSimilarItemsRequest
import timber.log.Timber
import java.util.UUID

/**
 * Home rows that help find something to watch: "Because you watched" for the most recently
 * watched movies and series, and favorites.
 *
 * The server's movie recommendations endpoint is not used: on Jellyfin 10.11 it returns every
 * movie in name order for each category, including the movie it is based on. Similar items are
 * ranked properly.
 */
class HomeDiscoveryRows(
	private val context: Context,
	private val api: ApiClient,
) {
	suspend fun load(): List<HomeFragmentRow> = buildList {
		runCatching { addAll(becauseYouWatched()) }.onFailure { Timber.w(it, "Unable to load because you watched rows") }
		add(favorites())
	}

	private suspend fun becauseYouWatched(): List<HomeFragmentRow> {
		val recentlyWatched = api.itemsApi.getItems(
			includeItemTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE),
			isPlayed = true,
			sortBy = setOf(ItemSortBy.DATE_PLAYED),
			sortOrder = setOf(SortOrder.DESCENDING),
			recursive = true,
			limit = RECENTLY_WATCHED_LIMIT,
			enableImages = false,
			enableTotalRecordCount = false,
		).content.items

		return recentlyWatched.becauseYouWatchedSeeds(BECAUSE_YOU_WATCHED_ROWS).map { seed ->
			val query = GetSimilarItemsRequest(
				itemId = seed.id,
				fields = ItemRepository.browseFields,
				limit = SIMILAR_LIMIT,
			)

			HomeFragmentBrowseRowDefRow(
				BrowseRowDef(context.getString(R.string.because_you_watched, seed.name), query, seed.queryType)
			)
		}
	}

	private fun favorites(): HomeFragmentRow {
		val query = GetItemsRequest(
			isFavorite = true,
			includeItemTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
			recursive = true,
			sortBy = setOf(ItemSortBy.DATE_CREATED),
			sortOrder = setOf(SortOrder.DESCENDING),
			fields = ItemRepository.browseFields,
			imageTypeLimit = 1,
			enableTotalRecordCount = false,
		)

		return HomeFragmentBrowseRowDefRow(BrowseRowDef(context.getString(R.string.lbl_favorites), query, FAVORITES_LIMIT))
	}

	companion object {
		private const val RECENTLY_WATCHED_LIMIT = 20
		private const val BECAUSE_YOU_WATCHED_ROWS = 2
		private const val SIMILAR_LIMIT = 20
		private const val FAVORITES_LIMIT = 40
	}
}

internal data class BecauseYouWatchedSeed(
	val id: UUID,
	val name: String,
	val queryType: QueryType,
)

/**
 * The distinct movies and series (for episodes) in this recently watched list, most recent first.
 */
internal fun List<BaseItemDto>.becauseYouWatchedSeeds(max: Int): List<BecauseYouWatchedSeed> = asSequence()
	.mapNotNull { item ->
		when (item.type) {
			BaseItemKind.MOVIE -> item.name?.let { BecauseYouWatchedSeed(item.id, it, QueryType.SimilarMovies) }
			BaseItemKind.EPISODE -> {
				val seriesId = item.seriesId
				val seriesName = item.seriesName
				if (seriesId != null && seriesName != null) BecauseYouWatchedSeed(seriesId, seriesName, QueryType.SimilarSeries)
				else null
			}

			else -> null
		}
	}
	.distinctBy { it.id }
	.take(max)
	.toList()
