package org.jellyfin.androidtv.fork.library

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.jellyfin.sdk.model.api.BaseItemDto

private fun dto(name: String): BaseItemDto = mockk {
	every { this@mockk.name } returns name
}

class LibraryPagingTests : FunSpec({
	test("pagesToLoadForVisibleRange aligns to page size and prefetches ahead") {
		pagesToLoadForVisibleRange(0, 23, 500, pageSize = 48, prefetchPages = 1) shouldBe listOf(0, 48)
		pagesToLoadForVisibleRange(46, 95, 500, pageSize = 48, prefetchPages = 1) shouldBe listOf(0, 48, 96)
		pagesToLoadForVisibleRange(470, 495, 500, pageSize = 48, prefetchPages = 1) shouldBe listOf(432, 480)
		pagesToLoadForVisibleRange(0, 20, 0) shouldBe emptyList()
		pageStartForIndex(95, 48) shouldBe 48
	}

	test("letter index maps first occurrence and targetIndexForLetter handles gaps and bounds") {
		val idx = buildLetterIndex(listOf("2001", "Alpha", "Apple", "Bravo", "The Matrix", "Zebra"))
		idx['#'] shouldBe 0
		idx['A'] shouldBe 1
		idx['B'] shouldBe 3
		idx['M'] shouldBe 4
		idx['Z'] shouldBe 5

		targetIndexForLetter(idx, 'A', 6) shouldBe 1
		targetIndexForLetter(idx, 'C', 6) shouldBe 4 // C missing -> next present letter M at index 4
		targetIndexForLetter(idx, 'N', 6) shouldBe 5 // N missing -> next present letter Z at index 5
		targetIndexForLetter(idx, 'Z', 6) shouldBe 5
		targetIndexForLetter(emptyMap(), 'A', 0) shouldBe -1
	}

	test("pager reload loads only page 0 immediately, then loads more pages on demand") {
		val calls = mutableListOf<Pair<Int, Int>>()
		val fetch: suspend (Int, Int) -> Pair<List<BaseItemDto>, Int> = { start, limit ->
			calls.add(start to limit)
			(start until (start + limit).coerceAtMost(200)).map { dto("Item $it") } to 200
		}
		val scope = CoroutineScope(Dispatchers.Default)
		try {
			val pager = LibraryGridPager(scope, mainDispatcher = Dispatchers.Default, pageSize = 48, fetch = fetch)
			pager.reload()

			pager.total shouldBe 200
			pager.slots.size shouldBe 200
			calls shouldBe listOf(0 to 48)
			pager.slots[0]?.name shouldBe "Item 0"
			pager.slots[47]?.name shouldBe "Item 47"
			pager.slots[48] shouldBe null

			pager.ensurePagesForRange(firstVisible = 100, lastVisible = 110)
			withTimeout(4000) { while (pager.slots[110] == null) delay(20) }
			pager.slots[110]?.name shouldBe "Item 110"
		} finally {
			scope.cancel()
		}
	}

	test("stale filter generation response never overwrites newer reload results") {
		var call = 0
		val fetch: suspend (Int, Int) -> Pair<List<BaseItemDto>, Int> = { _, limit ->
			val c = ++call
			if (c == 1) delay(600) // slow first generation
			List(limit) { dto("gen$c item $it") } to 1000
		}
		val scope = CoroutineScope(Dispatchers.Default)
		try {
			val pager = LibraryGridPager(scope, mainDispatcher = Dispatchers.Default, pageSize = 48, fetch = fetch)
			scope.launch { pager.reload() }
			delay(80)
			pager.reload() // fast second generation
			delay(800) // let slow first response land late

			pager.slots[0]?.name shouldBe "gen2 item 0"
		} finally {
			scope.cancel()
		}
	}
})
