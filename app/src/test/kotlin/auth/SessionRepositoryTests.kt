package org.jellyfin.androidtv.auth

import io.kotest.core.spec.style.FunSpec
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.androidtv.auth.repository.SessionRepositoryImpl
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.DeviceInfo

class SessionRepositoryTests : FunSpec({
	test("destroyCurrentSession() removes the credentials from the API client") {
		val apiClient = mockk<ApiClient>(relaxed = true)
		val repository = SessionRepositoryImpl(
			authenticationPreferences = mockk(relaxed = true),
			authenticationStore = mockk(relaxed = true),
			userApiClient = apiClient,
			preferencesRepository = mockk(relaxed = true),
			defaultDeviceInfo = DeviceInfo(id = "device", name = "device"),
			userRepository = mockk(relaxed = true),
			serverRepository = mockk(relaxed = true),
			telemetryPreferences = mockk(relaxed = true),
		)

		repository.destroyCurrentSession()

		verify { apiClient.update(null, null, any(), any()) }
	}
})
