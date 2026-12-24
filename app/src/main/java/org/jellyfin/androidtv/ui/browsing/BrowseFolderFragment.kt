package org.jellyfin.androidtv.ui.browsing

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.OnItemViewSelectedListener
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import androidx.leanback.widget.RowPresenter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.Extras
import org.jellyfin.androidtv.constant.ImageType
import org.jellyfin.androidtv.fork.nav.NavBarView
import org.jellyfin.androidtv.fork.stage.StageBinding
import org.jellyfin.androidtv.fork.stage.StageLayout
import org.jellyfin.androidtv.fork.stage.StageRowsFragment
import org.jellyfin.androidtv.ui.itemhandling.BaseRowItem
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncher
import org.jellyfin.androidtv.ui.itemhandling.ItemRowAdapter
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter
import org.jellyfin.androidtv.ui.presentation.PositionableListRowPresenter
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.android.ext.android.inject

// Fork: rows below the stage instead of a BrowseSupportFragment
abstract class BrowseFolderFragment : Fragment(R.layout.enhanced_detail_browse), RowLoader {
	protected var folder: BaseItemDto? = null
	protected var includeType: String? = null

	protected var rows = mutableListOf<BrowseRowDef>()

	private lateinit var stage: StageBinding
	private var rowsFragment: RowsSupportFragment? = null
	private var rowsAdapter: MutableObjectAdapter<Row>? = null
	private val itemLauncher by inject<ItemLauncher>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)

		// Parse intent
		folder = Json.decodeFromString<BaseItemDto>(arguments?.getString(Extras.Folder)!!)
		includeType = arguments?.getString(Extras.IncludeType)

		stage = StageBinding.create(this, StageLayout.HERO)

		// Initialize
		lifecycleScope.launch {
			lifecycle.repeatOnLifecycle(Lifecycle.State.CREATED) {
				setupQueries(this@BrowseFolderFragment)
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		view.findViewById<NavBarView>(R.id.navBar).setLibrary(folder?.id)

		val fragment = childFragmentManager.findFragmentById(R.id.rowsFragment) as? RowsSupportFragment
			?: StageRowsFragment().also { childFragmentManager.beginTransaction().replace(R.id.rowsFragment, it).commit() }
		rowsFragment = fragment
		rowsAdapter?.let { fragment.adapter = it }

		// Add event listeners
		fragment.onItemViewClickedListener = OnItemViewClickedListener { _: Presenter.ViewHolder?, item: Any?, _: RowPresenter.ViewHolder?, row: Row ->
			if (item is BaseRowItem) {
				itemLauncher.launch(
					item,
					(row as ListRow).adapter as ItemRowAdapter,
					requireContext()
				)
			}
		}
		fragment.onItemViewSelectedListener = OnItemViewSelectedListener { _: Presenter.ViewHolder?, item: Any?, _: RowPresenter.ViewHolder?, row: Row ->
			if (item !is BaseRowItem) {
				stage.showText(folder?.name)
			} else {
				val adapter = (row as? ListRow)?.adapter
				if (adapter is ItemRowAdapter) adapter.loadMoreItemsIfNeeded(adapter.indexOf(item))

				stage.show(item)
			}
		}
	}

	override fun onDestroyView() {
		super.onDestroyView()
		rowsFragment = null
	}

	protected abstract suspend fun setupQueries(rowLoader: RowLoader)

	override fun loadRows(rows: MutableList<BrowseRowDef>) {
		val mutableAdapter = MutableObjectAdapter<Row>(PositionableListRowPresenter()).also {
			rowsAdapter = it
			rowsFragment?.adapter = it
		}

		val cardPresenter = CardPresenter(
			showInfo = false,
			imageType = ImageType.POSTER,
			staticHeight = 150,
			uniformAspect = false,
			titleOnStage = true,
		)

		for (def in rows) {
			ItemRowAdapter(
				requireContext(),
				def.query,
				def.chunkSize,
				def.preferParentThumb,
				def.isStaticHeight,
				cardPresenter,
				mutableAdapter,
				def.queryType
			).apply {
				val row = ListRow(HeaderItem(def.headerText), this)
				setReRetrieveTriggers(def.changeTriggers)
				setRow(row)
				Retrieve()
				mutableAdapter.add(row)
			}
		}
	}
}
