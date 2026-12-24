package org.jellyfin.androidtv.fork.home

import android.content.Context
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.androidtv.ui.itemhandling.BaseItemDtoBaseRowItem
import org.jellyfin.androidtv.ui.itemhandling.ItemRowAdapter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Row adapter whose contents come from [loader] instead of the upstream `Retrieve()` queries, with a
 * chunk size of 0 so leanback's incremental paging never mixes in its own results. Membership in the
 * parent rows is left to [HomeFragmentDiscoveryRow] via [onLoaded].
 */
class DiscoveryItemRowAdapter(
	context: Context,
	queryType: QueryType,
	presenter: Presenter,
	parent: MutableObjectAdapter<Row>,
	private val scope: CoroutineScope,
	private val loader: suspend () -> List<BaseItemDto>?,
	private val onLoaded: (count: Int) -> Unit,
) : ItemRowAdapter(context, null, 0, false, false, presenter, parent, queryType) {
	private var job: Job? = null

	override fun Retrieve() {
		if (job?.isActive == true) return
		job = scope.launch {
			val items = loader() ?: return@launch
			replaceAll(items.map { BaseItemDtoBaseRowItem(it) })
			onLoaded(items.size)
		}
	}
}
