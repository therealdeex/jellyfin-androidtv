package org.jellyfin.androidtv.fork.stage

import androidx.leanback.widget.OnItemViewSelectedListener
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import androidx.leanback.widget.RowPresenter

/**
 * Leaves out what isn't a selection. While the rows of a screen load, Leanback reports every empty row it adds as
 * selected, without an item. When that comes after the title that really is selected, it would empty the stage.
 */
class RowSelectionListener(private val listener: OnItemViewSelectedListener) : OnItemViewSelectedListener {
	private var hasSelection = false

	override fun onItemSelected(
		itemViewHolder: Presenter.ViewHolder?,
		item: Any?,
		rowViewHolder: RowPresenter.ViewHolder?,
		row: Row?,
	) {
		if (item != null) hasSelection = true
		if (item != null || !hasSelection) listener.onItemSelected(itemViewHolder, item, rowViewHolder, row)
	}
}
