package org.jellyfin.androidtv.fork.search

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.button.Button

/** Empty-state and hints panel for search: recents + suggestions when blank, matching hints on no results. */
@Composable
fun SearchEmptyPanel(
	query: String,
	recent: List<String>,
	suggestions: List<String>,
	onPick: (String) -> Unit,
	onClearRecent: () -> Unit,
) {
	val firstChip = remember { FocusRequester() }
	val trimmed = query.trim()

	LaunchedEffect(Unit) {
		runCatching { firstChip.requestFocus() }
	}

	val pool = suggestions.ifEmpty { FALLBACK_SEARCH_SUGGESTIONS }

	Box(modifier = Modifier.fillMaxSize().background(Color(0xF2101014)), contentAlignment = Alignment.TopStart) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 48.dp, vertical = 18.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			if (trimmed.isBlank()) {
				if (recent.isNotEmpty()) {
					Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						Text(stringResource(R.string.fork_search_recent), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
						Button(onClick = onClearRecent) { Text(stringResource(R.string.fork_search_clear_recent), fontSize = 12.sp) }
					}
					HintChips(labels = recent.take(8), firstFocus = firstChip, onPick = onPick)
					Spacer(Modifier.height(4.dp))
				}
				Text(stringResource(R.string.fork_search_suggestions), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
				HintChips(
					labels = pool.take(16),
					firstFocus = if (recent.isEmpty()) firstChip else null,
					onPick = onPick,
				)
			} else {
				Text(stringResource(R.string.fork_search_no_results, trimmed), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
				val hints = matchingSearchHints(trimmed, recent, pool)
				HintChips(
					labels = if (hints.isNotEmpty()) hints else pool.take(8),
					firstFocus = firstChip,
					onPick = onPick,
				)
			}
		}
	}
}

@Composable
private fun HintChips(labels: List<String>, firstFocus: FocusRequester?, onPick: (String) -> Unit) {
	Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
		labels.chunked(4).forEachIndexed { rowIndex, group ->
			Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
				group.forEachIndexed { index, label ->
					val isFirst = rowIndex == 0 && index == 0 && firstFocus != null
					Button(
						onClick = { onPick(label) },
						modifier = if (isFirst) Modifier.focusRequester(firstFocus!!) else Modifier,
					) {
						Text(label, fontSize = 14.sp)
					}
				}
			}
		}
	}
}
