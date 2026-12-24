package org.jellyfin.androidtv.fork.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.fork.kids.KidsModeManager
import org.jellyfin.androidtv.fork.kids.MAX_PIN_LENGTH
import org.jellyfin.androidtv.fork.kids.MIN_PIN_LENGTH
import org.jellyfin.androidtv.fork.kids.PinSetupFlow
import org.jellyfin.androidtv.fork.kids.PinSetupResult
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.dialog.DialogBase
import org.jellyfin.androidtv.ui.base.form.Checkbox
import org.jellyfin.androidtv.ui.base.list.ListButton
import org.jellyfin.androidtv.ui.base.list.ListSection
import org.jellyfin.androidtv.ui.navigation.LocalRouter
import org.jellyfin.androidtv.ui.navigation.focus.focusKey
import org.jellyfin.androidtv.ui.settings.composable.SettingsColumn
import org.koin.compose.koinInject

const val KIDS_MODE_ROUTE = "/customization/kids-mode"
const val KIDS_MODE_PIN_ROUTE = "/customization/kids-mode-pin"

@Composable
fun SettingsKidsModeScreen() {
	val router = LocalRouter.current
	val manager = koinInject<KidsModeManager>()
	val pinSet by manager.parentPinSet.collectAsState()
	val kidIds by manager.kidUserIds.collectAsState()

	val authStore = koinInject<AuthenticationStore>()
	val serverRepository = koinInject<ServerRepository>()
	val server by serverRepository.currentServer.collectAsState()

	val users = remember(server?.id) {
		server?.id?.let { authStore.getUsers(it) }?.entries
			?.sortedBy { it.value.name }
			?.map { it.key to it.value.name }
			.orEmpty()
	}

	SettingsColumn {
		item {
			ListSection(
				overlineContent = { Text(stringResource(R.string.fork_kids_mode).uppercase()) },
				headingContent = { Text(stringResource(R.string.fork_kid_profiles_section)) },
				captionContent = { Text(stringResource(R.string.fork_kid_profiles_hint)) },
			)
		}

		item {
			ListButton(
				headingContent = { Text(stringResource(R.string.fork_parent_pin)) },
				captionContent = {
					Text(stringResource(if (pinSet) R.string.fork_pin_change_caption else R.string.fork_pin_set_caption))
				},
				onClick = { router.push(KIDS_MODE_PIN_ROUTE) },
				modifier = Modifier.focusKey(KIDS_MODE_PIN_ROUTE),
			)
		}

		if (users.isEmpty()) {
			item {
				ListButton(
					headingContent = { Text(stringResource(R.string.fork_no_local_users)) },
					onClick = {},
				)
			}
		} else {
			items(users, key = { it.first }) { (uid, name) ->
				ListButton(
					headingContent = { Text(name) },
					trailingContent = { Checkbox(checked = uid in kidIds) },
					onClick = {
						if (!manager.setKid(uid, uid !in kidIds) && uid !in kidIds) {
							// Marking a kid profile requires a PIN first
							router.push(KIDS_MODE_PIN_ROUTE)
						}
					},
					modifier = Modifier.focusKey("kid_user_$uid"),
				)
			}
		}
	}
}

@Composable
fun SettingsKidsPinScreen() {
	val router = LocalRouter.current
	val manager = koinInject<KidsModeManager>()
	val flow = remember { PinSetupFlow(manager.hasParentPin()) }
	var snap by remember { mutableStateOf(PinUiSnapshot(flow.step, flow.entry, flow.error)) }
	val sync = { snap = PinUiSnapshot(flow.step, flow.entry, flow.error) }

	val title = when (snap.step) {
		PinSetupFlow.Step.CURRENT_PIN -> stringResource(R.string.fork_pin_enter_current)
		PinSetupFlow.Step.NEW_PIN -> stringResource(R.string.fork_pin_enter_new)
		PinSetupFlow.Step.CONFIRM_PIN -> stringResource(R.string.fork_pin_confirm_new)
	}

	Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
		PinPad(
			title = title,
			entry = snap.entry,
			submitLabel = stringResource(R.string.fork_pin_unlock),
			cancelLabel = stringResource(R.string.lbl_cancel),
			errorMessage = if (snap.error) {
				stringResource(
					when (snap.step) {
						PinSetupFlow.Step.CURRENT_PIN -> R.string.fork_pin_wrong
						PinSetupFlow.Step.NEW_PIN -> R.string.fork_pin_invalid
						PinSetupFlow.Step.CONFIRM_PIN -> R.string.fork_pin_mismatch
					}
				)
			} else null,
			onDigit = { flow.onDigit(it); sync() },
			onBackspace = { flow.onBackspace(); sync() },
			onClear = { repeat(flow.entry.length) { flow.onBackspace() }; sync() },
			onSubmit = {
				val result = flow.submit { manager.verifyParentPin(it) }
				if (result is PinSetupResult.Save) {
					manager.setParentPin(result.pin)
					router.back()
				} else {
					sync()
				}
			},
			onCancel = { router.back() },
		)
	}
}

