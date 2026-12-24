package org.jellyfin.androidtv.fork.trailer

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import timber.log.Timber
import java.util.UUID
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

sealed interface TrailerSource {
	/** A trailer file on the Jellyfin server, played by ExoPlayer. */
	data class Local(val itemId: UUID, val mediaSourceId: String?) : TrailerSource

	/** Played by the official YouTube IFrame player. */
	data class YouTube(val videoId: String) : TrailerSource
}

/**
 * Finds the trailers of a title: files on the server first because they start fast and have no ads, then YouTube.
 *
 * Only ids are remembered. Browse requests don't ask for trailer fields, so nothing is looked up until a title
 * keeps the focus.
 */
class TrailerRepository(
	private val api: ApiClient,
	private val clock: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) {
	private val cache = LruCache<UUID, List<TrailerSource>>(CACHE_SIZE)
	private val unavailable = mutableMapOf<TrailerSource, ComparableTimeMark>()

	fun supports(item: BaseItemDto) = item.type == BaseItemKind.MOVIE || item.type == BaseItemKind.SERIES

	/** The trailers to try in order, empty when there are none or they could not be loaded. */
	suspend fun find(itemId: UUID): List<TrailerSource> {
		val sources = cache.get(itemId) ?: load(itemId)?.also { cache.put(itemId, it) }
		return sources.orEmpty().filter(::isAvailable)
	}

	/**
	 * Don't offer [source] for a while. Not forever: when YouTube limits a device, it refuses videos with the same
	 * error as those that really can't be embedded, and allows them again a few minutes later.
	 */
	fun markUnavailable(source: TrailerSource) {
		unavailable[source] = clock.markNow() + UNAVAILABLE_TIME
	}

	internal fun isAvailable(source: TrailerSource) = unavailable[source]?.hasPassedNow() ?: true

	private suspend fun load(itemId: UUID): List<TrailerSource>? = try {
		withContext(Dispatchers.IO) {
			val item = api.itemsApi.getItems(
				ids = setOf(itemId),
				fields = setOf(ItemFields.REMOTE_TRAILERS, ItemFields.LOCAL_TRAILER_COUNT),
				enableImages = false,
				enableUserData = false,
				enableTotalRecordCount = false,
			).content.items.firstOrNull()

			val local = if ((item?.localTrailerCount ?: 0) > 0) api.userLibraryApi.getLocalTrailers(itemId).content else emptyList()
			trailerSources(local, item)
		}
	} catch (err: ApiClientException) {
		Timber.w(err, "Unable to load trailers")
		null
	}

	private companion object {
		private const val CACHE_SIZE = 200
		private val UNAVAILABLE_TIME = 10.minutes
	}
}

internal fun trailerSources(local: List<BaseItemDto>, item: BaseItemDto?): List<TrailerSource> =
	local.map { TrailerSource.Local(it.id, it.mediaSources?.firstOrNull()?.id) } +
		item?.youTubeTrailerIds().orEmpty().map(TrailerSource::YouTube)
