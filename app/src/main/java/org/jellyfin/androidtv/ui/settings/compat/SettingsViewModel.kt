package org.jellyfin.androidtv.ui.settings.compat

import androidx.lifecycle.ViewModel
import org.jellyfin.androidtv.fork.kids.KidsModeManager // Fork
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.java.KoinJavaComponent

class SettingsViewModel : ViewModel() {
	private val _visible = MutableStateFlow(false)
	val visible get() = _visible.asStateFlow()

	fun show() {
		// Fork: opening settings from a kid profile asks for the parent PIN first
		val kidsMode: KidsModeManager? = KoinJavaComponent.getOrNull(KidsModeManager::class.java)
		if (kidsMode != null) kidsMode.withUnlockOrRequest { _visible.value = true }
		else _visible.value = true
	}

	fun hide() {
		_visible.value = false
	}
}
