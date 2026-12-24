package org.jellyfin.androidtv.fork.preference

import android.content.Context
import androidx.preference.PreferenceManager
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.preference.store.SharedPreferenceStore

/**
 * Local preferences stored per Jellyfin user on this device, instead of the device-wide
 * [org.jellyfin.androidtv.preference.UserPreferences]. Uses the same [org.jellyfin.preference.Preference]
 * keys (so `store[UserPreferences.screensaverAgeRatingMax]` works), with device-wide values as initial
 * defaults until a user changes them. Files are local only (not in the backup allowlist).
 */
class PerUserPreferences(
	context: Context,
	userRepository: UserRepository,
) : SharedPreferenceStore(
	sharedPreferences = UserScopedSharedPreferences(
		prefsForUser = { uid -> context.getSharedPreferences("fork_user_prefs_$uid", Context.MODE_PRIVATE) },
		userId = { userRepository.currentUser.value?.id?.toString() ?: "none" },
		fallback = PreferenceManager.getDefaultSharedPreferences(context),
	)
)
