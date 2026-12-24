package org.jellyfin.androidtv.fork.playback

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import coil3.compose.rememberAsyncImagePainter
import android.util.AttributeSet
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.AbstractComposeView
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.ui.base.Text

/** Pause overlay with cast row, chapter jump cards and a Resume pill. Highlight is state-driven. */
class PauseOverlayView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
	defStyle: Int = 0,
) : AbstractComposeView(context, attrs, defStyle) {
	private val _ui = MutableStateFlow(PauseOverlayUi())

	var onSelect: ((Int) -> Unit)? = null
	var onDismissBack: (() -> Unit)? = null

	fun render(ui: PauseOverlayUi) {
		_ui.value = ui
	}

	@Composable
	override fun Content() {
		val ui by _ui.collectAsState()
		BackHandler(enabled = ui.visible) {
			onDismissBack?.invoke()
		}
		PauseOverlayContent(
			ui = ui,
			onSelect = { onSelect?.invoke(it) },
		)
	}
}

@Composable
fun PauseOverlayContent(ui: PauseOverlayUi, onSelect: (Int) -> Unit) {
	Box(
		modifier = Modifier.fillMaxSize().background(if (ui.visible) Color(0x66000000) else Color.Transparent),
		contentAlignment = Alignment.BottomCenter,
	) {
		if (ui.visible) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(start = 48.dp, end = 48.dp, bottom = 40.dp)
					.clip(RoundedCornerShape(14.dp))
					.background(Color(0xF0141418))
					.padding(horizontal = 24.dp, vertical = 18.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Column {
					Text("PAUSED", color = Color(0xFF9E9E9E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
					Text(
						text = ui.title,
						color = Color.White,
						fontSize = 24.sp,
						fontWeight = FontWeight.Bold,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					if (ui.subtitle.isNotEmpty()) {
						Text(ui.subtitle, color = Color(0xFFBDBDBD), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
					}
				}

				if (ui.cast.isNotEmpty()) {
					Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
						ui.cast.take(5).forEach { member ->
							Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
								Box(
									modifier = Modifier
										.size(36.dp)
										.clip(CircleShape)
										.background(Color(0xFF2E2E34)),
								) {
									if (member.imageUrl != null) {
										Image(
											painter = rememberAsyncImagePainter(member.imageUrl),
											contentDescription = member.name,
											contentScale = ContentScale.Crop,
											modifier = Modifier.fillMaxSize(),
										)
									}
								}
								Column {
									Text(member.name, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
									if (!member.role.isNullOrBlank()) {
										Text(member.role, color = Color(0xFFA5A5A5), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
									}
								}
							}
						}
					}
				}

				if (ui.chapters.isNotEmpty()) {
					val listState = rememberLazyListState()
					val chapterFocus = ui.focusedIndex - 1
					LaunchedEffect(chapterFocus, ui.chapters.size) {
						if (chapterFocus >= 0 && chapterFocus < ui.chapters.size) {
							listState.animateScrollToItem(chapterFocus)
						}
					}
					LazyRow(
						state = listState,
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(10.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						item {
							PauseActionPill(
								label = "Resume",
								focused = ui.focusedIndex == 0,
								onClick = { onSelect(0) },
							)
						}
						itemsIndexed(ui.chapters) { index, chapter ->
							ChapterCard(
								chapter = chapter,
								focused = ui.focusedIndex == index + 1,
								onClick = { onSelect(index + 1) },
							)
						}
					}
				} else {
					Row {
						PauseActionPill(
							label = "Resume playback",
							focused = true,
							onClick = { onSelect(0) },
						)
					}
				}
			}
		}
	}
}

@Composable
private fun PauseActionPill(label: String, focused: Boolean, onClick: () -> Unit) {
	Box(
		modifier = Modifier
			.clip(RoundedCornerShape(20.dp))
			.background(if (focused) Color.White else Color(0xFF33333A))
			.clickable(onClick = onClick)
			.padding(horizontal = 20.dp, vertical = 10.dp),
	) {
		Text(label, color = if (focused) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
	}
}

@Composable
private fun ChapterCard(chapter: PauseChapterUi, focused: Boolean, onClick: () -> Unit) {
	if (chapter.imageUrl == null) {
		Column(
			modifier = Modifier
				.width(168.dp)
				.height(76.dp)
				.clip(RoundedCornerShape(8.dp))
				.background(if (focused) Color(0xFF2E2E36) else Color(0xFF232329))
				.border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
				.clickable(onClick = onClick)
				.padding(horizontal = 10.dp, vertical = 8.dp),
			verticalArrangement = Arrangement.spacedBy(3.dp),
		) {
			Text(chapter.timeLabel, color = Color(0xFFB79CED), fontSize = 12.sp, fontWeight = FontWeight.Bold)
			Text(text = chapter.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
		return
	}

	Column(
		modifier = Modifier
			.width(124.dp)
			.clickable(onClick = onClick)
			.border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
			.padding(4.dp),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(16f / 9f)
				.clip(RoundedCornerShape(6.dp))
				.background(Color(0xFF26262B)),
		) {
			if (chapter.imageUrl != null) {
				Image(
					painter = rememberAsyncImagePainter(chapter.imageUrl),
					contentDescription = chapter.name,
					contentScale = ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
			}
		}
		Text(text = chapter.name, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
		Text(text = chapter.timeLabel, color = Color(0xFF9E9E9E), fontSize = 10.sp)
	}
}
