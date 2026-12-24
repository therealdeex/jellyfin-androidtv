package org.jellyfin.androidtv.fork.stage

import android.content.Context
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.jellyfin.androidtv.ui.itemhandling.BaseRowItem
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.java.KoinJavaComponent.get
import java.util.UUID

/**
 * A screen's access to the [StageController]. The screen has the stage while it is resumed. Create it in onCreate:
 * coming back to the screen restores what it showed last, without starting that trailer again.
 */
class StageBinding private constructor(
	private val fragment: Fragment,
	val layout: StageLayout,
	private val expected: UUID?,
) : DefaultLifecycleObserver {
	private val controller = get<StageController>(StageController::class.java)
	private val context: Context get() = fragment.requireContext()
	private var subject: StageSubject? = null
	private var obscured = false
	private var resumedBefore = false

	override fun onResume(owner: LifecycleOwner) {
		controller.enter(this, subject?.item?.id ?: expected)
		subject?.let { controller.show(this, it, allowPreview = !resumedBefore) }
		controller.setObscured(this, obscured)
		resumedBefore = true
	}

	override fun onPause(owner: LifecycleOwner) = controller.leave(this)

	fun show(subject: StageSubject?) {
		this.subject = subject
		controller.show(this, subject, allowPreview = true)
	}

	fun show(item: BaseRowItem) = show(StageSubject.of(context, item))

	fun show(item: BaseItemDto) = show(StageSubject.of(context, item))

	/** Show a title without a library item. */
	fun showText(title: String?) = show(StageSubject(title))

	/** Tell whether the screen scrolled over the stage. */
	fun setObscured(obscured: Boolean) {
		this.obscured = obscured
		controller.setObscured(this, obscured)
	}

	fun playFullScreen(item: BaseItemDto, onUnavailable: Runnable) =
		controller.playFullScreen(this, item.id, onUnavailable::run)

	companion object {
		/** [expected] is the item the screen will show once it's loaded, so that its trailer isn't interrupted. */
		@JvmStatic
		@JvmOverloads
		fun create(fragment: Fragment, layout: StageLayout, expected: UUID? = null) =
			StageBinding(fragment, layout, expected).also { fragment.lifecycle.addObserver(it) }
	}
}
