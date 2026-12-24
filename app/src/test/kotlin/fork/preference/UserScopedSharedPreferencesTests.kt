package org.jellyfin.androidtv.fork.preference

import android.content.SharedPreferences
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class UserScopedSharedPreferencesTests : FunSpec({
	test("reads fall back to device preferences until user overrides, and writes only touch user file") {
		val files = mutableMapOf<String, MutableMap<String, Any?>>("default" to mutableMapOf("k" to 5))
		fun prefsFor(file: String): SharedPreferences {
			val map = files.getOrPut(file) { mutableMapOf() }
			val editor = mockk<SharedPreferences.Editor>(relaxed = true)
			every { editor.putInt(any(), any()) } answers {
				val key = firstArg<String>()
				val value = secondArg<Int>()
				map[key] = value
				editor
			}
			every { editor.commit() } returns true

			val prefs = mockk<SharedPreferences>()
			every { prefs.contains(any()) } answers { map.containsKey(firstArg()) }
			every { prefs.getInt(any(), any()) } answers { map[firstArg()] as? Int ?: secondArg() }
			every { prefs.getString(any(), any()) } answers { map[firstArg()] as? String ?: secondArg() }
			every { prefs.edit() } returns editor
			return prefs
		}

		var currentUser = "userA"
		val scoped = UserScopedSharedPreferences(
			prefsForUser = ::prefsFor,
			userId = { currentUser },
			fallback = prefsFor("default"),
		)

		// Seeded from device-wide value
		scoped.getInt("k", 0) shouldBe 5

		// Override for user A only
		scoped.edit().putInt("k", 11).commit()
		files["default"]!!["k"] shouldBe 5
		files["userA"]!!["k"] shouldBe 11
		scoped.getInt("k", 0) shouldBe 11

		// User B still gets the device default
		currentUser = "userB"
		scoped.getInt("k", 0) shouldBe 5

		// Editor captured user A's file even if user changes before apply
		currentUser = "userA"
		val lateEditor = scoped.edit()
		currentUser = "userB"
		lateEditor.putInt("k", 42).apply()
		files["userA"]!!["k"] shouldBe 42
		files["userB"]!!.containsKey("k") shouldBe false
	}
})
