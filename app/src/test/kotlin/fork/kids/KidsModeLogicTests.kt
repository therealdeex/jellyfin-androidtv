package org.jellyfin.androidtv.fork.kids

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class KidsModeLogicTests : FunSpec({
	test("PIN format requires 4 to 8 digits") {
		isValidPinFormat("123") shouldBe false
		isValidPinFormat("1234") shouldBe true
		isValidPinFormat("12345678") shouldBe true
		isValidPinFormat("123456789") shouldBe false
		isValidPinFormat("12a4") shouldBe false
		isValidPinFormat("") shouldBe false
	}

	test("salted PIN hash verifies only the right PIN and salt randomizes hash") {
		val salt1 = newPinSalt()
		val salt2 = newPinSalt()
		salt1 shouldNotBe salt2

		val h1 = hashPin("4829", salt1)
		val h2 = hashPin("4829", salt2)
		h1 shouldNotBe h2
		verifyPinHash("4829", salt1, h1) shouldBe true
		verifyPinHash("4820", salt1, h1) shouldBe false
		verifyPinHash("4829", salt2, h1) shouldBe false
		verifyPinHash("4829", salt1, "not-a-valid-hash") shouldBe false
	}

	test("unlock is only required for kid profiles with a PIN that have not unlocked yet") {
		requiresKidUnlock(isKid = true, hasPin = true, sessionUnlocked = false) shouldBe true
		requiresKidUnlock(isKid = true, hasPin = true, sessionUnlocked = true) shouldBe false
		requiresKidUnlock(isKid = true, hasPin = false, sessionUnlocked = false) shouldBe false
		requiresKidUnlock(isKid = false, hasPin = true, sessionUnlocked = false) shouldBe false
	}

	test("PIN setup without existing PIN enforces format and confirmation") {
		val flow = PinSetupFlow(initialHasPin = false)
		flow.step shouldBe PinSetupFlow.Step.NEW_PIN

		flow.onDigit('1'); flow.onDigit('2')
		flow.submit { true } shouldBe PinSetupResult.Invalid
		flow.error shouldBe true

		flow.onDigit('3'); flow.onDigit('4')
		flow.submit { true } shouldBe PinSetupResult.NextStep
		flow.step shouldBe PinSetupFlow.Step.CONFIRM_PIN

		flow.onDigit('9'); flow.onDigit('9'); flow.onDigit('9'); flow.onDigit('9')
		flow.submit { true } shouldBe PinSetupResult.Invalid
		flow.entry shouldBe ""
		flow.error shouldBe true

		"1234".forEach { flow.onDigit(it) }
		flow.submit { true } shouldBe PinSetupResult.Save("1234")
	}

	test("PIN setup with existing PIN verifies current PIN before setting a new one") {
		val flow = PinSetupFlow(initialHasPin = true)
		flow.step shouldBe PinSetupFlow.Step.CURRENT_PIN

		"0000".forEach { flow.onDigit(it) }
		flow.submit { it == "1111" } shouldBe PinSetupResult.Invalid
		flow.step shouldBe PinSetupFlow.Step.CURRENT_PIN
		flow.entry shouldBe "0000" // keep entry so user can backspace or resubmit

		flow.onBackspace()
		flow.entry shouldBe "000"

		// Clear by re-entering right PIN after backspacing one 0
		flow.onDigit('1')
		// entry is "0001" -> still wrong
		flow.submit { it == "1111" } shouldBe PinSetupResult.Invalid

		val flow2 = PinSetupFlow(initialHasPin = true)
		"1111".forEach { flow2.onDigit(it) }
		flow2.submit { it == "1111" } shouldBe PinSetupResult.NextStep
		flow2.step shouldBe PinSetupFlow.Step.NEW_PIN

		flow2.entry.length shouldBe 0
		"4829".forEach { flow2.onDigit(it) }
		flow2.onDigit('5') shouldBe true
		flow2.entry shouldBe "48295"
	}

	test("switching PIN policy only gates kid to non-kid transitions") {
		requiresProfileSwitchPin(currentIsKid = true, hasPin = true, sessionUnlocked = false, targetIsKid = true) shouldBe false
		requiresProfileSwitchPin(currentIsKid = true, hasPin = true, sessionUnlocked = false, targetIsKid = false) shouldBe true
		requiresProfileSwitchPin(currentIsKid = false, hasPin = true, sessionUnlocked = false, targetIsKid = false) shouldBe false
		requiresProfileSwitchPin(currentIsKid = true, hasPin = true, sessionUnlocked = true, targetIsKid = false) shouldBe false
		requiresProfileSwitchPin(currentIsKid = true, hasPin = false, sessionUnlocked = false, targetIsKid = false) shouldBe false
	}

	test("PIN reset via server credentials requires an admin account") {
		canResetPinWithServerAdmin(authenticated = true, isAdministrator = true) shouldBe true
		canResetPinWithServerAdmin(authenticated = true, isAdministrator = false) shouldBe false
		canResetPinWithServerAdmin(authenticated = false, isAdministrator = true) shouldBe false
	}

})
