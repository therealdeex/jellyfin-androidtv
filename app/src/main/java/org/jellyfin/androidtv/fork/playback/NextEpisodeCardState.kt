package org.jellyfin.androidtv.fork.playback

import android.view.KeyEvent

sealed interface NextEpisodeKeyResult {
	data object Ignored : NextEpisodeKeyResult
	data object Consumed : NextEpisodeKeyResult
	data object PlayNext : NextEpisodeKeyResult
}

data class NextEpisodeCardUi(
	val visible: Boolean = false,
	val title: String = "",
	val subtitle: String = "",
	val imageUrl: String? = null,
	val blurHash: String? = null,
	val focusedButton: Int = -1,
)

const val NEXT_EPISODE_PLAY_BUTTON = 0
const val NEXT_EPISODE_DISMISS_BUTTON = 1
const val NEXT_EPISODE_FALLBACK_MS = 30_000L
private const val NEXT_EPISODE_MIN_POS_MS = 1_000L

/**
 * Pure decision for showing the in-player next-episode card. Movies and Live TV never get it, and
 * dismissing hides it until the next item starts. A credits (outro) segment wins over the last-30s rule;
 * if credits are auto-skipped the existing skip action already jumps to Next Up.
 */
fun shouldShowNextEpisodeCard(
	isEpisode: Boolean,
	isLiveTv: Boolean,
	positionMs: Long,
	durationMs: Long,
	outroStartMs: Long?,
	autoSkipOutro: Boolean,
	hasNext: Boolean,
	dismissed: Boolean,
	uiEnabled: Boolean,
): Boolean {
	if (!uiEnabled || !isEpisode || isLiveTv || !hasNext || dismissed) return false
	if (durationMs > 0 && positionMs >= durationMs) return false

	return if (outroStartMs != null) {
		positionMs >= outroStartMs
	} else if (autoSkipOutro) {
		false
	} else {
		durationMs > 0 && positionMs >= (durationMs - NEXT_EPISODE_FALLBACK_MS).coerceAtLeast(NEXT_EPISODE_MIN_POS_MS)
	}
}

/**
 * State machine behind [NextEpisodeCardView]. No Android view focus is taken from the player: remote
 * keys are routed here from `CustomPlaybackOverlayFragment` and [focusedButton] drives the highlight.
 */
class NextEpisodeCardController {
	var currentItemId: java.util.UUID? = null
		private set
	var visible: Boolean = false
		private set
	var focusedButton: Int = -1
		private set
	var outroStartMs: Long? = null
		private set
	var autoSkipOutro: Boolean = false
		private set
	var nextAvailable: Boolean = false
		private set

	var onChange: (() -> Unit)? = null

	private var isEpisode = false
	private var isLiveTv = false
	private var positionMs = 0L
	private var durationMs = 0L
	private var dismissed = false
	private var uiEnabled = true

	fun startItem(itemId: java.util.UUID, episode: Boolean, liveTv: Boolean) {
		if (currentItemId == itemId) return
		currentItemId = itemId
		isEpisode = episode
		isLiveTv = liveTv
		dismissed = false
		outroStartMs = null
		autoSkipOutro = false
		nextAvailable = false
		focusedButton = -1
		visible = false
		notifyChanged()
	}

	fun setCredits(outroStartMs: Long?, autoSkipOutro: Boolean) {
		this.outroStartMs = outroStartMs
		this.autoSkipOutro = autoSkipOutro
		updateVisibility()
	}

	fun setNextAvailable(available: Boolean) {
		nextAvailable = available
		updateVisibility()
	}

	fun onPosition(positionMs: Long, durationMs: Long, uiEnabled: Boolean) {
		this.positionMs = positionMs
		this.durationMs = durationMs
		this.uiEnabled = uiEnabled
		updateVisibility()
	}

	/** Hides the card for the rest of this item (or while starting playback of the next one). */
	fun dismissForCurrentItem() {
		dismissed = true
		focusedButton = -1
		visible = false
		notifyChanged()
	}

	fun onKey(keyCode: Int, action: Int = KeyEvent.ACTION_DOWN): NextEpisodeKeyResult {
		if (action != KeyEvent.ACTION_DOWN || !visible) return NextEpisodeKeyResult.Ignored

		when (keyCode) {
			KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> {
				dismissForCurrentItem()
				return NextEpisodeKeyResult.Consumed
			}

			KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
				focusedButton = when {
					focusedButton == -1 -> NEXT_EPISODE_PLAY_BUTTON
					keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> NEXT_EPISODE_PLAY_BUTTON
					else -> NEXT_EPISODE_DISMISS_BUTTON
				}
				notifyChanged()
				return NextEpisodeKeyResult.Consumed
			}

			KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
				if (focusedButton == -1) {
					focusedButton = NEXT_EPISODE_PLAY_BUTTON
					notifyChanged()
					return NextEpisodeKeyResult.Consumed
				}
				// Already focused: let the key pass so player controls can open
				focusedButton = -1
				notifyChanged()
				return NextEpisodeKeyResult.Ignored
			}

			KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
				return when (focusedButton) {
					NEXT_EPISODE_PLAY_BUTTON -> NextEpisodeKeyResult.PlayNext
					NEXT_EPISODE_DISMISS_BUTTON -> {
						dismissForCurrentItem()
						NextEpisodeKeyResult.Consumed
					}

					else -> NextEpisodeKeyResult.Ignored
				}
			}
		}
		return NextEpisodeKeyResult.Ignored
	}

	private fun updateVisibility() {
		val next = shouldShowNextEpisodeCard(
			isEpisode = isEpisode,
			isLiveTv = isLiveTv,
			positionMs = positionMs,
			durationMs = durationMs,
			outroStartMs = outroStartMs,
			autoSkipOutro = autoSkipOutro,
			hasNext = nextAvailable,
			dismissed = dismissed,
			uiEnabled = uiEnabled,
		)
		val focus = if (next) focusedButton else -1
		if (visible != next || focusedButton != focus) {
			visible = next
			focusedButton = focus
			notifyChanged()
		}
	}

	private fun notifyChanged() {
		onChange?.invoke()
	}
}

/**
 * Routes activity-level key events (from `MainActivity.dispatchKeyEvent`) to the active next-episode
 * session. Needed because `PlaybackSupportFragment`'s key intercept listener is only wired to its
 * `VerticalGridView` and misses keys when focus is on the player `SeekBar` or video surface.
 */
object NextEpisodeCardKeyRouter {
	@Volatile
	private var owner: Any? = null

	@Volatile
	private var handler: ((android.view.KeyEvent) -> Boolean)? = null

	fun register(owner: Any, handler: (android.view.KeyEvent) -> Boolean) {
		this.owner = owner
		this.handler = handler
	}

	fun clear(owner: Any) {
		if (this.owner === owner) {
			this.owner = null
			this.handler = null
		}
	}

	fun dispatch(event: android.view.KeyEvent): Boolean = handler?.invoke(event) ?: false
}
