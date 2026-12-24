package org.jellyfin.androidtv.fork.home

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.util.UUID

class SpotlightTests : FunSpec({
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
