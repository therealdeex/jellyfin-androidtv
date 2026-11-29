package org.jellyfin.androidtv.fork.home

import androidx.leanback.widget.FocusHighlight
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.ObjectAdapter
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.PresenterSelector
import androidx.leanback.widget.RowPresenter
import org.jellyfin.androidtv.ui.presentation.CustomRowHeaderPresenter

/**
 * The spotlight row, so [HomeRowPresenterSelector] can present it with [SpotlightRowPresenter].
 */
class SpotlightListRow(adapter: ObjectAdapter) : ListRow(adapter)

/**
 * Like the other home rows, but the cards don't zoom on focus. Some WebViews (Fire TV) play the trailer
 * in a SurfaceView, which follows the card's position but not its scale.
 */
class SpotlightRowPresenter : ListRowPresenter(FocusHighlight.ZOOM_FACTOR_NONE) {
	init {
		// No header, like the other home rows without one
		headerPresenter = CustomRowHeaderPresenter().apply { setNullItemVisibilityGone(true) }
		shadowEnabled = false
	}

	override fun isUsingDefaultShadow() = false

	override fun onSelectLevelChanged(holder: RowPresenter.ViewHolder) = Unit
}

/**
 * Presents [SpotlightListRow] with [SpotlightRowPresenter] and every other row with [default].
 */
class HomeRowPresenterSelector(private val default: Presenter) : PresenterSelector() {
	private val spotlight = SpotlightRowPresenter()

	override fun getPresenter(item: Any?): Presenter = if (item is SpotlightListRow) spotlight else default

	override fun getPresenters(): Array<Presenter> = arrayOf(default, spotlight)
}
