package org.jellyfin.androidtv.fork.home

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.ChangeTriggerType
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.ui.browsing.BrowseRowDef
import org.jellyfin.androidtv.ui.home.HomeFragmentBrowseRowDefRow
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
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
	/**
	 * The titles to show "Because you watched" rows for, or null when they could not be loaded.
	 */
	suspend fun loadSeeds(): List<BecauseYouWatchedSeed>? = try {
		withContext(Dispatchers.IO) {
			// Page through the watch history, a binge of one series can fill a whole page
			val history = mutableListOf<BaseItemDto>()
			var seeds: List<BecauseYouWatchedSeed>
			do {
				val page = api.itemsApi.getItems(
					includeItemTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE),
					isPlayed = true,
					sortBy = setOf(ItemSortBy.DATE_PLAYED),
					sortOrder = setOf(SortOrder.DESCENDING),
					recursive = true,
					startIndex = history.size,
					limit = HISTORY_PAGE_SIZE,
					enableImages = false,
					enableTotalRecordCount = false,
				).content.items
				history += page
				seeds = history.becauseYouWatchedSeeds(BECAUSE_YOU_WATCHED_ROWS)
			} while (seeds.size < BECAUSE_YOU_WATCHED_ROWS && page.size == HISTORY_PAGE_SIZE && history.size < HISTORY_MAX)
			seeds
		}
	} catch (err: ApiClientException) {
		Timber.w(err, "Unable to load because you watched seeds")
		null
	}

	fun becauseYouWatched(seed: BecauseYouWatchedSeed): HomeFragmentRow {
		val query = GetSimilarItemsRequest(
			itemId = seed.id,
			fields = ItemRepository.browseFields,
			limit = SIMILAR_LIMIT,
		)

		return HomeFragmentBrowseRowDefRow(
			BrowseRowDef(context.getString(R.string.because_you_watched, seed.name), query, seed.queryType)
		)
	}

	fun favorites(): HomeFragmentRow {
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

		return HomeFragmentBrowseRowDefRow(
			BrowseRowDef(
				context.getString(R.string.lbl_favorites),
				query,
				FAVORITES_LIMIT,
				arrayOf(ChangeTriggerType.FavoriteUpdate, ChangeTriggerType.LibraryUpdated),
			)
		)
	}

	companion object {
		private const val HISTORY_PAGE_SIZE = 50
		private const val HISTORY_MAX = 200
		private const val BECAUSE_YOU_WATCHED_ROWS = 2
		private const val SIMILAR_LIMIT = 20
		private const val FAVORITES_LIMIT = 40
	}
}

data class BecauseYouWatchedSeed(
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
