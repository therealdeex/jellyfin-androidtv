package org.jellyfin.androidtv.fork.stage

import android.content.Context
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.ImageType
import org.jellyfin.androidtv.constant.PosterSize
import org.jellyfin.androidtv.fork.preference.ForkPreferences
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.CollectionType
import org.koin.java.KoinJavaComponent.get

/** The library grid next to the stage, for BrowseGridFragment. */
object LibraryPane {
	private val collectionTypes = setOf(CollectionType.MOVIES, CollectionType.TVSHOWS, CollectionType.BOXSETS)

	@JvmStatic
	fun isEnabled(folder: BaseItemDto) = folder.collectionType in collectionTypes &&
		get<ForkPreferences>(ForkPreferences::class.java)[ForkPreferences.libraryPreviewPane]

	/** Width of the grid in dp. */
	@JvmStatic
	fun gridWidth(context: Context) = context.resources.run { getDimension(R.dimen.fork_grid_width) / displayMetrics.density }.toInt()

	/** Height of the grid in dp. */
	@JvmStatic
	fun gridHeight(context: Context) = context.resources
		.run { (displayMetrics.heightPixels - getDimension(R.dimen.fork_grid_top)) / displayMetrics.density }.toInt()

	@JvmStatic
	@Suppress("MagicNumber")
	fun columns(posterSize: PosterSize, imageType: ImageType): Int {
		val posters = when (posterSize) {
			PosterSize.SMALLEST -> 7
			PosterSize.SMALL -> 6
			PosterSize.MED -> 5
			PosterSize.LARGE -> 4
			PosterSize.X_LARGE -> 3
		}
		return when (imageType) {
			ImageType.POSTER -> posters
			else -> (posters + 1) / 2
		}
	}
}
