package org.jellyfin.androidtv.fork.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.androidtv.fork.preference.TrailerPreviewMode
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.form.Checkbox
import org.jellyfin.androidtv.ui.base.form.RadioButton
import org.jellyfin.androidtv.ui.base.list.ListButton
import org.jellyfin.androidtv.ui.base.list.ListSection
import org.jellyfin.androidtv.ui.navigation.LocalRouter
import org.jellyfin.androidtv.ui.navigation.focus.focusKey
import org.jellyfin.androidtv.ui.settings.compat.rememberPreference
import org.jellyfin.androidtv.ui.settings.composable.SettingsColumn
import org.koin.compose.koinInject

const val TRAILER_PREVIEW_ROUTE = "/customization/trailer-preview"

/** The fork's entries on the customization screen. */
fun LazyListScope.stageSettings() {
	item {
		val router = LocalRouter.current
		val preferences = koinInject<ForkPreferences>()

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_trailer_preview)) },
			captionContent = { Text(stringResource(preferences[ForkPreferences.trailerPreview].nameRes)) },
			onClick = { router.push(TRAILER_PREVIEW_ROUTE) },
			modifier = Modifier.focusKey(TRAILER_PREVIEW_ROUTE)
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.libraryPreviewPane)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_library_preview)) },
			captionContent = { Text(stringResource(R.string.fork_library_preview_description)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_library_preview")
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.pauseOverlayEnabled)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_pause_overlay)) },
			captionContent = { Text(stringResource(R.string.fork_pause_overlay_desc)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_pause_overlay_enabled")
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.watchNextKids)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_watch_next_kids)) },
			captionContent = { Text(stringResource(R.string.fork_watch_next_kids_desc)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_watch_next_kids")
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.movieEndCountdown)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_movie_end_countdown)) },
			captionContent = { Text(stringResource(R.string.fork_movie_end_countdown_desc)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_movie_end_countdown")
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.libraryFilterGrid)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_library_filter_grid)) },
			captionContent = { Text(stringResource(R.string.fork_library_filter_grid_desc)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_library_filter_grid")
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.becauseYouWatchedRow)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_because_you_watched_row)) },
			captionContent = { Text(stringResource(R.string.fork_because_you_watched_row_description)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_because_you_watched_row")
		)
	}

	item {
		var enabled by rememberPreference(koinInject<ForkPreferences>(), ForkPreferences.favoritesRow)

		ListButton(
			headingContent = { Text(stringResource(R.string.fork_favorites_row)) },
			captionContent = { Text(stringResource(R.string.fork_favorites_row_description)) },
			trailingContent = { Checkbox(checked = enabled) },
			onClick = { enabled = !enabled },
			modifier = Modifier.focusKey("fork_favorites_row")
		)
	}

	item {
		val router = LocalRouter.current
		ListButton(
			headingContent = { Text(stringResource(R.string.fork_kids_mode)) },
			captionContent = { Text(stringResource(R.string.fork_kids_mode_description)) },
			onClick = { router.push(KIDS_MODE_ROUTE) },
			modifier = Modifier.focusKey(KIDS_MODE_ROUTE),
		)
	}
}

@Composable
fun SettingsTrailerPreviewScreen() {
	val router = LocalRouter.current
	val preferences = koinInject<ForkPreferences>()
	val current = preferences[ForkPreferences.trailerPreview]

	SettingsColumn {
		item {
			ListSection(
				overlineContent = { Text(stringResource(R.string.pref_customization).uppercase()) },
				headingContent = { Text(stringResource(R.string.fork_trailer_preview)) },
				captionContent = { Text(stringResource(R.string.fork_trailer_preview_description)) },
			)
		}

		items(TrailerPreviewMode.entries) { entry ->
			ListButton(
				headingContent = { Text(stringResource(entry.nameRes)) },
				trailingContent = { RadioButton(checked = current == entry) },
				onClick = {
					preferences[ForkPreferences.trailerPreview] = entry
					// Outlives this screen, which closes before the server answers
					ProcessLifecycleOwner.get().lifecycleScope.launch { preferences.commit() }
					router.back()
				},
				modifier = Modifier.focusKey("trailer_preview_${entry.name}", initialFocus = current == entry)
			)
		}
	}
}
