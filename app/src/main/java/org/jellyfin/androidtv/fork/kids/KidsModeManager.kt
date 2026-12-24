package org.jellyfin.androidtv.fork.kids

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import org.jellyfin.androidtv.auth.repository.UserRepository
import java.util.UUID

const val KIDS_MODE_PREFS_FILE = "fork_kids_mode"

class UnlockRequest internal constructor(val onUnlocked: () -> Unit)

/**
 * Device-local kid profile flags and the parent PIN guarding leaving a kid profile or opening settings.
 *
 * A profile marked as a kid can only be flagged when a parent PIN exists, so a kid can never be locked
 * out without a way in. PINs are stored as salted SHA-256 hashes and this store is not in the backup
 * allowlist. Unlocking lasts until the app goes to the background or the user changes.
 */
class KidsModeManager(
	context: Context,
	private val userRepository: UserRepository,
) {
	private val prefs = context.getSharedPreferences(KIDS_MODE_PREFS_FILE, Context.MODE_PRIVATE)

	private val _kidUserIds = MutableStateFlow(loadKidIds())
	val kidUserIds: StateFlow<Set<UUID>> = _kidUserIds.asStateFlow()

	private val _parentPinSet = MutableStateFlow(hasParentPin())
	val parentPinSet: StateFlow<Boolean> = _parentPinSet.asStateFlow()

	private val _sessionUnlocked = MutableStateFlow(false)
	val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()

	private val _pendingUnlock = MutableStateFlow<UnlockRequest?>(null)
	val pendingUnlock: StateFlow<UnlockRequest?> = _pendingUnlock.asStateFlow()

	val isCurrentUserKid: StateFlow<Boolean> = combine(userRepository.currentUser, _kidUserIds) { user, kids ->
		user?.id != null && user.id in kids
	}.stateIn(userRepositoryScope(), SharingStarted.Eagerly, false)

	init {
		val scope = userRepositoryScope()
		userRepository.currentUser
			.map { it?.id }
			.distinctUntilChanged()
			.onEach { _sessionUnlocked.value = false }
			.launchIn(scope)

		ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
			override fun onStop(owner: LifecycleOwner) {
				_sessionUnlocked.value = false
			}
		})
	}

	fun isKid(userId: UUID): Boolean = userId in _kidUserIds.value

	/** Marks or unmarks a kid profile on this device. Marking requires a parent PIN. */
	fun setKid(userId: UUID, kid: Boolean): Boolean {
		if (kid && !hasParentPin()) return false
		prefs.edit().putBoolean(keyForUser(userId), kid).apply()
		_kidUserIds.value = loadKidIds()
		return true
	}

	fun hasParentPin(): Boolean = prefs.getString(KEY_SALT, null) != null && prefs.getString(KEY_HASH, null) != null

	fun setParentPin(pin: String): Boolean {
		if (!isValidPinFormat(pin)) return false
		val salt = newPinSalt()
		prefs.edit()
			.putString(KEY_SALT, salt)
			.putString(KEY_HASH, hashPin(pin, salt))
			.apply()
		_parentPinSet.value = true
		return true
	}

	fun verifyParentPin(pin: String): Boolean {
		val salt = prefs.getString(KEY_SALT, null) ?: return false
		val hash = prefs.getString(KEY_HASH, null) ?: return false
		return verifyPinHash(pin, salt, hash)
	}

	fun requiresUnlockNow(): Boolean {
		val uid = userRepository.currentUser.value?.id ?: return false
		return requiresKidUnlock(isKid(uid), hasParentPin(), _sessionUnlocked.value)
	}

	fun canSwitchToWithoutPin(targetUserId: UUID): Boolean = !requiresProfileSwitchPin(
		isCurrentUserKid.value,
		hasParentPin(),
		_sessionUnlocked.value,
		isKid(targetUserId),
	)

	/**
	 * Runs [action] right away when no PIN gate applies; otherwise asks for the parent PIN and runs it
	 * once unlocked.
	 */
	fun withUnlockOrRequest(action: () -> Unit) {
		if (requiresUnlockNow()) {
			_pendingUnlock.value = UnlockRequest(action)
		} else {
			action()
		}
	}

	fun submitUnlockPin(pin: String): Boolean {
		if (!verifyParentPin(pin)) return false
		_sessionUnlocked.value = true
		val request = _pendingUnlock.value
		_pendingUnlock.value = null
		request?.onUnlocked?.invoke()
		return true
	}

	fun cancelUnlock() {
		_pendingUnlock.value = null
	}

	private fun loadKidIds(): Set<UUID> = prefs.all.asSequence()
		.filter { it.key.startsWith(KEY_KID_PREFIX) && it.value == true }
		.mapNotNull { runCatching { UUID.fromString(it.key.removePrefix(KEY_KID_PREFIX)) }.getOrNull() }
		.toSet()

	private fun keyForUser(userId: UUID) = "$KEY_KID_PREFIX$userId"

	private fun userRepositoryScope() = ProcessLifecycleOwner.get().lifecycleScope

	private companion object {
		const val KEY_SALT = "parent_pin_salt"
		const val KEY_HASH = "parent_pin_hash"
		const val KEY_KID_PREFIX = "kid_"
	}
}
