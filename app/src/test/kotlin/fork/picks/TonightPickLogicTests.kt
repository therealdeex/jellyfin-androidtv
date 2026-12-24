package org.jellyfin.androidtv.fork.picks

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.UserItemDataDto
import kotlin.random.Random
import java.util.UUID

private fun movie(name: String, minutes: Int?, played: Boolean = false, type: BaseItemKind = BaseItemKind.MOVIE): BaseItemDto = mockk {
	val id = UUID.randomUUID()
	every { this@mockk.id } returns id
	every { this@mockk.name } returns name
	every { this@mockk.type } returns type
	every { runTimeTicks } returns minutes?.let { it * 60L * 10_000_000L }
	every { userData } returns mockk<UserItemDataDto> { every { this@mockk.played } returns played }
}

class TonightPickLogicTests : FunSpec({
	test("criteria filters runtime, played state, and non-movie items") {
		val short = movie("Short", 80)
		val long = movie("Long", 140)
		val played = movie("Played", 70, played = true)
		val show = movie("Show", 45, type = BaseItemKind.SERIES)
		val noRuntime = movie("NoRuntime", null)
		val list = listOf(short, long, played, show, noRuntime)

		val strict = list.filter { matchesPickCriteria(it, PickCriteria(maxMinutes = 90, unwatchedOnly = true)) }
		strict.map { it.name } shouldBe listOf("Short")

		val anyLen = list.filter { matchesPickCriteria(it, PickCriteria(maxMinutes = null, unwatchedOnly = true)) }
		anyLen.map { it.name }.toSet() shouldBe setOf("Short", "Long", "NoRuntime")
	}

	test("chooseTonightPicks avoids recent ids when enough fresh items exist and never duplicates") {
		val candidates = (1..10).map { movie("M$it", 80) }
		val recent = candidates.take(5).map { it.id.toString() }
		val chosen = chooseTonightPicks(candidates, PickCriteria(maxMinutes = 90, unwatchedOnly = false), recent, count = 3, random = Random(42))
		chosen.size shouldBe 3
		chosen.map { it.id }.distinct().size shouldBe 3
		chosen.none { it.id.toString() in recent } shouldBe true

		// Narrow pool of only 2 matching -> still returns 2 unique items without crashing or duplicating
		val narrow = listOf(movie("OnlyA", 80), movie("OnlyB", 85), movie("TooLong", 200))
		val chosenNarrow = chooseTonightPicks(narrow, PickCriteria(maxMinutes = 90, unwatchedOnly = false), emptyList(), count = 3, random = Random(1))
		chosenNarrow.size shouldBe 2
	}

	test("pushRecentIds keeps newest first, dedupes, and caps size") {
		val updated = pushRecentIds(listOf("b", "c"), listOf("a", "b"), max = 3)
		updated shouldBe listOf("a", "b", "c")
		parseRecentIds("x\ny\nx\n") shouldBe listOf("x", "y")
	}

	test("toPickRequest maps criteria to server request fields") {
		val req = toPickRequest(PickCriteria(genre = "Comedy", maxMinutes = 120, unwatchedOnly = true), null, 80)
		req.genres shouldBe listOf("Comedy")
		req.isPlayed shouldBe false
		req.sortBy shouldBe listOf(ItemSortBy.RANDOM)
		req.limit shouldBe 80
	}
})
