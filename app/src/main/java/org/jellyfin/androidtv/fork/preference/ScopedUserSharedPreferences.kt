package org.jellyfin.androidtv.fork.preference

import android.content.SharedPreferences
import org.jellyfin.androidtv.preference.UserPreferences

/** Playback and subtitle settings that belong to the active profile on this device. */
val PER_USER_PLAYBACK_KEYS: Set<String> = setOf(
	UserPreferences.maxBitrate.key,
	UserPreferences.audioBehaviour.key,
	UserPreferences.audioNightMode.key,
	UserPreferences.playerZoomMode.key,
	UserPreferences.nextUpBehavior.key,
	UserPreferences.nextUpTimeout.key,
	UserPreferences.mediaQueuingEnabled.key,
	UserPreferences.stillWatchingBehavior.key,
	UserPreferences.resumeSubtractDuration.key,
	UserPreferences.subtitlesTextSize.key,
	UserPreferences.subtitlesTextColor.key,
	UserPreferences.subtitlesBackgroundColor.key,
	UserPreferences.subtitleTextStrokeColor.key,
	UserPreferences.subtitlesTextWeight.key,
	UserPreferences.subtitlesOffsetPosition.key,
	UserPreferences.mediaSegmentActions.key,
	UserPreferences.subtitlesBurnDuringTranscode.key,
	UserPreferences.assDirectPlay.key,
	UserPreferences.bufferLength.key,
)

/**
 * Stores keys in [scopedKeys] per user (seeded from [fallback] until set), and passes every other key
 * straight through to [fallback] so app-wide settings and migration state stay device-wide.
 */
@Suppress("TooManyFunctions")
class ScopedUserSharedPreferences(
	private val prefsForUser: (String) -> SharedPreferences,
	private val userId: () -> String,
	private val fallback: SharedPreferences,
	private val scopedKeys: Set<String>,
) : SharedPreferences {
	private fun active(): SharedPreferences = prefsForUser(userId())

	private fun isScoped(key: String): Boolean = key in scopedKeys

	private fun sourceForRead(key: String): SharedPreferences = when {
		!isScoped(key) -> fallback
		active().contains(key) -> active()
		else -> fallback
	}

	override fun getAll(): MutableMap<String, *> = HashMap<String, Any?>().apply {
		putAll(fallback.all)
		putAll(active().all.filterKeys(::isScoped))
	}

	override fun getString(key: String, defValue: String?): String? = sourceForRead(key).getString(key, defValue)

	override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
		sourceForRead(key).getStringSet(key, defValues)

	override fun getInt(key: String, defValue: Int): Int = sourceForRead(key).getInt(key, defValue)

	override fun getLong(key: String, defValue: Long): Long = sourceForRead(key).getLong(key, defValue)

	override fun getFloat(key: String, defValue: Float): Float = sourceForRead(key).getFloat(key, defValue)

	override fun getBoolean(key: String, defValue: Boolean): Boolean = sourceForRead(key).getBoolean(key, defValue)

	override fun contains(key: String): Boolean = sourceForRead(key).contains(key)

	override fun edit(): SharedPreferences.Editor {
		val target = active()
		val activeEditor = target.edit()
		val fallbackEditor = fallback.edit()
		var activeChanged = false
		var fallbackChanged = false

		return object : SharedPreferences.Editor {
			private fun editorFor(key: String): SharedPreferences.Editor =
				if (isScoped(key)) activeEditor.also { activeChanged = true }
				else fallbackEditor.also { fallbackChanged = true }

			override fun putString(key: String, value: String?): SharedPreferences.Editor =
				apply { editorFor(key).putString(key, value) }

			override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
				apply { editorFor(key).putStringSet(key, values) }

			override fun putInt(key: String, value: Int): SharedPreferences.Editor =
				apply { editorFor(key).putInt(key, value) }

			override fun putLong(key: String, value: Long): SharedPreferences.Editor =
				apply { editorFor(key).putLong(key, value) }

			override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
				apply { editorFor(key).putFloat(key, value) }

			override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
				apply { editorFor(key).putBoolean(key, value) }

			override fun remove(key: String): SharedPreferences.Editor =
				apply { editorFor(key).remove(key) }

			override fun clear(): SharedPreferences.Editor =
				apply { activeEditor.clear(); fallbackEditor.clear(); activeChanged = true; fallbackChanged = true }

			override fun commit(): Boolean {
				val a = !activeChanged || activeEditor.commit()
				val b = !fallbackChanged || fallbackEditor.commit()
				return a && b
			}

			override fun apply() {
				if (activeChanged) activeEditor.apply()
				if (fallbackChanged) fallbackEditor.apply()
			}
		}
	}

	override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
		// rememberPreference and PlaybackController read on demand; no cross-screen listener fan-out needed
	}

	override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
}
