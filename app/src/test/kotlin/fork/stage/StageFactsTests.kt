package org.jellyfin.androidtv.fork.stage

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.time.LocalDateTime
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

class StageFactsTests : FunSpec({
	fun ticks(minutes: Int) = minutes.minutes.inWholeMicroseconds * 10

	fun series(status: String?, end: Int?) = BaseItemDto(
		id = UUID.randomUUID(),
		type = BaseItemKind.SERIES,
		productionYear = 2016,
		status = status,
		endDate = end?.let { LocalDateTime.of(it, 1, 1, 0, 0) },
	)

	fun movie(position: Int, runtime: Int?) = BaseItemDto(
		id = UUID.randomUUID(),
		type = BaseItemKind.MOVIE,
		productionYear = 2010,
		runTimeTicks = runtime?.let(::ticks),
		userData = UserItemDataDto(
			playbackPositionTicks = ticks(position),
			playCount = 0,
			isFavorite = false,
			played = false,
			key = "",
			itemId = UUID.randomUUID(),
		),
	)

	test("yearText() shows how long a series ran") {
		yearText(series("Ended", 2025)) shouldBe "2016 – 2025"
		yearText(series("Ended", 2016)) shouldBe "2016"
		yearText(series("Continuing", 2024)) shouldBe "2016 –"
		yearText(series(null, null)) shouldBe "2016"
		yearText(movie(0, null)) shouldBe "2010"
		yearText(BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.MOVIE)) shouldBe null
	}

	test("watchProgress() only exists for titles that were started") {
		watchProgress(movie(30, 120)) shouldBe WatchProgress(0.25f, 90.minutes)
		watchProgress(movie(0, 120)) shouldBe null
		watchProgress(movie(120, 120)) shouldBe null
		watchProgress(movie(30, null)) shouldBe null
	}
})
