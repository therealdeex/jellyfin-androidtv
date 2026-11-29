package org.jellyfin.androidtv.fork.home

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

class SpotlightTests : FunSpec({
	val runtime = 112.minutes.inWholeMicroseconds * 10

	test("spotlightDetails() lists year, rating, movie runtime and up to three genres") {
		val movie = BaseItemDto(
			id = UUID.randomUUID(),
			type = BaseItemKind.MOVIE,
			productionYear = 2010,
			officialRating = "PG",
			runTimeTicks = runtime,
			genres = listOf("Science Fiction", "Adventure", "Comedy", "Drama"),
		)

		movie.spotlightDetails { "${it.inWholeMinutes}m" } shouldBe "2010 · PG · 112m · Science Fiction · Adventure · Comedy"
	}

	test("spotlightDetails() leaves out the runtime of series and missing values") {
		val series = BaseItemDto(
			id = UUID.randomUUID(),
			type = BaseItemKind.SERIES,
			officialRating = " ",
			runTimeTicks = runtime,
			genres = listOf("Comedy"),
		)

		series.spotlightDetails { "${it.inWholeMinutes}m" } shouldBe "Comedy"
	}

	test("spotlightItems() drops watched titles, as the server does not filter watched series") {
		fun item(name: String, played: Boolean) = BaseItemDto(
			id = UUID.randomUUID(),
			type = BaseItemKind.SERIES,
			name = name,
			userData = UserItemDataDto(
				playbackPositionTicks = 0,
				playCount = 0,
				isFavorite = false,
				played = played,
				key = name,
				itemId = UUID.randomUUID(),
			),
		)

		val items = listOf(item("Watched", true)) + (1..8).map { item("New $it", false) }

		items.spotlightItems().map { it.name } shouldBe (1..HomeFragmentSpotlightRow.SPOTLIGHT_LIMIT).map { "New $it" }
	}
})
