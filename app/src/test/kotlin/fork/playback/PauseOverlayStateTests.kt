package org.jellyfin.androidtv.fork.playback

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PauseOverlayStateTests : FunSpec({
	test("pause overlay visibility rules") {
		shouldShowPauseOverlay(true, true, false, 60_000L, 30_000L, false, false, false) shouldBe true
		shouldShowPauseOverlay(false, true, false, 60_000L, 30_000L, false, false, false) shouldBe false
		shouldShowPauseOverlay(true, false, false, 60_000L, 30_000L, false, false, false) shouldBe false
		shouldShowPauseOverlay(true, true, true, 60_000L, 30_000L, false, false, false) shouldBe false
		shouldShowPauseOverlay(true, true, false, 60_000L, 2_000L, false, false, false) shouldBe false
		shouldShowPauseOverlay(true, true, false, 60_000L, 60_000L, false, false, false) shouldBe false
		shouldShowPauseOverlay(true, true, false, 60_000L, 30_000L, true, false, false) shouldBe false
		shouldShowPauseOverlay(true, true, false, 60_000L, 30_000L, false, true, false) shouldBe false
		shouldShowPauseOverlay(true, true, false, 60_000L, 30_000L, false, false, true) shouldBe false
	}

	test("focus index clamps across Resume and chapters") {
		nextPauseFocus(0, 3, -1) shouldBe 0
		nextPauseFocus(0, 3, 1) shouldBe 1
		nextPauseFocus(3, 3, 1) shouldBe 3
		nextPauseFocus(2, 0, 1) shouldBe 0
	}

	test("chapter time formatting") {
		formatChapterTime(0L) shouldBe "0:00"
		formatChapterTime(65_000L) shouldBe "1:05"
		formatChapterTime(3_661_000L) shouldBe "1:01:01"
	}
})
