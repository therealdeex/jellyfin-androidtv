package org.jellyfin.androidtv.fork.home

import android.content.Context
import androidx.leanback.widget.Row
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter

/**
 * Places the [HomeDiscoveryRows] at this row's position on the home screen: Favorites right away,
 * and the "Because you watched" rows above it once the watch history is loaded, so no other row
 * waits for them. [refresh] updates the "Because you watched" rows when the most recently watched
 * titles changed.
 *
 * Must be used from the main thread; [scope] should be the home fragment's lifecycle scope.
 */
class HomeFragmentDiscoveryRow(
	private val scope: CoroutineScope,
	private val discovery: HomeDiscoveryRows,
) : HomeFragmentRow {
	private var context: Context? = null
	private var cardPresenter: CardPresenter? = null
	private var rowsAdapter: MutableObjectAdapter<Row>? = null

	// Rows above this one, the discovery rows go after the last of them that is still shown
	private var rowsAbove: List<Row> = emptyList()
	private var favoritesRow: Row? = null
	private var seedRows: Map<BecauseYouWatchedSeed, Row>? = null
	private var job: Job? = null

	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		this.context = context
		this.cardPresenter = cardPresenter
		this.rowsAdapter = rowsAdapter
		rowsAbove = rowsAdapter.toList()

		favoritesRow = add(discovery.favorites(), insertIndex())
		job = scope.launch { showSeeds(discovery.loadSeeds().orEmpty()) }
	}

	fun refresh() {
		if (rowsAdapter == null || job?.isActive == true) return

		job = scope.launch {
			val seeds = discovery.loadSeeds() ?: return@launch
			if (seeds != seedRows?.keys?.toList()) showSeeds(seeds)
		}
	}

	private fun showSeeds(seeds: List<BecauseYouWatchedSeed>) {
		val rowsAdapter = rowsAdapter ?: return

		// Reuse the rows of titles that are still shown, so focus stays on them, and put all rows in
		// watch order. A row removed for having no similar items is created again.
		val current = seedRows.orEmpty()
		current.filterKeys { it !in seeds }.values.forEach(rowsAdapter::remove)
		val kept = current.filterValues { rowsAdapter.indexOf(it) >= 0 }
		var index = kept.values.minOfOrNull(rowsAdapter::indexOf) ?: seedsIndex()

		seedRows = buildMap {
			for (seed in seeds) {
				val keptRow = kept[seed]
				val row = if (keptRow != null) {
					// Rows placed so far are above index, so a kept row not placed yet is at or below it
					val at = rowsAdapter.indexOf(keptRow)
					if (at != index) {
						rowsAdapter.removeAt(at)
						rowsAdapter.add(index, keptRow)
					}
					keptRow
				} else {
					add(discovery.becauseYouWatched(seed), index)
				}

				if (row != null) {
					put(seed, row)
					index++
				}
			}
		}
	}

	// Above Favorites while it is shown, otherwise at this row's position
	private fun seedsIndex(): Int = favoritesRow
		?.let { rowsAdapter?.indexOf(it) }
		?.takeIf { it >= 0 }
		?: insertIndex()

	private fun insertIndex(): Int {
		val rowsAdapter = rowsAdapter ?: return 0
		return rowsAbove.maxOfOrNull { rowsAdapter.indexOf(it) + 1 } ?: 0
	}

	// HomeFragmentRow can only append, so move the new row to its place
	private fun add(row: HomeFragmentRow, index: Int): Row? {
		val rowsAdapter = rowsAdapter ?: return null
		row.addToRowsAdapter(context ?: return null, cardPresenter ?: return null, rowsAdapter)

		val added = rowsAdapter.get(rowsAdapter.size() - 1) ?: return null
		rowsAdapter.removeAt(rowsAdapter.size() - 1)
		rowsAdapter.add(index.coerceAtMost(rowsAdapter.size()), added)
		return added
	}
}
