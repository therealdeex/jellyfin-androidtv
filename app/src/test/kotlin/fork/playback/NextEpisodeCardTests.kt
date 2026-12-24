package org.jellyfin.androidtv.fork.playback

import android.view.KeyEvent
import io.kotest.core.spec.style.FunSpec
import io.mockk.every
import io.mockk.mockk
import io.kotest.matchers.shouldBe
import java.util.UUID

class NextEpisodeCardTests : FunSpec({
	test("outro start shows the card and last-30s only applies without an outro") {
		// Outro at 40:00 of a 45:00 episode -> before outro, last-30s must NOT trigger
		shouldShowNextEpisodeCard(true, false, 41 * 60_000L, 45 * 60_000L, 44 * 60_000L, false, true, false, true) shouldBe false
		shouldShowNextEpisodeCard(true, false, 44 * 60_000L, 45 * 60_000L, 44 * 60_000L, false, true, false, true) shouldBe true

		// No outro -> last 30s
		shouldShowNextEpisodeCard(true, false, 45 * 60_000L - 31_000L, 45 * 60_000L, null, false, true, false, true) shouldBe false
		shouldShowNextEpisodeCard(true, false, 45 * 60_000L - 30_000L, 45 * 60_000L, null, false, true, false, true) shouldBe true

		// Auto-skipped credits leave skipping to the existing media-segment action
		shouldShowNextEpisodeCard(true, false, 44 * 60_000L, 45 * 60_000L, null, true, true, false, true) shouldBe false
	}

	test("card is suppressed for movies, Live TV, missing next item, dismissed state and controls overlay") {
		val base = 44 * 60_000L
		shouldShowNextEpisodeCard(false, false, base, 45 * 60_000L, null, false, true, false, true) shouldBe false
		shouldShowNextEpisodeCard(true, true, base, 45 * 60_000L, null, false, true, false, true) shouldBe false
		shouldShowNextEpisodeCard(true, false, base, 45 * 60_000L, null, false, false, false, true) shouldBe false
		shouldShowNextEpisodeCard(true, false, base, 45 * 60_000L, null, false, true, true, true) shouldBe false
		shouldShowNextEpisodeCard(true, false, base, 45 * 60_000L, null, false, true, false, false) shouldBe false
	}

	test("dismissal hides for the current item only and item change resets it") {
		val controller = NextEpisodeCardController()
		val ep1 = UUID.randomUUID()
		val ep2 = UUID.randomUUID()

		controller.startItem(ep1, episode = true, liveTv = false)
		controller.setCredits(outroStartMs = 10_000L, autoSkipOutro = false)
		controller.setNextAvailable(true)
		controller.onPosition(12_000L, 60_000L, uiEnabled = true)
		controller.visible shouldBe true

		controller.dismissForCurrentItem()
		controller.visible shouldBe false
		// Seeking around later must not bring a dismissed card back for the same episode
		controller.onPosition(30_000L, 60_000L, uiEnabled = true)
		controller.visible shouldBe false

		// Starting the next episode resets dismissal
		controller.startItem(ep2, episode = true, liveTv = false)
		controller.setCredits(outroStartMs = 10_000L, autoSkipOutro = false)
		controller.setNextAvailable(true)
		controller.onPosition(11_000L, 60_000L, uiEnabled = true)
		controller.visible shouldBe true
	}

	test("remote keys focus buttons without stealing OK until focused, Back dismisses") {
		val controller = NextEpisodeCardController()
		controller.startItem(UUID.randomUUID(), episode = true, liveTv = false)
		controller.setCredits(outroStartMs = 10_000L, autoSkipOutro = false)
		controller.setNextAvailable(true)
		controller.onPosition(12_000L, 60_000L, uiEnabled = true)

		// OK before focusing card falls through to normal player play/pause
		controller.onKey(KeyEvent.KEYCODE_DPAD_CENTER) shouldBe NextEpisodeKeyResult.Ignored

		// First direction press highlights Play next, right moves to Dismiss
		controller.onKey(KeyEvent.KEYCODE_DPAD_RIGHT) shouldBe NextEpisodeKeyResult.Consumed
		controller.focusedButton shouldBe NEXT_EPISODE_PLAY_BUTTON
		controller.onKey(KeyEvent.KEYCODE_DPAD_RIGHT) shouldBe NextEpisodeKeyResult.Consumed
		controller.focusedButton shouldBe NEXT_EPISODE_DISMISS_BUTTON
		controller.onKey(KeyEvent.KEYCODE_DPAD_LEFT) shouldBe NextEpisodeKeyResult.Consumed
		controller.focusedButton shouldBe NEXT_EPISODE_PLAY_BUTTON

		// OK on Play next triggers playback action
		controller.onKey(KeyEvent.KEYCODE_DPAD_CENTER) shouldBe NextEpisodeKeyResult.PlayNext

		// Back dismisses card instead of leaving player
		controller.onKey(KeyEvent.KEYCODE_BACK) shouldBe NextEpisodeKeyResult.Consumed
		controller.visible shouldBe false
	}
	test("rankSimilarForMovieEnd puts movies and unplayed first and caps list") {
		val playedMovie = mockk<org.jellyfin.sdk.model.api.BaseItemDto> {
			every { type } returns org.jellyfin.sdk.model.api.BaseItemKind.MOVIE
			every { userData } returns mockk { every { played } returns true }
		}
		val unplayedMovie = mockk<org.jellyfin.sdk.model.api.BaseItemDto> {
			every { type } returns org.jellyfin.sdk.model.api.BaseItemKind.MOVIE
			every { userData } returns mockk { every { played } returns false }
		}
		val show = mockk<org.jellyfin.sdk.model.api.BaseItemDto> {
			every { type } returns org.jellyfin.sdk.model.api.BaseItemKind.SERIES
			every { userData } returns null
		}
		rankSimilarForMovieEnd(listOf(playedMovie, show, unplayedMovie)) shouldBe listOf(unplayedMovie, playedMovie)
	}
})
