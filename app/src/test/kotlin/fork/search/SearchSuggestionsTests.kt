package org.jellyfin.androidtv.fork.search

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SearchSuggestionsTests : FunSpec({
	test("addRecentSearch trims, ignores blank, dedupes case-insensitively, caps length") {
		addRecentSearch(listOf("matrix", "dune", "alien"), "  MATRIX ", max = 3) shouldBe listOf("MATRIX", "dune", "alien")
		addRecentSearch(listOf("a"), "   ") shouldBe listOf("a")
		addRecentSearch((1..12).map { "q$it" }, "new", max = 10).size shouldBe 10
	}

	test("matchingSearchHints shows recents+suggestions when blank and filters substring otherwise") {
		matchingSearchHints("", listOf("Batman"), listOf("Action", "Batman Begins"), max = 4) shouldBe listOf("Batman", "Action", "Batman Begins")
		matchingSearchHints("bat", listOf("Batman Returns"), listOf("Action", "Batman"), max = 5) shouldBe listOf("Batman Returns", "Batman")
		matchingSearchHints("dune", listOf("Dune"), listOf("Dune: Part Two"), max = 5) shouldBe listOf("Dune: Part Two")
	}

	test("recent searches serialization roundtrip is safe") {
		val list = listOf("Star Wars", "Indiana Jones")
		parseRecentSearches(encodeRecentSearches(list)) shouldBe list
		parseRecentSearches("  Star Wars \n\nstar wars\nDune\n") shouldBe listOf("Star Wars", "Dune")
		parseRecentSearches(null) shouldBe emptyList()
	}
})
