package org.jellyfin.androidtv.fork.kids

import java.security.MessageDigest
import java.security.SecureRandom

const val MIN_PIN_LENGTH = 4
const val MAX_PIN_LENGTH = 8

fun isValidPinFormat(pin: String): Boolean = pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all(Char::isDigit)

fun newPinSalt(): String {
	val bytes = ByteArray(16)
	SecureRandom().nextBytes(bytes)
	return bytes.toHex()
}

fun hashPin(pin: String, saltHex: String): String {
	val salt = saltHex.hexToBytes()
	val digest = MessageDigest.getInstance("SHA-256")
	digest.update(salt)
	digest.update(pin.toByteArray(Charsets.UTF_8))
	return digest.digest().toHex()
}

fun verifyPinHash(pin: String, saltHex: String, expectedHashHex: String): Boolean = try {
	val expected = expectedHashHex.hexToBytes()
	val actual = hashPin(pin, saltHex).hexToBytes()
	MessageDigest.isEqual(actual, expected)
} catch (_: IllegalArgumentException) {
	false
}

/**
 * Whether leaving a kid profile or opening settings right now needs the parent PIN.
 */
fun requiresKidUnlock(isKid: Boolean, hasPin: Boolean, sessionUnlocked: Boolean): Boolean =
	isKid && hasPin && !sessionUnlocked

/**
 * Switching into another kid profile is always free. Switching from a kid profile to an adult profile
 * needs the parent PIN unless this session is already unlocked.
 */
fun requiresProfileSwitchPin(
	currentIsKid: Boolean,
	hasPin: Boolean,
	sessionUnlocked: Boolean,
	targetIsKid: Boolean,
): Boolean = currentIsKid && hasPin && !sessionUnlocked && !targetIsKid

fun canResetPinWithServerAdmin(authenticated: Boolean, isAdministrator: Boolean): Boolean =
	authenticated && isAdministrator

private val HEX_DIGITS = "0123456789abcdef".toCharArray()

private fun ByteArray.toHex() = buildString(this.size * 2) {
	for (b in this@toHex) {
		val v = b.toInt() and 0xFF
		append(HEX_DIGITS[v ushr 4])
		append(HEX_DIGITS[v and 0xF])
	}
}

private fun String.hexToBytes(): ByteArray {
	require(length % 2 == 0) { "Odd hex length" }
	return ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

sealed interface PinSetupResult {
	data object Invalid : PinSetupResult
	data object NextStep : PinSetupResult
	data class Save(val pin: String) : PinSetupResult
}

/**
 * Pure multi-step flow for setting a parent PIN: verify current PIN (when one exists), enter new PIN,
 * confirm new PIN. Drives both the setup screen and its unit tests.
 */
class PinSetupFlow(initialHasPin: Boolean) {
	enum class Step { CURRENT_PIN, NEW_PIN, CONFIRM_PIN }

	var step: Step = if (initialHasPin) Step.CURRENT_PIN else Step.NEW_PIN
		private set
	var entry: String = ""
		private set
	var error: Boolean = false
		private set

	private var pendingPin: String? = null

	fun onDigit(digit: Char): Boolean {
		if (digit !in '0'..'9' || entry.length >= MAX_PIN_LENGTH) return false
		entry += digit
		error = false
		return true
	}

	fun onBackspace() {
		entry = entry.dropLast(1)
		error = false
	}

	fun submit(verifyCurrentPin: (String) -> Boolean): PinSetupResult = when (step) {
		Step.CURRENT_PIN -> {
			if (verifyCurrentPin(entry)) {
				advanceTo(Step.NEW_PIN)
				PinSetupResult.NextStep
			} else {
				error = true
				PinSetupResult.Invalid
			}
		}

		Step.NEW_PIN -> {
			if (!isValidPinFormat(entry)) {
				error = true
				PinSetupResult.Invalid
			} else {
				pendingPin = entry
				advanceTo(Step.CONFIRM_PIN)
				PinSetupResult.NextStep
			}
		}

		Step.CONFIRM_PIN -> {
			val pending = pendingPin
			if (pending != null && pending == entry) {
				pendingPin = null
				entry = ""
				error = false
				PinSetupResult.Save(pending)
			} else {
				entry = ""
				error = true
				PinSetupResult.Invalid
			}
		}
	}

	private fun advanceTo(next: Step) {
		step = next
		entry = ""
		error = false
	}
}
