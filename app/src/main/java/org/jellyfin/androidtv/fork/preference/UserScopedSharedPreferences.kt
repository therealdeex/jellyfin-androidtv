package org.jellyfin.androidtv.fork.preference

import android.content.SharedPreferences

/**
 * A [SharedPreferences] facade that reads and writes the file belonging to the current user. When a key
 * has never been set for that user it falls back to [fallback] (the device-wide preferences) so existing
 * settings seed each user's defaults without sharing later changes. Writes only touch the user's file.
 */
@Suppress("TooManyFunctions")
class UserScopedSharedPreferences(
	private val prefsForUser: (String) -> SharedPreferences,
	private val userId: () -> String,
	private val fallback: SharedPreferences? = null,
) : SharedPreferences {
	private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

	private fun active(): SharedPreferences = prefsForUser(userId())

	override fun getAll(): MutableMap<String, *> {
		val merged = HashMap<String, Any?>()
		fallback?.all?.let { merged.putAll(it) }
		merged.putAll(active().all)
		return merged
	}

	override fun getString(key: String, defValue: String?): String? = readValue(
		key, defValue,
		{ p, k, d -> p.getString(k, d) },
	)

	override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = readValue(
		key, defValues,
		{ p, k, d -> p.getStringSet(k, d) },
	)

	override fun getInt(key: String, defValue: Int): Int = readValue(key, defValue, { p, k, d -> p.getInt(k, d) })

	override fun getLong(key: String, defValue: Long): Long = readValue(key, defValue, { p, k, d -> p.getLong(k, d) })

	override fun getFloat(key: String, defValue: Float): Float = readValue(key, defValue, { p, k, d -> p.getFloat(k, d) })

	override fun getBoolean(key: String, defValue: Boolean): Boolean = readValue(key, defValue, { p, k, d -> p.getBoolean(k, d) })

	override fun contains(key: String): Boolean = active().contains(key) || fallback?.contains(key) == true

	override fun edit(): SharedPreferences.Editor {
		val target = active()
		val editor = target.edit()
		val changedKeys = mutableSetOf<String>()
		val scopedEditor = object : SharedPreferences.Editor {
			override fun putString(key: String, value: String?) = apply { editor.putString(key, value); changedKeys += key }

			override fun putStringSet(key: String, values: MutableSet<String>?) = apply { editor.putStringSet(key, values); changedKeys += key }

			override fun putInt(key: String, value: Int) = apply { editor.putInt(key, value); changedKeys += key }

			override fun putLong(key: String, value: Long) = apply { editor.putLong(key, value); changedKeys += key }

			override fun putFloat(key: String, value: Float) = apply { editor.putFloat(key, value); changedKeys += key }

			override fun putBoolean(key: String, value: Boolean) = apply { editor.putBoolean(key, value); changedKeys += key }

			override fun remove(key: String) = apply { editor.remove(key); changedKeys += key }

			override fun clear() = apply { editor.clear(); changedKeys += "*" }

			override fun commit(): Boolean = editor.commit().also { ok ->
				if (ok) changedKeys.forEach { k -> listeners.forEach { it.onSharedPreferenceChanged(target, k) } }
			}

			override fun apply() {
				editor.apply()
				changedKeys.forEach { k -> listeners.forEach { it.onSharedPreferenceChanged(target, k) } }
			}
		}
		return scopedEditor
	}

	override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
		listeners += listener
	}

	override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
		listeners -= listener
	}

	private fun <T> readValue(
		key: String,
		defaultValue: T,
		getter: (SharedPreferences, String, T) -> T,
	): T {
		val prefs = active()
		if (prefs.contains(key)) return getter(prefs, key, defaultValue)
		val fb = fallback
		if (fb != null && fb.contains(key)) return getter(fb, key, defaultValue)
		return defaultValue
	}
}
