package org.jellyfin.androidtv.fork.home

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.util.UUID

private fun ud(playbackPositionTicks: Long): UserItemDataDto = mockk {
	every { itemId } returns UUID.randomUUID()
	every { this@mockk.playbackPositionTicks } returns playbackPositionTicks
}

class ResumeRowUpdatesTests : FunSpec({
	test("items with cleared position are removed, others refreshed") {
		val cleared = ud(0L)
		val active = ud(50_000_000L)
		val result = resumeRowUpdate(listOf(cleared, active))
		result.removeIds shouldBe setOf(cleared.itemId!!)
		result.refreshIds shouldBe setOf(active.itemId!!)
	}

	test("removeIds win over refreshIds if same item appears twice") {
		val id = UUID.randomUUID()
		val a = mockk<UserItemDataDto> { every { itemId } returns id; every { playbackPositionTicks } returns 10L }
		val b = mockk<UserItemDataDto> { every { itemId } returns id; every { playbackPositionTicks } returns 0L }
		val result = resumeRowUpdate(listOf(a, b))
		result.removeIds shouldBe setOf(id)
		result.refreshIds shouldBe emptySet()
	}
})
