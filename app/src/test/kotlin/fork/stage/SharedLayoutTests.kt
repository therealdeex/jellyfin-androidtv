package org.jellyfin.androidtv.fork.stage

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The fork's layouts are bound with the view binding of an upstream layout. That fails when the screen opens if a view
 * is missing, so catch views added upstream here.
 */
class SharedLayoutTests : FunSpec({
	fun views(layout: String): Map<String, String> {
		val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/layout/$layout.xml"))
		val elements = document.getElementsByTagName("*")
		return (0 until elements.length)
			.map { elements.item(it) as Element }
			.filter { it.hasAttribute("android:id") }
			.associate { it.getAttribute("android:id").substringAfter('/') to it.tagName }
	}

	for ((fork, upstream) in listOf("fork_row_details" to "view_row_details", "fork_grid_browse" to "horizontal_grid_browse")) {
		test("$fork has all views of $upstream") {
			val views = views(fork)
			views(upstream).filterNot { (id, type) -> views[id] == type }.keys.shouldBeEmpty()
		}
	}
})
