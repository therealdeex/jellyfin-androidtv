package org.jellyfin.androidtv.ui.presentation

import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.leanback.widget.RowPresenter
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.fork.stage.StageInfoView
import org.jellyfin.androidtv.ui.DetailRowView
import org.jellyfin.androidtv.ui.itemdetail.MyDetailsOverviewRow
import org.jellyfin.androidtv.util.InfoLayoutHelper
import org.jellyfin.androidtv.util.MarkdownRenderer
import org.jellyfin.androidtv.util.dp
import org.jellyfin.sdk.model.api.BaseItemKind

class MyDetailsOverviewRowPresenter(
	private val markdownRenderer: MarkdownRenderer,
) : RowPresenter() {
	class ViewHolder(
		private val detailRowView: DetailRowView,
		private val markdownRenderer: MarkdownRenderer,
	) : RowPresenter.ViewHolder(detailRowView) {
		private val binding get() = detailRowView.binding

		// Fork: the views of fork_row_details.xml, null for titles that aren't on the stage
		private val stageInfo: StageInfoView? = detailRowView.findViewById(R.id.stageInfo)
		private val stageCredits: TextView? = detailRowView.findViewById(R.id.stageCredits)

		private fun updateCredits() {
			val credits = listOf(binding.infoTitle1 to binding.infoValue1, binding.infoTitle3 to binding.infoValue3)
				.filter { (_, value) -> !value.text.isNullOrBlank() && value.text != "0" }
				.joinToString("  ·  ") { (title, value) -> "${title.text} ${value.text}" }
			stageCredits?.text = credits
		}

		fun setItem(row: MyDetailsOverviewRow) {
			stageInfo?.setItem(row.item) // Fork
			setTitle(row.item.name)

			InfoLayoutHelper.addInfoRow(view.context, row.item, row.item.mediaSources?.getOrNull(row.selectedMediaSourceIndex), binding.fdMainInfoRow, false)
			binding.fdGenreRow.text = row.item.genres?.joinToString(" / ")

			binding.infoTitle1.text = row.infoItem1?.label
			binding.infoValue1.text = row.infoItem1?.value

			binding.infoTitle2.text = row.infoItem2?.label
			binding.infoValue2.text = row.infoItem2?.value

			binding.infoTitle3.text = row.infoItem3?.label
			binding.infoValue3.text = row.infoItem3?.value

			updateCredits() // Fork
			if (stageInfo == null) binding.mainImage.load(row.imageDrawable, null, null, 1.0, 0) // Fork: the stage has the logo

			setSummary(row.summary)

			// Fork: only leave space on the left when there's something to put there
			if (stageInfo == null) {
				val hasInfo = listOf(binding.infoTitle1, binding.infoTitle2, binding.infoTitle3).any { !it.text.isNullOrBlank() }
				binding.guideMainStart.setGuidelineBegin(if (hasInfo) 170.dp(view.context) else 56.dp(view.context))
			}

			if (row.item.type == BaseItemKind.PERSON) {
				binding.fdSummaryText.maxLines = 9
				binding.fdGenreRow.isVisible = false
			}

			binding.fdButtonRow.removeAllViews()
			for (button in row.actions) {
				val parent = button.parent
				if (parent is ViewGroup) parent.removeView(button)

				binding.fdButtonRow.addView(button)
			}
		}

		fun setTitle(title: String?) {
			binding.fdTitle.text = title
		}

		fun setSummary(summary: String?) {
			binding.fdSummaryText.text = summary?.let { markdownRenderer.toMarkdownSpanned(it) }
		}

		fun setInfoValue3(text: String?) {
			binding.infoValue3.text = text
			updateCredits() // Fork
		}
	}

	// Fork: whether the item is on the stage, set before the row is shown
	var onStage: Boolean = false

	var viewHolder: ViewHolder? = null
		private set

	init {
		syncActivatePolicy = SYNC_ACTIVATED_CUSTOM
	}

	override fun createRowViewHolder(parent: ViewGroup): ViewHolder {
		val view = DetailRowView(parent.context, onStage = onStage)
		viewHolder = ViewHolder(view, markdownRenderer)
		return viewHolder!!
	}

	override fun onBindRowViewHolder(viewHolder: RowPresenter.ViewHolder, item: Any) {
		super.onBindRowViewHolder(viewHolder, item)
		if (item !is MyDetailsOverviewRow) return
		if (viewHolder !is ViewHolder) return

		viewHolder.setItem(item)
	}

	override fun onSelectLevelChanged(holder: RowPresenter.ViewHolder) = Unit
}
