package org.jellyfin.androidtv.fork.preference

import android.content.SharedPreferences
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk

private fun fakePrefs(map: MutableMap<String, Any?>): SharedPreferences {
	val editor = mockk<SharedPreferences.Editor>(relaxed = true)
	every { editor.putInt(any(), any()) } answers {
		map[firstArg()] = secondArg<Int>()
		editor
	}
	every { editor.putString(any(), any()) } answers {
		map[firstArg()] = secondArg<String?>()
		editor
	}
	every { editor.remove(any()) } answers {
		map.remove(firstArg<String>())
		editor
	}
	every { editor.commit() } returns true

	return mockk<SharedPreferences>().also { prefs ->
		every { prefs.contains(any()) } answers { map.containsKey(firstArg()) }
		every { prefs.getInt(any(), any()) } answers { map[firstArg()] as? Int ?: secondArg() }
		every { prefs.getString(any(), any()) } answers { map[firstArg()] as? String ?: secondArg() }
		every { prefs.edit() } returns editor
	}
}

class ScopedUserSharedPreferencesTests : FunSpec({
	test("scoped keys persist per user while unscoped keys stay device-wide") {
		val defaultMap = mutableMapOf<String, Any?>("bitrate" to 100, "theme" to "dark")
		val files = mutableMapOf("default" to defaultMap)
		fun prefs(file: String): SharedPreferences = fakePrefs(files.getOrPut(file) { mutableMapOf() })

		var user = "u1"
		val scoped = ScopedUserSharedPreferences(
			prefsForUser = { prefs(it) },
			userId = { user },
			fallback = prefs("default"),
			scopedKeys = setOf("bitrate"),
		)

		// Seeded from device prefs
		scoped.getInt("bitrate", 0) shouldBe 100
		scoped.getString("theme", null) shouldBe "dark"

		scoped.edit().putInt("bitrate", 20).putString("theme", "light").commit()
		// Unscoped went straight to device prefs, scoped stayed in u1 file
		defaultMap["bitrate"] shouldBe 100
		defaultMap["theme"] shouldBe "light"
		files["u1"]!!["bitrate"] shouldBe 20
		files["u1"]!!.containsKey("theme") shouldBe false

		// Another user sees device bitrate seed and their own theme value
		user = "u2"
		scoped.getInt("bitrate", 0) shouldBe 100
		scoped.getString("theme", null) shouldBe "light"
	}

	test("edit binds active file at edit() time and unscoped remove only touches fallback") {
		val files = mutableMapOf("default" to mutableMapOf<String, Any?>("k" to 3))
		fun prefs(file: String): SharedPreferences = fakePrefs(files.getOrPut(file) { mutableMapOf() })
		var user = "u1"
		val scoped = ScopedUserSharedPreferences(
			prefsForUser = ::prefs,
			userId = { user },
			fallback = prefs("default"),
			scopedKeys = setOf("k"),
		)

		val e = scoped.edit()
		e.putInt("k", 42)
		user = "u2"
		e.commit()

		files["u1"]!!["k"] shouldBe 42
		files["u2"]?.get("k") shouldBe null

		scoped.edit().remove("k").commit()
		scoped.getInt("k", 0) shouldBe 3 // falls back to fallback after removal
	}
})
