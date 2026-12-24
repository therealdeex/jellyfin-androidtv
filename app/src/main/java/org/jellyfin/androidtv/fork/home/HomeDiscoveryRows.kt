package org.jellyfin.androidtv.fork.home

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.UserItemDataDto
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
	val api: ApiClient,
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

	fun similarQuery(seed: BecauseYouWatchedSeed): GetSimilarItemsRequest = GetSimilarItemsRequest(
		itemId = seed.id,
		fields = ItemRepository.browseFields,
		limit = SIMILAR_FETCH_LIMIT,
	)

	fun similarHeader(seed: BecauseYouWatchedSeed): String = context.getString(R.string.because_you_watched, seed.name)

	suspend fun loadSimilar(seed: BecauseYouWatchedSeed): List<BaseItemDto>? = try {
		withContext(Dispatchers.IO) {
			api.libraryApi.getSimilarItems(similarQuery(seed)).content.items
				.unwatchedSimilarItems(SIMILAR_LIMIT)
		}
	} catch (err: ApiClientException) {
		Timber.w(err, "Unable to load similar items")
		null
	}

	fun favoritesQuery(): GetItemsRequest = GetItemsRequest(
		isFavorite = true,
		includeItemTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
		recursive = true,
		sortBy = setOf(ItemSortBy.DATE_CREATED),
		sortOrder = setOf(SortOrder.DESCENDING),
		fields = ItemRepository.browseFields,
		imageTypeLimit = 1,
		enableTotalRecordCount = false,
		limit = FAVORITES_LIMIT,
	)

	suspend fun loadFavorites(): List<BaseItemDto>? = try {
		withContext(Dispatchers.IO) {
			api.itemsApi.getItems(favoritesQuery()).content.items
		}
	} catch (err: ApiClientException) {
		Timber.w(err, "Unable to load favorites")
		null
	}

	fun favoritesHeader(): String = context.getString(R.string.lbl_favorites)

	companion object {
		private const val HISTORY_PAGE_SIZE = 50
		private const val HISTORY_MAX = 200
		private const val BECAUSE_YOU_WATCHED_ROWS = 2
		private const val SIMILAR_FETCH_LIMIT = 50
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

/**
 * Unwatched titles for "Because you watched". Series with no unwatched episodes are dropped too, since
 * on Jellyfin 10.11 `played` on a series is not always set.
 */
internal fun List<BaseItemDto>.unwatchedSimilarItems(limit: Int): List<BaseItemDto> = asSequence()
	.filter { it.userData?.played != true && it.userData?.unplayedItemCount != 0 }
	.take(limit)
	.toList()

internal fun UserItemDataDto.marksWatched(): Boolean = played || unplayedItemCount == 0

internal data class RowUserDataUpdates(
	val refreshIds: Set<UUID>,
	val removeIds: Set<UUID>,
)

/**
 * Which cards of an existing row to refresh in place and which to remove on a `UserDataChanged` event.
 */
internal fun rowUserDataUpdates(
	rowItemIds: List<UUID>,
	changes: List<UserItemDataDto>,
	removeWatched: Boolean,
): RowUserDataUpdates {
	val byId = changes.associateBy { it.itemId }
	val present = rowItemIds.filter { it in byId }
	val remove = if (removeWatched) present.filter { byId.getValue(it).marksWatched() }.toSet() else emptySet()
	return RowUserDataUpdates(
		refreshIds = present.toSet() - remove,
		removeIds = remove,
	)
}

internal data class FavoritesRowUpdate(
	/** Re-fetch Favorites because items were favorited or unfavorited, or nothing is shown yet. */
	val requery: Boolean,
	/** Items already in Favorites whose metadata only changed (e.g. watched state). */
	val refreshIds: Set<UUID>,
)

/**
 * Decides how to update Favorites on a `UserDataChanged` event. Additions also cover the first favorite
 * being added while Favorites is not shown, which triggers a requery so the row comes back.
 */
internal fun favoritesRowUpdate(
	rowItemIds: Collection<UUID>,
	changes: List<UserItemDataDto>,
	favoritesEnabled: Boolean,
): FavoritesRowUpdate? {
	if (!favoritesEnabled) return null
	val shown = rowItemIds.toSet()
	val additions = changes.any { it.isFavorite && it.itemId !in shown }
	val removals = changes.any { !it.isFavorite && it.itemId in shown }
	return FavoritesRowUpdate(
		requery = additions || removals,
		refreshIds = changes.filter { it.isFavorite && it.itemId in shown }.map { it.itemId }.toSet(),
	)
}
