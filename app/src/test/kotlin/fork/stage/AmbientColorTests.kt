package org.jellyfin.androidtv.fork.stage

import androidx.compose.ui.graphics.Color
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class AmbientColorTests : FunSpec({
	// The characters after "LE" are the average color in base 83
	val blurHash = "LEHV6nWB2yk8pyo0adR*.7kCMdnj"

	test("blurHashAverage() reads the average color") {
		blurHashAverage(blurHash) shouldBe Color(0xFF979695)
	}

	test("a missing or malformed blurhash gives the base color") {
		listOf(null, "", "LEHV", "LE\"\"\"\"WB2yk8", "LE~~~~WB2yk8").forEach {
			blurHashAverage(it) shouldBe null
			ambientColor(it) shouldBe StageBaseColor
		}
		ambientColor(blurHash) shouldNotBe StageBaseColor
	}
})
