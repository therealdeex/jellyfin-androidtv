package org.jellyfin.androidtv.fork.home

import android.content.Context
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.Row
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.androidtv.ui.itemhandling.BaseItemDtoBaseRowItem
import org.jellyfin.androidtv.ui.itemhandling.ItemRowAdapter
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber

/**
 * A row of large cards at the top of home for the newest movies and series that are not watched
 * yet: backdrop, logo (or title), year, rating, runtime, genres and overview. Left and right move
 * between titles, select opens the details and the play key plays, like any other home card.
 *
 * The row is an [ItemRowAdapter], so home refreshes it with the other rows when the server reports
 * changed user data or library content. It is removed when there is nothing to show.
 *
 * Must be used from the main thread; [scope] should be the home fragment's lifecycle scope.
 */
class HomeFragmentSpotlightRow(
	private val scope: CoroutineScope,
	private val api: ApiClient,
) : HomeFragmentRow {
	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		val rowAdapter = SpotlightRowAdapter(context, rowsAdapter)
		// No header, the cards speak for themselves
		val row = ListRow(rowAdapter)
		rowAdapter.row = row
		rowsAdapter.add(row)
		rowAdapter.Retrieve()
	}

	private inner class SpotlightRowAdapter(
		context: Context,
		private val rowsAdapter: MutableObjectAdapter<Row>,
	) : ItemRowAdapter(context, emptyList<BaseItemDto>(), SpotlightPresenter(), rowsAdapter, true) {
		var row: Row? = null
		private var job: Job? = null

		// Replaces the static item loading of the base class. No re-retrieve triggers are set, so
		// home only calls this for a forced refresh.
		override fun Retrieve() {
			job?.cancel()
			job = scope.launch {
				val items = loadSpotlightItems() ?: return@launch
				val row = row ?: return@launch
				if (items.isEmpty()) {
					rowsAdapter.remove(row)
				} else {
					replaceAll(items.map { BaseItemDtoBaseRowItem(it) })
				}
			}
		}
	}

	private suspend fun loadSpotlightItems(): List<BaseItemDto>? = try {
		withContext(Dispatchers.IO) {
			api.itemsApi.getItems(spotlightQuery).content.items.spotlightItems()
		}
	} catch (err: ApiClientException) {
		Timber.w(err, "Unable to load spotlight items")
		null
	}

	companion object {
		const val SPOTLIGHT_LIMIT = 6

		// More than needed: on Jellyfin 10.11 isPlayed does not filter series, so watched series are
		// dropped by spotlightItems()
		private const val CANDIDATE_LIMIT = 20

		val spotlightQuery = GetItemsRequest(
			includeItemTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
			isPlayed = false,
			// Only titles with a backdrop, the card is built around it
			imageTypes = setOf(ImageType.BACKDROP),
			recursive = true,
			sortBy = setOf(ItemSortBy.DATE_CREATED),
			sortOrder = setOf(SortOrder.DESCENDING),
			fields = ItemRepository.browseFields,
			imageTypeLimit = 1,
			limit = CANDIDATE_LIMIT,
			enableTotalRecordCount = false,
		)
	}
}

/**
 * The titles to show in the spotlight: those not watched yet, newest first.
 */
internal fun List<BaseItemDto>.spotlightItems(): List<BaseItemDto> = asSequence()
	.filter { it.userData?.played != true }
	.take(HomeFragmentSpotlightRow.SPOTLIGHT_LIMIT)
	.toList()
