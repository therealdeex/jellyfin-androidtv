package org.jellyfin.androidtv.fork.stage

import androidx.leanback.widget.OnItemViewSelectedListener
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class RowSelectionListenerTests : FunSpec({
	test("empty rows don't replace the selected item") {
		val received = mutableListOf<Any?>()
		val listener = RowSelectionListener(OnItemViewSelectedListener { _, item, _, _ -> received += item })

		for (item in listOf(null, "first", null, null, "second")) listener.onItemSelected(null, item, null, null)

		received shouldBe listOf(null, "first", "second")
	}
})
