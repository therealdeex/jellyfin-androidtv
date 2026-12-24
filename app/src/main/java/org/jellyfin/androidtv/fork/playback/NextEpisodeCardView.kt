package org.jellyfin.androidtv.fork.playback

import android.content.Context
import android.util.AttributeSet
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.AsyncImage

/**
 * In-player next-episode card. Focus highlight is drawn from [NextEpisodeCardUi.focusedButton] instead
 * of Android view focus so the player's leanback overlay keeps ownership of the remote.
 */
class NextEpisodeCardView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	defStyle: Int = 0,
) : AbstractComposeView(context, attrs, defStyle) {
	private val _ui = MutableStateFlow(NextEpisodeCardUi())

	var onPlayNext: (() -> Unit)? = null
	var onDismiss: (() -> Unit)? = null
	var onDismissBack: (() -> Unit)? = null

	fun render(ui: NextEpisodeCardUi) {
		_ui.value = ui
	}

	@Composable
	override fun Content() {
		val ui by _ui.collectAsState()
		// Handles remote Back delivered via OnBackPressedDispatcher / OnBackInvoked, which skips dispatchKeyEvent
		BackHandler(enabled = ui.visible) {
			onDismissBack?.invoke() ?: onDismiss?.invoke()
		}
		NextEpisodeCardContent(
			ui = ui,
			onPlayNext = { onPlayNext?.invoke() },
			onDismiss = { onDismiss?.invoke() },
		)
	}
}

@Composable
fun NextEpisodeCardContent(
	ui: NextEpisodeCardUi,
	onPlayNext: () -> Unit,
	onDismiss: () -> Unit,
) {
	Box(
		modifier = Modifier.fillMaxSize().padding(start = 48.dp, bottom = 56.dp),
		contentAlignment = Alignment.BottomStart,
	) {
		AnimatedVisibility(visible = ui.visible, enter = fadeIn(), exit = fadeOut()) {
			Row(
				modifier = Modifier
					.clip(RoundedCornerShape(10.dp))
					.background(Color(0xEB121212))
					.padding(14.dp),
				horizontalArrangement = Arrangement.spacedBy(16.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (ui.imageUrl != null) {
					AsyncImage(
						url = ui.imageUrl,
						blurHash = ui.blurHash,
						aspectRatio = 16f / 9f,
						modifier = Modifier
							.width(160.dp)
							.aspectRatio(16f / 9f)
							.clip(RoundedCornerShape(6.dp)),
					)
				}

				Column {
					Text(
						text = stringResource(R.string.lbl_next_up).uppercase(),
						color = Color(0xFFBDBDBD),
						fontSize = 12.sp,
					)
					Text(
						text = ui.title,
						color = Color.White,
						fontSize = 19.sp,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					if (ui.subtitle.isNotEmpty()) {
						Text(
							text = ui.subtitle,
							color = Color(0xFFBDBDBD),
							fontSize = 14.sp,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}

					Spacer(Modifier.height(12.dp))

					Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						CardPill(
							text = stringResource(R.string.fork_next_episode_play),
							focused = ui.focusedButton == NEXT_EPISODE_PLAY_BUTTON,
							onClick = onPlayNext,
						)
						CardPill(
							text = stringResource(R.string.fork_next_episode_dismiss),
							focused = ui.focusedButton == NEXT_EPISODE_DISMISS_BUTTON,
							onClick = onDismiss,
						)
					}
				}
			}
		}
	}
}

@Composable
private fun CardPill(text: String, focused: Boolean, onClick: () -> Unit) {
	Box(
		modifier = Modifier
			.clip(RoundedCornerShape(20.dp))
			.background(if (focused) Color.White else Color(0x40FFFFFF))
			.clickable(onClick = onClick)
			.padding(horizontal = 14.dp, vertical = 7.dp),
	) {
		Text(
			text = text,
			color = if (focused) Color.Black else Color.White,
			fontSize = 14.sp,
		)
	}
}
