package org.jellyfin.androidtv.fork.home

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.util.UUID

class HomeDiscoveryRowsTests : FunSpec({
	test("becauseYouWatchedSeeds() uses the series of episodes, skips repeats and keeps the most recent first") {
		val seriesId = UUID.randomUUID()
		val movieId = UUID.randomUUID()
		fun episode() = BaseItemDto(
			id = UUID.randomUUID(),
			type = BaseItemKind.EPISODE,
			seriesId = seriesId,
			seriesName = "Show",
		)
		val movie = BaseItemDto(id = movieId, type = BaseItemKind.MOVIE, name = "Movie")
		val otherMovie = BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.MOVIE, name = "Other")

		listOf(episode(), episode(), movie, otherMovie).becauseYouWatchedSeeds(max = 2) shouldBe listOf(
			BecauseYouWatchedSeed(seriesId, "Show", QueryType.SimilarSeries),
			BecauseYouWatchedSeed(movieId, "Movie", QueryType.SimilarMovies),
		)
	}
})
