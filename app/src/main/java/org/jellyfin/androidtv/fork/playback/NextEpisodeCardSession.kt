package org.jellyfin.androidtv.fork.playback

import android.content.Context
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentImages
import org.jellyfin.androidtv.util.sdk.start
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaSegmentType
import timber.log.Timber

/**
 * Loads the next episode and the outro (credits) segment for the episode that just started and drives
 * [controller]. Starting playback of the next item stays inside the player via `PlaybackController.next()`,
 * so the existing end-of-file Next Up flow is untouched.
 */
class NextEpisodeCardSession(
	private val context: Context,
	private val scope: CoroutineScope,
	private val api: ApiClient,
	private val segmentRepository: MediaSegmentRepository,
) {
	val controller = NextEpisodeCardController()
	var onUiChanged: ((NextEpisodeCardUi) -> Unit)? = null

	/** Supplies the current playback controller for in-place next(), injected by the fragment. */
	var playbackControllerProvider: (() -> PlaybackController?)? = null

	/** True when the leanback player controls / guide / popup are covering the video. */
	var controlsVisibleProvider: (() -> Boolean)? = null

	private var job: Job? = null
	private var currentItem: BaseItemDto? = null
	private var nextItem: BaseItemDto? = null
	private var thumbnailUrl: String? = null
	private var cardConsumedDown = false

	init {
		controller.onChange = { emit() }
		NextEpisodeCardKeyRouter.register(this) { event -> handleRemoteKey(event.keyCode, event.action, event.repeatCount) }
	}

	fun onItemStarted(item: BaseItemDto, isLiveTv: Boolean, queuedNext: BaseItemDto?) {
		currentItem = item
		nextItem = null
		thumbnailUrl = null
		controller.startItem(item.id, episode = item.type == BaseItemKind.EPISODE, liveTv = isLiveTv)
		emit()

		job?.cancel()
		if (item.type != BaseItemKind.EPISODE || isLiveTv) return

		job = scope.launch {
			coroutineScope {
				val nextDeferred = async {
					queuedNext ?: loadNextEpisode(item)
				}
				val creditsDeferred = async {
					runCatching { segmentRepository.getSegmentsForItem(item) }.getOrElse {
						Timber.w(it, "Unable to load media segments for next-episode card")
						emptyList()
					}
				}

				val segments = creditsDeferred.await()
				val outro = segments.firstOrNull { it.type == MediaSegmentType.OUTRO }
				val autoSkip = outro != null && segmentRepository.getMediaSegmentAction(outro) == MediaSegmentAction.SKIP
				controller.setCredits(outro?.start?.inWholeMilliseconds, autoSkipOutro = autoSkip)

				val resolved = nextDeferred.await()
				if (controller.currentItemId == item.id) {
					nextItem = resolved
					thumbnailUrl = resolved?.let { thumbUrl(it) }
					controller.setNextAvailable(resolved != null)
				}
			}
		}
	}

	fun onPosition(positionMs: Long, durationMs: Long, uiEnabled: Boolean) {
		controller.onPosition(positionMs, durationMs, uiEnabled)
	}

	fun handleKey(keyCode: Int, action: Int): NextEpisodeKeyResult = controller.onKey(keyCode, action)

	fun dismiss() {
		controller.dismissForCurrentItem()
	}

	/** Starts the queued or fetched next episode in place. Returns false when there is none. */
	fun playNext(playbackController: PlaybackController?): Boolean {
		val next = nextItem ?: return false
		if (playbackController == null) return false

		controller.dismissForCurrentItem()
		nextItem = null
		playbackController.ensureNextItem(next)
		playbackController.next()
		return true
	}

	/**
	 * Handles remote keys before the focused view (SeekBar etc.) or back dispatcher consumes them.
	 * Returns true only when the card consumed the key.
	 */
	fun handleRemoteKey(keyCode: Int, action: Int, repeatCount: Int = 0): Boolean {
		if (action == KeyEvent.ACTION_UP) {
			val consumed = cardConsumedDown
			cardConsumedDown = false
			return consumed
		}
		if (action != KeyEvent.ACTION_DOWN) return false
		if (controlsVisibleProvider?.invoke() == true || !controller.visible) return false

		if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
			// Never let a held OK repeat play next multiple times or leak to the player
			cardConsumedDown = true
			if (repeatCount > 0) return true
		}

		return when (controller.onKey(keyCode, action)) {
			NextEpisodeKeyResult.PlayNext -> playNext(playbackControllerProvider?.invoke())
			NextEpisodeKeyResult.Consumed -> true
			NextEpisodeKeyResult.Ignored -> {
				cardConsumedDown = false
				false
			}
		}.also { handled -> if (handled) cardConsumedDown = true }
	}

	fun close() {
		job?.cancel()
		NextEpisodeCardKeyRouter.clear(this)
		onUiChanged = null
	}

	private fun emit() {
		val next = nextItem
		val season = next?.parentIndexNumber
		val episode = next?.indexNumber
		val subtitle = if (season != null && episode != null) {
			context.getString(R.string.fork_episode_season_episode, season, episode)
		} else {
			next?.seriesName.orEmpty()
		}

		onUiChanged?.invoke(
			NextEpisodeCardUi(
				visible = controller.visible,
				title = next?.name.orEmpty(),
				subtitle = subtitle,
				imageUrl = thumbnailUrl,
				blurHash = next?.let {
					(it.itemImages[ImageType.THUMB] ?: it.parentImages[ImageType.THUMB] ?: it.itemImages[ImageType.PRIMARY])?.blurHash
				},
				focusedButton = controller.focusedButton,
			)
		)
	}

	private fun thumbUrl(item: BaseItemDto): String? {
		val image = item.itemImages[ImageType.THUMB] ?: item.parentImages[ImageType.THUMB] ?: item.itemImages[ImageType.PRIMARY]
		return image?.getUrl(api, maxWidth = THUMB_WIDTH)
	}

	private suspend fun loadNextEpisode(item: BaseItemDto): BaseItemDto? {
		val seriesId = item.seriesId ?: return null
		return runCatching {
			withContext(Dispatchers.IO) {
				api.tvShowsApi.getEpisodes(
					seriesId = seriesId,
					startItemId = item.id,
					isMissing = false,
					limit = NEXT_EPISODE_LOOKUP_LIMIT,
					fields = ItemRepository.itemFields,
				).content.items.firstOrNull { it.id != item.id }
			}
		}.onFailure { Timber.w(it, "Unable to look up next episode") }.getOrNull()
	}

	private companion object {
		const val THUMB_WIDTH = 480
		const val NEXT_EPISODE_LOOKUP_LIMIT = 5
	}
}
