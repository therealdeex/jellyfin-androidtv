package org.jellyfin.androidtv.fork.nav

import android.content.Context
import android.util.AttributeSet
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.fork.kids.KidsModeManager
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.ui.NowPlayingComposable
import org.jellyfin.androidtv.ui.base.Icon
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.ProfilePicture
import org.jellyfin.androidtv.ui.base.ProvideTextStyle
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.button.ButtonDefaults
import org.jellyfin.androidtv.ui.base.button.IconButton
import org.jellyfin.androidtv.ui.base.button.IconButtonDefaults
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncherHelper
import org.jellyfin.androidtv.ui.navigation.ActivityDestinations
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.ui.settings.compat.SettingsViewModel
import org.jellyfin.androidtv.ui.shared.toolbar.ToolbarClock
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.primaryImage
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel
import timber.log.Timber

sealed interface NavTab {
	data object Home : NavTab
	data class Library(val id: UUID) : NavTab
	data object Search : NavTab
}

/**
 * The bar at the top of the main screens: user, home and every library on the left; music, search, settings and
 * the clock on the right.
 */
@Composable
fun NavBar(active: NavTab?, modifier: Modifier = Modifier) {
	val navigationRepository = koinInject<NavigationRepository>()
	val libraryTabs = koinInject<LibraryTabs>()
	val settingsViewModel = koinActivityViewModel<SettingsViewModel>()
	val libraries by libraryTabs.libraries.collectAsState(emptyList())
	val scope = rememberCoroutineScope()
	val activeTab = remember { FocusRequester() }

	LaunchedEffect(libraryTabs) { libraryTabs.refresh() }

	fun openLibrary(library: BaseItemDto) {
		scope.launch {
			try {
				val destination = ItemLauncherHelper.getUserViewDestination(library)
				// The libraries are siblings: back goes to home from each of them
				navigationRepository.navigate(destination, replace = active != NavTab.Home)
			} catch (err: ApiClientException) {
				Timber.w(err, "Unable to open library")
			}
		}
	}

	JellyfinTheme(colorScheme = JellyfinTheme.colorScheme.copy(button = Color.Transparent)) {
		ProvideTextStyle(JellyfinTheme.typography.default.copy(fontWeight = FontWeight.W600)) {
			Row(
				modifier = modifier
					.fillMaxWidth()
					.padding(start = 46.dp, end = 48.dp)
					.padding(top = 18.dp)
					.height(40.dp)
					.focusRestorer(if (active != null) activeTab else FocusRequester.Default)
					.focusGroup(),
				horizontalArrangement = Arrangement.spacedBy(6.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				UserButton()

				Row(
					modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
					horizontalArrangement = Arrangement.spacedBy(2.dp),
				) {
					NavTabButton(stringResource(R.string.lbl_home), active == NavTab.Home, activeTab) {
						navigationRepository.reset(Destinations.home, clearHistory = true)
					}
					libraries.forEach { library ->
						NavTabButton(library.name.orEmpty(), active == NavTab.Library(library.id), activeTab) { openLibrary(library) }
					}
				}

				NowPlayingComposable(onFocusableChange = {})

				val searchActive = active == NavTab.Search
				IconButton(
					onClick = { if (!searchActive) navigationRepository.navigate(Destinations.search()) },
					colors = tabColors(searchActive),
					modifier = if (searchActive) Modifier.focusRequester(activeTab) else Modifier,
				) {
					Icon(ImageVector.vectorResource(R.drawable.ic_search), stringResource(R.string.lbl_search))
				}
				IconButton(onClick = { settingsViewModel.show() }) {
					Icon(ImageVector.vectorResource(R.drawable.ic_settings), stringResource(R.string.lbl_settings))
				}
				ToolbarClock(Modifier.padding(start = 8.dp))
			}
		}
	}
}

@Composable
private fun NavTabButton(label: String, active: Boolean, focusRequester: FocusRequester, onClick: () -> Unit) = Button(
	onClick = { if (!active) onClick() },
	colors = tabColors(active),
	contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
	modifier = if (active) Modifier.focusRequester(focusRequester) else Modifier,
) {
	Text(label, maxLines = 1)
}

@Composable
private fun tabColors(active: Boolean) = if (active) ButtonDefaults.colors(
	containerColor = JellyfinTheme.colorScheme.buttonActive,
	contentColor = JellyfinTheme.colorScheme.onButtonActive,
) else ButtonDefaults.colors()

/** Switches to another user. */
@Composable
private fun UserButton() {
	val api = koinInject<ApiClient>()
	val userRepository = koinInject<UserRepository>()
	val mediaManager = koinInject<MediaManager>()
	val sessionRepository = koinInject<SessionRepository>()
	val kidsMode = koinInject<KidsModeManager>()
	val activity = LocalActivity.current
	val appContext = LocalContext.current.applicationContext

	// The user is null while signing out, keep the picture until the screen closes
	val currentUser by remember { userRepository.currentUser.filterNotNull() }.collectAsState(null)
	val image = remember(currentUser) { currentUser?.primaryImage?.getUrl(api) }
	val imageState by rememberAsyncImagePainter(image).state.collectAsState()

	IconButton(
		onClick = {
			kidsMode.withUnlockOrRequest {
				mediaManager.clearAudioQueue()
				// Sign out (not just destroy) so the shared API client stops acting as this user, and don't leave this
				// user's items on the Android TV home screen
				sessionRepository.signOut()
				ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
					runCatching { LeanbackChannelWorker.clearPrograms(appContext) }
						.onFailure { Timber.w(it, "Unable to clear launcher programs") }
				}

				activity?.startActivity(ActivityDestinations.startup(activity))
				activity?.finishAfterTransition()
			}
		},
		contentPadding = if (imageState is AsyncImagePainter.State.Success) PaddingValues(3.dp) else IconButtonDefaults.ContentPadding,
	) {
		ProfilePicture(
			url = image,
			contentDescription = stringResource(R.string.lbl_switch_user),
			modifier = Modifier.aspectRatio(1f).clip(IconButtonDefaults.Shape),
		)
	}
}

/** The [NavBar] for layouts. */
class NavBarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AbstractComposeView(context, attrs) {
	private val library = MutableStateFlow<UUID?>(null)

	fun setLibrary(id: UUID?) {
		library.value = id
	}

	@Composable
	override fun Content() {
		val library by library.collectAsState()
		NavBar(library?.let(NavTab::Library))
	}
}
