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
 * Places the [HomeDiscoveryRows] at this row's position on the home screen once they are loaded,
 * so the other rows don't wait for them. [refresh] replaces the "Because you watched" rows when
 * the most recently watched titles changed.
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
	private var seeds: List<BecauseYouWatchedSeed>? = null
	private var seedRows: List<Row> = emptyList()
	private var job: Job? = null

	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		this.context = context
		this.cardPresenter = cardPresenter
		this.rowsAdapter = rowsAdapter
		rowsAbove = rowsAdapter.toList()

		job = scope.launch {
			val seeds = discovery.loadSeeds().orEmpty()
			showSeeds(seeds)
			add(discovery.favorites(), insertIndex() + seedRows.size)
		}
	}

	fun refresh() {
		if (rowsAdapter == null || job?.isActive == true) return

		job = scope.launch {
			val seeds = discovery.loadSeeds() ?: return@launch
			if (seeds != this@HomeFragmentDiscoveryRow.seeds) showSeeds(seeds)
		}
	}

	private fun showSeeds(seeds: List<BecauseYouWatchedSeed>) {
		val rowsAdapter = rowsAdapter ?: return
		seedRows.forEach(rowsAdapter::remove)

		val index = insertIndex()
		seedRows = seeds.mapIndexedNotNull { i, seed -> add(discovery.becauseYouWatched(seed), index + i) }
		this.seeds = seeds
	}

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
