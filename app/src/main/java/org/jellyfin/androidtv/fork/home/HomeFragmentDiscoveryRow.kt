package org.jellyfin.androidtv.fork.home

import android.content.Context
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.Row
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.androidtv.ui.itemhandling.BaseItemDtoBaseRowItem
import org.jellyfin.androidtv.ui.itemhandling.ItemRowAdapter
import org.jellyfin.androidtv.ui.itemhandling.refreshItem
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.util.UUID

/**
 * Places the discovery rows ("Because you watched" above Favorites) after the rows that were already
 * in the home adapter. Favorites is added right away; "Because you watched" rows are added once their
 * similar items have loaded, and rows with nothing unwatched left stay off screen. Honors the
 * [ForkPreferences] row toggles and updates in place on `UserDataChanged`.
 *
 * Must be used from the main thread; [scope] should be the home fragment's lifecycle scope.
 */
class HomeFragmentDiscoveryRow(
	private val scope: CoroutineScope,
	private val discovery: HomeDiscoveryRows,
	private val preferences: ForkPreferences,
	private val lifecycleOwner: LifecycleOwner,
) : HomeFragmentRow {
	private var context: Context? = null
	private var cardPresenter: CardPresenter? = null
	private var rowsAdapter: MutableObjectAdapter<Row>? = null

	// Rows above this one, the discovery rows go after the last of them that is still shown
	private var rowsAbove: List<Row> = emptyList()

	private var favoritesRow: ListRow? = null
	private var favoritesRowAdapter: DiscoveryItemRowAdapter? = null
	private var favoritesLoaded = false
	private var favoritesHasItems = false

	private var seedOrder: List<BecauseYouWatchedSeed> = emptyList()
	private val seedRows = mutableMapOf<BecauseYouWatchedSeed, ListRow>()
	private val seedLoaded = mutableSetOf<BecauseYouWatchedSeed>()
	private val seedHasItems = mutableMapOf<BecauseYouWatchedSeed, Boolean>()

	private var job: Job? = null

	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		this.context = context
		this.cardPresenter = cardPresenter
		this.rowsAdapter = rowsAdapter
		rowsAbove = rowsAdapter.toList()

		syncRows()
		if (preferences[ForkPreferences.favoritesRow]) getOrCreateFavoritesAdapter().Retrieve()
		reloadSeeds()
	}

	fun refresh() {
		val rowsAdapter = rowsAdapter ?: return
		syncRows()

		if (preferences[ForkPreferences.favoritesRow] && favoritesLoaded) favoritesRowAdapter?.Retrieve()
		reloadSeeds()
	}

	/**
	 * Updates Favorites and the "Because you watched" rows for a `UserDataChanged` message without
	 * rebuilding rows that are unaffected.
	 */
	fun onUserDataChanged(changes: List<UserItemDataDto>) {
		if (changes.isEmpty()) return

		if (preferences[ForkPreferences.favoritesRow]) {
			val adapter = getOrCreateFavoritesAdapter()
			val update = favoritesRowUpdate(adapter.itemIds(), changes, favoritesEnabled = true)
			if (update != null) {
				if (update.requery) {
					adapter.Retrieve() // onLoaded re-attaches Favorites via syncRows()
				} else {
					refreshItems(adapter, update.refreshIds)
					syncRows()
				}
			}
		} else {
			syncRows()
		}

		if (preferences[ForkPreferences.becauseYouWatchedRow]) {
			for ((seed, row) in seedRows.toMap()) {
				val adapter = row.adapter as? DiscoveryItemRowAdapter ?: continue
				val update = rowUserDataUpdates(adapter.itemIds(), changes, removeWatched = true)
				if (update.removeIds.isNotEmpty()) {
					adapter.filterIsInstance<BaseItemDtoBaseRowItem>()
						.filter { it.baseItem?.id in update.removeIds }
						.forEach(adapter::remove)
					if (adapter.size() == 0) {
						seedLoaded += seed
						seedHasItems[seed] = false
					}
				}
				refreshItems(adapter, update.refreshIds)
			}
			syncRows()
		}
	}

	private fun reloadSeeds() {
		if (!preferences[ForkPreferences.becauseYouWatchedRow] || job?.isActive == true) return
		job = scope.launch {
			val seeds = discovery.loadSeeds() ?: return@launch
			applySeeds(seeds)
		}
	}

	private fun applySeeds(seeds: List<BecauseYouWatchedSeed>) {
		if (!preferences[ForkPreferences.becauseYouWatchedRow]) return

		(seedRows.keys - seeds.toSet()).toList().forEach { removed ->
			seedRows.remove(removed)?.let { rowsAdapter?.remove(it) }
			seedLoaded.remove(removed)
			seedHasItems.remove(removed)
		}
		seedOrder = seeds

		for (seed in seeds) {
			val existing = seedRows[seed]
			if (existing == null) {
				val row = createSeedRow(seed)
				seedRows[seed] = row
				(row.adapter as DiscoveryItemRowAdapter).Retrieve()
			} else if (seedLoaded.contains(seed) && seedHasItems[seed] == false) {
				// Retry rows that came up empty (e.g. after a transient failure)
				(existing.adapter as? DiscoveryItemRowAdapter)?.Retrieve()
			}
		}
		syncRows()
	}

	private fun createSeedRow(seed: BecauseYouWatchedSeed): ListRow {
		val rowAdapter = DiscoveryItemRowAdapter(
			context = context ?: error("No context"),
			queryType = seed.queryType,
			presenter = cardPresenter ?: error("No card presenter"),
			parent = rowsAdapter ?: error("No rows adapter"),
			scope = scope,
			loader = { discovery.loadSimilar(seed) },
			onLoaded = { count ->
				seedLoaded += seed
				seedHasItems[seed] = count > 0
				syncRows()
			},
		)
		val listRow = ListRow(HeaderItem(discovery.similarHeader(seed)), rowAdapter)
		rowAdapter.setRow(listRow)
		return listRow
	}

	private fun getOrCreateFavoritesAdapter(): DiscoveryItemRowAdapter {
		favoritesRowAdapter?.let { return it }

		val rowAdapter = DiscoveryItemRowAdapter(
			context = context ?: error("No context"),
			queryType = QueryType.Items,
			presenter = cardPresenter ?: error("No card presenter"),
			parent = rowsAdapter ?: error("No rows adapter"),
			scope = scope,
			loader = { discovery.loadFavorites() },
			onLoaded = { count ->
				favoritesLoaded = true
				favoritesHasItems = count > 0
				syncRows()
			},
		)
		val row = ListRow(HeaderItem(discovery.favoritesHeader()), rowAdapter)
		rowAdapter.setRow(row)
		favoritesRowAdapter = rowAdapter
		favoritesRow = row
		return rowAdapter
	}

	// Places the visible discovery rows consecutively right after rowsAbove, without touching rows that
	// are already in their final spot so focus stays put.
	private fun syncRows() {
		val adapter = rowsAdapter ?: return
		val managed = (seedRows.values + listOfNotNull(favoritesRow)).distinct()
		val bywEnabled = preferences[ForkPreferences.becauseYouWatchedRow]
		val favoritesEnabled = preferences[ForkPreferences.favoritesRow]

		val desired = mutableListOf<Row>()
		if (bywEnabled) {
			for (seed in seedOrder) {
				val row = seedRows[seed] ?: continue
				if (!seedLoaded.contains(seed) || seedHasItems[seed] == true) desired.add(row)
			}
		}

		val favRow = favoritesRow
		if (favoritesEnabled && favRow != null && (!favoritesLoaded || favoritesHasItems)) {
			desired.add(favRow)
		}

		for (row in managed) {
			if (row !in desired) adapter.remove(row)
		}

		if (!bywEnabled) {
			seedOrder = emptyList()
			seedRows.clear()
			seedLoaded.clear()
			seedHasItems.clear()
		}

		var index = insertIndex()
		for (row in desired) {
			val at = adapter.indexOf(row)
			when {
				at == -1 -> adapter.add(index, row)
				at != index -> {
					adapter.removeAt(at)
					adapter.add(index, row)
				}
			}
			index++
		}
	}

	private fun insertIndex(): Int {
		val rowsAdapter = rowsAdapter ?: return 0
		return rowsAbove.maxOfOrNull { rowsAdapter.indexOf(it) + 1 } ?: 0
	}

	private fun DiscoveryItemRowAdapter.itemIds() = filterIsInstance<BaseItemDtoBaseRowItem>()
		.mapNotNull { it.baseItem?.id }

	private fun refreshItems(adapter: ItemRowAdapter, ids: Set<UUID>) {
		if (ids.isEmpty()) return
		adapter.filterIsInstance<BaseItemDtoBaseRowItem>()
			.filter { it.baseItem?.id in ids }
			.forEach { adapter.refreshItem(discovery.api, lifecycleOwner, it) }
	}
}
