package org.jellyfin.androidtv.fork.kids

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.ServerUserRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.ui.base.ProfilePicture
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button
import org.jellyfin.androidtv.ui.base.dialog.DialogBase
import org.jellyfin.androidtv.ui.navigation.ActivityDestinations
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import java.util.UUID
import org.koin.compose.koinInject

private data class SwitchTarget(
	val id: UUID,
	val name: String,
	val imageUrl: String?,
	val isKid: Boolean,
	val hasToken: Boolean,
	val isCurrent: Boolean,
)

/**
 * One-tap profile switcher for the top navigation bar. Entering a kid profile never needs the PIN;
 * leaving a kid profile for an adult profile asks for the parent PIN via [KidsModeManager.withUnlockOrRequest].
 */
@Composable
fun ProfileSwitcherDialog(visible: Boolean, onDismiss: () -> Unit) {
	val kidsMode = koinInject<KidsModeManager>()
	val userRepository = koinInject<UserRepository>()
	val sessionRepository = koinInject<SessionRepository>()
	val serverRepository = koinInject<ServerRepository>()
	val serverUserRepository = koinInject<ServerUserRepository>()
	val authStore = koinInject<AuthenticationStore>()
	val mediaManager = koinInject<MediaManager>()
	val navigationRepository = koinInject<NavigationRepository>()
	val api = koinInject<ApiClient>()

	val activity = LocalActivity.current
	val appContext = LocalContext.current.applicationContext

	val server by serverRepository.currentServer.collectAsState()
	val currentUser by userRepository.currentUser.collectAsState()
	val kidIds by kidsMode.kidUserIds.collectAsState()
	var publicUsers by remember(server?.id) { mutableStateOf<List<Pair<UUID, String>>>(emptyList()) }

	LaunchedEffect(visible, server?.id) {
		val srv = server
		if (visible && srv != null) {
			publicUsers = withContext(Dispatchers.IO) {
				runCatching { serverUserRepository.getPublicServerUsers(srv).map { it.id to it.name } }
					.getOrDefault(emptyList())
			}
		}
	}

	fun signOutToStartup() {
		mediaManager.clearAudioQueue()
		sessionRepository.signOut()
		ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
			runCatching { LeanbackChannelWorker.clearPrograms(appContext) }
		}
		activity?.let {
			it.startActivity(ActivityDestinations.startup(it))
			it.finishAfterTransition()
		}
	}

	fun selectTarget(target: SwitchTarget) {
		if (target.isCurrent) return
		val srv = server ?: return
		onDismiss()
		// Run on the process scope: this dialog leaves composition before a PIN prompt finishes
		val action = {
			ProcessLifecycleOwner.get().lifecycleScope.launch {
				val ok = runCatching { sessionRepository.switchCurrentSession(srv.id, target.id) }.getOrDefault(false)
				if (ok) {
					mediaManager.clearAudioQueue()
					ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
						runCatching { LeanbackChannelWorker.clearPrograms(appContext) }
					}
					navigationRepository.reset(Destinations.home, clearHistory = true)
				} else {
					// Not signed in on this device yet: fall back to the normal startup login flow
					signOutToStartup()
				}
			}
		}
		if (kidsMode.canSwitchToWithoutPin(target.id)) action()
		else kidsMode.withUnlockOrRequest { action() }
	}

	val targets: List<SwitchTarget> = remember(server?.id, publicUsers, kidIds, currentUser?.id, visible) {
		val srvId = server?.id ?: return@remember emptyList()
		val stored = authStore.getUsers(srvId).orEmpty()
			.map { (uid, u) ->
				SwitchTarget(
					id = uid,
					name = u.name,
					imageUrl = u.imageTag?.let { tag -> api.imageApi.getUserImageUrl(userId = uid, tag = tag) },
					isKid = uid in kidIds,
					hasToken = u.accessToken != null,
					isCurrent = uid == currentUser?.id,
				)
			}
			.sortedBy { it.name.lowercase() }
		val extra = publicUsers
			.filter { (uid, _) -> stored.none { it.id == uid } }
			.map { (uid, name) ->
				SwitchTarget(
					id = uid,
					name = name,
					imageUrl = api.imageApi.getUserImageUrl(userId = uid, tag = null),
					isKid = uid in kidIds,
					hasToken = false,
					isCurrent = uid == currentUser?.id,
				)
			}
		(stored + extra).distinctBy { it.id }
	}

	DialogBase(visible = visible, onDismissRequest = onDismiss) {
		Column(
			modifier = Modifier
				.clip(RoundedCornerShape(14.dp))
				.background(Color(0xF21B1B1B))
				.padding(28.dp)
				.width(820.dp),
			verticalArrangement = Arrangement.spacedBy(20.dp),
		) {
			Text(
				text = stringResource(R.string.fork_profile_switch_title),
				color = Color.White,
				fontSize = 22.sp,
			)

			Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
				targets.chunked(5).forEach { rowTargets ->
					Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						rowTargets.forEach { target ->
							Column(
								horizontalAlignment = Alignment.CenterHorizontally,
								modifier = Modifier.width(144.dp),
							) {
								Button(
									onClick = { selectTarget(target) },
									modifier = Modifier.size(104.dp),
								) {
									Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
										ProfilePicture(
											url = target.imageUrl,
											contentDescription = target.name,
											modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)),
										)
									}
								}
								Spacer(Modifier.size(6.dp))
								Text(
									text = target.name,
									color = Color.White,
									fontSize = 14.sp,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									textAlign = TextAlign.Center,
								)
								val badge = when {
									target.isCurrent -> stringResource(R.string.fork_profile_current)
									target.isKid -> stringResource(R.string.fork_profile_kid_badge)
									else -> ""
								}
								if (badge.isNotEmpty()) {
									Text(text = badge, color = Color(0xFF9E9E9E), fontSize = 11.sp)
								}
							}
						}
					}
				}
			}

			Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
				Button(onClick = {
					onDismiss()
					kidsMode.withUnlockOrRequest { signOutToStartup() }
				}) {
					Text(stringResource(R.string.fork_profile_sign_out))
				}
				Spacer(Modifier.width(10.dp))
				Button(onClick = onDismiss) {
					Text(stringResource(R.string.lbl_cancel))
				}
			}
		}
	}
}