private data class PinUiSnapshot(val step: PinSetupFlow.Step, val entry: String, val error: Boolean)

/**
 * PIN prompt shown over MainActivity when a kid profile tries to leave the profile or open settings.
 */
@Composable
fun KidUnlockPrompt() {
	val manager = koinInject<KidsModeManager>()
	val pending by manager.pendingUnlock.collectAsState()

	DialogBase(
		visible = pending != null,
		onDismissRequest = { manager.cancelUnlock() },
	) {
		val request = pending ?: return@DialogBase
		var pin by remember(request) { mutableStateOf("") }
		var wrong by remember(request) { mutableStateOf(false) }

		Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
			PinPad(
				title = stringResource(R.string.fork_pin_enter_pin_title),
				entry = pin,
				submitLabel = stringResource(R.string.fork_pin_unlock),
				cancelLabel = stringResource(R.string.lbl_cancel),
				errorMessage = if (wrong) stringResource(R.string.fork_pin_wrong) else null,
				onDigit = { if (pin.length < MAX_PIN_LENGTH) { pin += it; wrong = false } },
				onBackspace = { pin = pin.dropLast(1); wrong = false },
				onClear = { pin = ""; wrong = false },
				onSubmit = {
					if (!manager.submitUnlockPin(pin)) {
						pin = ""
						wrong = true
					}
				},
				onCancel = { manager.cancelUnlock() },
			)
		}
	}
}

@Composable
private fun PinPad(
	title: String,
	entry: String,
	submitLabel: String,
	cancelLabel: String,
	errorMessage: String?,
	onDigit: (Char) -> Unit,
	onBackspace: () -> Unit,
	onClear: () -> Unit,
	onSubmit: () -> Unit,
	onCancel: () -> Unit,
) {
	Column(
		modifier = Modifier
			.clip(RoundedCornerShape(12.dp))
			.background(Color(0xFF1B1B1B))
			.padding(24.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(text = title, color = Color.White, fontSize = 18.sp)
		Spacer(Modifier.height(12.dp))
		Text(
			text = buildString { repeat(entry.length) { append("•") } }.ifEmpty { " " },
			color = Color.White,
			fontSize = 28.sp,
		)
		Spacer(Modifier.height(4.dp))
		Text(
			text = errorMessage ?: "$MIN_PIN_LENGTH–$MAX_PIN_LENGTH digits",
			color = if (errorMessage != null) Color(0xFFFF6E6E) else Color(0xFFBDBDBD),
			fontSize = 13.sp,
		)
		Spacer(Modifier.height(12.dp))

		val rows = listOf(
			listOf('1', '2', '3'),
			listOf('4', '5', '6'),
			listOf('7', '8', '9'),
		)
		for (row in rows) {
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				for (digit in row) DigitKey(digit, onDigit)
			}
			Spacer(Modifier.height(8.dp))
		}
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			Button(onClick = onClear, modifier = Modifier.width(88.dp)) {
				Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
					Text(stringResource(R.string.fork_pin_clear), fontSize = 14.sp)
				}
			}
			DigitKey('0', onDigit)
			Button(onClick = onBackspace, modifier = Modifier.width(88.dp)) {
				Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
					Text(stringResource(R.string.fork_pin_backspace), fontSize = 20.sp)
				}
			}
		}

		Spacer(Modifier.height(16.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			Button(
				onClick = onSubmit,
				enabled = entry.length >= MIN_PIN_LENGTH,
				modifier = Modifier.width(184.dp),
			) {
				Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
					Text(submitLabel)
				}
			}
			Button(onClick = onCancel, modifier = Modifier.width(104.dp)) {
				Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
					Text(cancelLabel)
				}
			}
		}
	}
}

@Composable
private fun DigitKey(digit: Char, onDigit: (Char) -> Unit) {
	Button(onClick = { onDigit(digit) }, modifier = Modifier.width(88.dp)) {
		Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
			Text(digit.toString(), fontSize = 20.sp)
		}
	}
}
