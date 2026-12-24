package org.jellyfin.androidtv.fork.playback

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/**
 * Orders similar titles for the post-movie screen: movies first, unwatched/unplayed titles ahead of
 * already-watched ones, preserving the server's relevance order inside each group.
 */
fun rankSimilarForMovieEnd(similar: List<BaseItemDto>, limit: Int = 10): List<BaseItemDto> {
	val movies = similar.filter { it.type == BaseItemKind.MOVIE }.ifEmpty { similar }
	val (unplayed, played) = movies.partition { it.userData?.played != true }
	return (unplayed + played).take(limit)
}
