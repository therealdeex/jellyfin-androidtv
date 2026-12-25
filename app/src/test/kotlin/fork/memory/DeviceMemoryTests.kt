package org.jellyfin.androidtv.fork.memory

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

private fun memInfo(total: Long, free: Long) = sequenceOf(
	"MemTotal:        1710032 kB",
	"SwapCached:            0 kB",
	"SwapTotal:       $total kB",
	"SwapFree:        $free kB",
)

class DeviceMemoryTests : FunSpec({
	test("small devices get a smaller video buffer") {
		DeviceMemory.videoBufferLimit(1_710_032L * 1024) shouldBe 64 * 1024 * 1024
		DeviceMemory.videoBufferLimit(2_018_820L * 1024) shouldBe 64 * 1024 * 1024
	}

	test("larger and unknown devices keep the default video buffer") {
		DeviceMemory.videoBufferLimit(3L * 1024 * 1024 * 1024).shouldBeNull()
		DeviceMemory.videoBufferLimit(0).shouldBeNull()
	}

	test("swap is low before Fire TV closes apps at 5%") {
		DeviceMemory.isSwapLow(memInfo(819_196, 26_324)) shouldBe true
		DeviceMemory.isSwapLow(memInfo(819_196, 60_000)) shouldBe true
		DeviceMemory.isSwapLow(memInfo(819_196, 119_392)) shouldBe false
	}

	test("devices without swap or with unreadable values are not low") {
		DeviceMemory.isSwapLow(memInfo(0, 0)) shouldBe false
		DeviceMemory.isSwapLow(sequenceOf("SwapTotal: 819196 kB")) shouldBe false
		DeviceMemory.isSwapLow(emptySequence()) shouldBe false
	}
})
