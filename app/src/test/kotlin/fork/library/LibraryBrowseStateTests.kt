package org.jellyfin.androidtv.fork.library

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import java.util.UUID

private fun item(name: String, sortName: String? = null): BaseItemDto = mockk<BaseItemDto> {
	every { this@mockk.name } returns name
	every { this@mockk.sortName } returns sortName
}

class LibraryBrowseStateTests : FunSpec({
	test("default filter only requests sort and paging") {
		val parentId = UUID.randomUUID()
		val req = LibraryBrowseFilter().toGetItemsRequest(parentId, null, null, 0, 200)
		req.parentId shouldBe parentId
		req.sortBy shouldBe listOf(ItemSortBy.SORT_NAME)
		req.sortOrder shouldBe listOf(SortOrder.ASCENDING)
		req.isPlayed shouldBe null
		req.isHd shouldBe null
		req.is4k shouldBe null
		req.hasSubtitles shouldBe null
		req.genres shouldBe null
	}

	test("filters and sort direction map to server query parameters") {
		val filter = LibraryBrowseFilter(
			sortBy = "DATE_CREATED",
			sortDescending = true,
			genres = listOf("Comedy", "Sci-Fi"),
			officialRatings = listOf("PG-13"),
			years = listOf(2020, 2024),
			unwatchedOnly = true,
			favoritesOnly = true,
			resolution = LibraryResolutionFilter.UHD4K,
			hasSubtitlesOnly = true,
		)
		filter.activeFilterCount shouldBe 9

		val req = filter.toGetItemsRequest(UUID.randomUUID(), null, null, 200, 200)
		req.sortBy shouldBe listOf(ItemSortBy.DATE_CREATED)
		req.sortOrder shouldBe listOf(SortOrder.DESCENDING)
		req.genres shouldBe listOf("Comedy", "Sci-Fi")
		req.officialRatings shouldBe listOf("PG-13")
		req.years shouldBe listOf(2020, 2024)
		req.isPlayed shouldBe false
		req.isFavorite shouldBe true
		req.is4k shouldBe true
		req.isHd shouldBe null
		req.hasSubtitles shouldBe true
	}

	test("HD resolution sets isHd only and unknown sort falls back to SORT_NAME") {
		val filter = LibraryBrowseFilter(sortBy = "NOPE", resolution = LibraryResolutionFilter.HD)
		val req = filter.toGetItemsRequest(UUID.randomUUID(), null, null, 0, 10)
		req.isHd shouldBe true
		req.is4k shouldBe null
		req.sortBy shouldBe listOf(ItemSortBy.SORT_NAME)
	}

	test("letter matching uses sortName or strips leading articles and maps non-letters to #") {
		sortLabelFor(item("The Matrix", sortName = "Matrix")) shouldBe "Matrix"
		sortLabelFor(item("The Matrix")) shouldBe "Matrix"
		sortLabelFor(item("A Bug's Life")) shouldBe "Bug's Life"
		letterForItem(item("The Matrix")) shouldBe 'M'
		letterForItem(item("2001: A Space Odyssey")) shouldBe '#'
		letterForItem(item("")) shouldBe '#'
	}

	test("firstIndexForLetter finds exact letter, then nearest later letter, then last item") {
		val items = listOf("Alpha", "Bravo", "Charlie", "Echo").map { item(it) }
		firstIndexForLetter(items, 'C') shouldBe 2
		firstIndexForLetter(items, 'D') shouldBe 3
		firstIndexForLetter(items, 'Z') shouldBe 3
		firstIndexForLetter(emptyList(), 'A') shouldBe -1
		lettersPresent(items) shouldBe setOf('A', 'B', 'C', 'E')
	}

	test("defaultSortDescending and JSON roundtrip/fallback") {
		defaultSortDescending("DATE_CREATED") shouldBe true
		defaultSortDescending("SORT_NAME") shouldBe false

		val filter = LibraryBrowseFilter(sortBy = "PREMIERE_DATE", sortDescending = true, genres = listOf("Drama"), years = listOf(1999))
		decodeLibraryFilter(encodeLibraryFilter(filter)) shouldBe filter
		decodeLibraryFilter("not json") shouldBe LibraryBrowseFilter()
		decodeLibraryFilter(null) shouldBe LibraryBrowseFilter()
	}
})
