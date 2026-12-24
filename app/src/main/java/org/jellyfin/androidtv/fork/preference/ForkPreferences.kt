package org.jellyfin.androidtv.fork.preference

import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.store.DisplayPreferencesStore
import org.jellyfin.preference.PreferenceEnum
import org.jellyfin.preference.booleanPreference
import org.jellyfin.preference.enumPreference
import org.jellyfin.sdk.api.client.ApiClient

/**
 * Settings that only exist in this fork. Stored on the server per user, under their own id so the official
 * clients never see them.
 */
class ForkPreferences(
	api: ApiClient,
) : DisplayPreferencesStore(
	displayPreferencesId = "deexfin",
	api = api,
) {
	companion object {
		val trailerPreview = enumPreference("trailerPreview", TrailerPreviewMode.SOUND)

		/** Show the details and trailer of the focused title next to the posters of a library. */
		val libraryPreviewPane = booleanPreference("libraryPreviewPane", true)

		val becauseYouWatchedRow = booleanPreference("becauseYouWatchedRow", true)

		val favoritesRow = booleanPreference("favoritesRow", true)

		val libraryFilterGrid = booleanPreference("libraryFilterGrid", true)

		val pauseOverlayEnabled = booleanPreference("pauseOverlayEnabled", true)

		val movieEndSimilar = booleanPreference("movieEndSimilar", true)

		val movieEndCountdown = booleanPreference("movieEndCountdown", false)

		val watchNextKids = booleanPreference("watchNextKids", false)
	}
}

enum class TrailerPreviewMode(
	override val nameRes: Int,
) : PreferenceEnum {
	OFF(R.string.fork_trailer_preview_off),
	MUTED(R.string.fork_trailer_preview_muted),
	SOUND(R.string.fork_trailer_preview_sound),
}
