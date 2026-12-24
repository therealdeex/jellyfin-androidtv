package org.jellyfin.androidtv.fork.stage

import android.os.Bundle
import android.view.View
import androidx.leanback.app.RowsSupportFragment
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.browsing.AutoFocusRowsFragment
import org.jellyfin.androidtv.ui.browsing.moveGridFocus

/** Rows below the stage, with a navigation bar above it. */
class StageRowsFragment : AutoFocusRowsFragment() {
	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		alignBelowStage()
		// Up from the first row goes to the navigation bar
		verticalGridView.setOnUnhandledKeyListener { event -> verticalGridView.moveGridFocus(event) }
	}
}

/** Keep the selected row at the top, with only its header above it. */
fun RowsSupportFragment.alignBelowStage() = setAlignment(resources.getDimensionPixelSize(R.dimen.fork_row_header_height))
