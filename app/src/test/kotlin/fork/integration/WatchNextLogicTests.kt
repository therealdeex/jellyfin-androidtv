package org.jellyfin.androidtv.fork.integration

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class WatchNextLogicTests : FunSpec({
	test("keeps matching rows untouched and only deletes stale or duplicate rows") {
		val existing = listOf(
			ExistingWatchNext(1L, "a", true, 10_000L, 100_000L),
			ExistingWatchNext(2L, "b", true, 20_000L, 100_000L),
			ExistingWatchNext(3L, "stale", true, 0L, 0L),
			ExistingWatchNext(4L, "a", true, 0L, 0L),
		)
		val desired = listOf(
			DesiredWatchNext("a", 10_000L, 100_000L),
			DesiredWatchNext("b", 20_000L, 100_000L),
		)
		val plan = planWatchNextUpdate(existing, desired)
		plan.deleteRowIds shouldBe listOf(3L, 4L)
		plan.toInsert shouldBe emptyList()
		plan.progressUpdates shouldBe emptyMap()
	}

	test("user-dismissed rows are deleted and never re-inserted, even across runs") {
		val existing = listOf(
			ExistingWatchNext(1L, "dismissed", false, 0L, 0L),
			ExistingWatchNext(2L, "keep", true, 0L, 0L),
		)
		val desired = listOf(
			DesiredWatchNext("dismissed", 0L, 0L),
			DesiredWatchNext("keep", 0L, 0L),
			DesiredWatchNext("new", 0L, 0L),
		)
		val plan = planWatchNextUpdate(existing, desired)
		plan.deleteRowIds shouldBe listOf(1L)
		plan.toInsert.map { it.providerId } shouldBe listOf("new")
		plan.dismissedIds shouldBe setOf("dismissed")

		// Next run: row already deleted, item still in server list, stays suppressed via persisted dismissedIds
		val nextPlan = planWatchNextUpdate(
			existing = listOf(ExistingWatchNext(2L, "keep", true, 0L, 0L)),
			desired = desired,
			dismissedIds = plan.dismissedIds,
		)
		nextPlan.toInsert.map { it.providerId } shouldBe listOf("new")
	}

	test("progress updates only emitted when position moved by threshold") {
		val existing = listOf(
			ExistingWatchNext(10L, "x", true, 30_000L, 200_000L),
			ExistingWatchNext(11L, "y", true, 30_000L, 200_000L),
		)
		val desired = listOf(
			DesiredWatchNext("x", 33_000L, 200_000L), // < 5s delta
			DesiredWatchNext("y", 52_000L, 200_000L), // >= 5s delta
		)
		val plan = planWatchNextUpdate(existing, desired)
		plan.progressUpdates shouldBe mapOf(11L to (52_000L to 200_000L))
	}

	test("dismissed ids serialization roundtrip") {
		decodeDismissedIds(encodeDismissedIds(setOf("a", "b"))) shouldBe setOf("a", "b")
		decodeDismissedIds(null) shouldBe emptySet()
	}
})
