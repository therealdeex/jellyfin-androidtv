package org.jellyfin.androidtv.preference

import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.sdk.api.client.ApiClient

/**
 * Repository to access special preference stores.
 */
class PreferencesRepository(
	private val api: ApiClient,
	private val liveTvPreferences: LiveTvPreferences,
	private val userSettingPreferences: UserSettingPreferences,
	private val forkPreferences: ForkPreferences, // Fork
) {
	private val libraryPreferences = mutableMapOf<String, LibraryPreferences>()

	suspend fun loadLibraryPreferences(preferencesId: String): LibraryPreferences {
		val store = libraryPreferences[preferencesId] ?: LibraryPreferences(preferencesId, api)

		libraryPreferences[preferencesId] = store

		if (store.shouldUpdate) store.update()

		return store
	}

	suspend fun onSessionChanged() {
		// Note: Do not run parallel as the server can't deal with that
		// Relevant server issue: https://github.com/jellyfin/jellyfin/issues/5261
		liveTvPreferences.update()
		userSettingPreferences.update()
		forkPreferences.update() // Fork

		libraryPreferences.clear()
	}
}
