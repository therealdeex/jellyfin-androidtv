package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.androidtv.auth.repository.SessionRepositoryImpl
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.DeviceInfo

class SessionRepositoryTests : FunSpec({
	fun createRepository(apiClient: ApiClient) = SessionRepositoryImpl(
		authenticationPreferences = mockk(relaxed = true),
		authenticationStore = mockk(relaxed = true),
		userApiClient = apiClient,
		preferencesRepository = mockk(relaxed = true),
		defaultDeviceInfo = DeviceInfo(id = "device", name = "device"),
		userRepository = mockk(relaxed = true),
		serverRepository = mockk(relaxed = true),
		telemetryPreferences = mockk(relaxed = true),
	)

	test("signOut() removes the credentials from the API client") {
		val apiClient = mockk<ApiClient>(relaxed = true)

		createRepository(apiClient).signOut()

		verify { apiClient.update(null, null, any(), any()) }
	}

	// Also runs when the app is backgrounded; external and background playback still use the client
	test("destroyCurrentSession() keeps the credentials in the API client") {
		val apiClient = mockk<ApiClient>(relaxed = true)

		createRepository(apiClient).destroyCurrentSession()

		verify(exactly = 0) { apiClient.update(any(), any(), any(), any()) }
	}
})
