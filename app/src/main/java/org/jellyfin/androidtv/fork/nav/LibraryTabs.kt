package org.jellyfin.androidtv.fork.nav

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.repository.UserViewsRepository
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import timber.log.Timber
import java.util.UUID
import kotlinx.coroutines.flow.first

/**
 * The libraries of the current user for the [NavBar]. Remembered, so the bar is complete when a screen opens.
 */
class LibraryTabs(
	private val userViewsRepository: UserViewsRepository,
	private val userRepository: UserRepository,
) {
	private data class Loaded(val userId: UUID, val libraries: List<BaseItemDto>)

	private val loaded = MutableStateFlow<Loaded?>(null)

	val libraries: Flow<List<BaseItemDto>> = combine(loaded, userRepository.currentUser) { loaded, user ->
		loaded?.takeIf { it.userId == user?.id }?.libraries.orEmpty()
	}.distinctUntilChanged()

	suspend fun refresh() {
		val userId = userRepository.currentUser.value?.id ?: return
		try {
			loaded.value = Loaded(userId, userViewsRepository.views.first().toList())
		} catch (err: ApiClientException) {
			Timber.w(err, "Unable to load the libraries")
		}
	}
}
