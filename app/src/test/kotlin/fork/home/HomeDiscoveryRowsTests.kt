package org.jellyfin.androidtv.fork.home

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserItemDataDto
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

	test("unwatchedSimilarItems() drops watched movies and fully watched series and caps the count") {
		fun item(played: Boolean, unplayedCount: Int? = null) = BaseItemDto(
			id = UUID.randomUUID(),
			type = if (unplayedCount != null) BaseItemKind.SERIES else BaseItemKind.MOVIE,
			userData = userData(UUID.randomUUID(), played = played, unplayedCount = unplayedCount),
		)
		val watchedMovie = item(played = true)
		val watchedSeries = item(played = false, unplayedCount = 0)
		val keptMovie = item(played = false)
		val keptSeries = item(played = false, unplayedCount = 3)
		val extra = item(played = false)

		listOf(watchedMovie, keptMovie, watchedSeries, keptSeries, extra).unwatchedSimilarItems(2) shouldBe listOf(keptMovie, keptSeries)
	}

	test("rowUserDataUpdates() removes watched items only when asked and refreshes the rest in place") {
		val watchedId = UUID.randomUUID()
		val progressId = UUID.randomUUID()
		val absentId = UUID.randomUUID()
		val changes = listOf(
			userData(watchedId, played = true),
			userData(progressId, played = false),
			userData(absentId, played = true),
		)

		rowUserDataUpdates(listOf(watchedId, progressId), changes, removeWatched = true) shouldBe RowUserDataUpdates(
			refreshIds = setOf(progressId),
			removeIds = setOf(watchedId),
		)
		rowUserDataUpdates(listOf(watchedId, progressId), changes, removeWatched = false) shouldBe RowUserDataUpdates(
			refreshIds = setOf(watchedId, progressId),
			removeIds = emptySet(),
		)
	}

	test("favoritesRowUpdate() requeries on first favorite when nothing is shown and on removals") {
		val newFav = UUID.randomUUID()
		val existingFav = UUID.randomUUID()

		// First favorite added while Favorites is not shown
		favoritesRowUpdate(emptyList(), listOf(userData(newFav, isFavorite = true)), favoritesEnabled = true) shouldBe
			FavoritesRowUpdate(requery = true, refreshIds = emptySet())

		// Existing favorite updated without membership change
		favoritesRowUpdate(listOf(existingFav), listOf(userData(existingFav, isFavorite = true)), favoritesEnabled = true) shouldBe
			FavoritesRowUpdate(requery = false, refreshIds = setOf(existingFav))

		// Unfavorited item leaves the list
		favoritesRowUpdate(listOf(existingFav), listOf(userData(existingFav, isFavorite = false)), favoritesEnabled = true) shouldBe
			FavoritesRowUpdate(requery = true, refreshIds = emptySet())

		// Disabled row is left alone
		favoritesRowUpdate(emptyList(), listOf(userData(newFav, isFavorite = true)), favoritesEnabled = false) shouldBe null
	}
})
private fun userData(
	itemId: UUID,
	played: Boolean = false,
	unplayedCount: Int? = null,
	isFavorite: Boolean = false,
) = mockk<UserItemDataDto> {
	every { this@mockk.itemId } returns itemId
	every { this@mockk.played } returns played
	every { this@mockk.unplayedItemCount } returns unplayedCount
	every { this@mockk.isFavorite } returns isFavorite
}
