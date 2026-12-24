package org.jellyfin.androidtv.di

import androidx.preference.PreferenceManager // Fork
import org.jellyfin.androidtv.auth.repository.UserRepository // Fork
import org.jellyfin.androidtv.fork.preference.PER_USER_PLAYBACK_KEYS // Fork
import org.jellyfin.androidtv.fork.preference.ScopedUserSharedPreferences // Fork
import org.jellyfin.androidtv.preference.LiveTvPreferences
import org.jellyfin.androidtv.preference.PreferencesRepository
import org.jellyfin.androidtv.preference.SystemPreferences
import org.jellyfin.androidtv.preference.TelemetryPreferences
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.koin.android.ext.koin.androidContext // Fork
import org.koin.dsl.module

val preferenceModule = module {
	single { PreferencesRepository(get(), get(), get(), get()) } // Fork: one more store

	single { LiveTvPreferences(get()) }
	single { UserSettingPreferences(get()) }
	// Fork: playback and subtitle appearance settings are stored per profile on this device
	single {
		UserPreferences(
			androidContext(),
			ScopedUserSharedPreferences(
				prefsForUser = { uid -> androidContext().getSharedPreferences("fork_user_prefs_$uid", android.content.Context.MODE_PRIVATE) },
				userId = { get<UserRepository>().currentUser.value?.id?.toString() ?: "none" },
				fallback = PreferenceManager.getDefaultSharedPreferences(androidContext()),
				scopedKeys = PER_USER_PLAYBACK_KEYS,
			)
		)
	}
	single { SystemPreferences(get()) }
	single { TelemetryPreferences(get()) }
}
