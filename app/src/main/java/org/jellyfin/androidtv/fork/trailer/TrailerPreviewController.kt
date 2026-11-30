package org.jellyfin.androidtv.fork.trailer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jellyfin.androidtv.BuildConfig
import timber.log.Timber
import kotlin.coroutines.resume

/** How a preview attempt ended. */
enum class PreviewOutcome {
	/** Played to the end, or was stopped. Nothing to retry. */
	DONE,

	/** This video can never play here (removed, private, embedding disabled). Try another one. */
	UNAVAILABLE,

	/** Might play if tried again (network, startup timeout, renderer crash). */
	RETRY,
}

/** Main-thread, process-wide owner. An owner token prevents a recycled card from stopping its successor. */
object TrailerPreviewController {
	const val TRAILER_PREVIEWS_ENABLED = true
	private const val MIN_PLAYER_SIZE_DP = 200
	private const val WATCHDOG_MS = 12_000L
	private const val RENDERER_COOLDOWN_MS = 60_000L

	// YT.PlayerState
	private const val STATE_ENDED = 0
	private const val STATE_PLAYING = 1
	private val main = Handler(Looper.getMainLooper())
	private val unavailable = mutableSetOf<String>()
	private var disabled = false
	private var cooldownUntil = 0L
	private var generation = 0L
	private var active: Attempt? = null

	fun eligible(context: Context, id: String): Boolean = TRAILER_PREVIEWS_ENABLED && !disabled && id !in unavailable &&
		SystemClock.elapsedRealtime() >= cooldownUntil &&
		!(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice

	/** Plays [id] in [container] and suspends until the attempt ends. Callers stop it with [stop] when cancelled. */
	suspend fun play(owner: Any, container: FrameLayout, id: String, playing: (Boolean) -> Unit): PreviewOutcome =
		suspendCancellableCoroutine { continuation ->
			start(owner, container, id, playing) { if (continuation.isActive) continuation.resume(it) }
		}

	fun stop(owner: Any) {
		if (active?.owner === owner) destroyActive()
	}

	// Providers can throw different RuntimeException subclasses during construction or initialization.
	@Suppress("TooGenericExceptionCaught")
	@SuppressLint("SetJavaScriptEnabled")
	private fun start(owner: Any, container: FrameLayout, id: String, playing: (Boolean) -> Unit, done: (PreviewOutcome) -> Unit) {
		destroyActive()
		if (!Regex("[A-Za-z0-9_-]{11}").matches(id)) return done(PreviewOutcome.UNAVAILABLE)
		if (!eligible(container.context, id)) return done(PreviewOutcome.DONE)
		val minimumSize = MIN_PLAYER_SIZE_DP * container.resources.displayMetrics.density
		if (container.width < minimumSize || container.height < minimumSize) return done(PreviewOutcome.DONE)
		val token = ++generation
		try {
			val web = WebView(container.context)
			val attempt = Attempt(owner, id, web, playing, done, token)
			active = attempt
			web.apply {
				isFocusable = false
				isFocusableInTouchMode = false
				setBackgroundColor(android.graphics.Color.TRANSPARENT)
				settings.apply {
					javaScriptEnabled = true
					domStorageEnabled = true
					mediaPlaybackRequiresUserGesture = false
					allowFileAccess = false
					allowContentAccess = false
				}
				webViewClient = object : WebViewClient() {
					override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame
					@Suppress("OVERRIDE_DEPRECATION") // API 23 has no request overload.
					override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
					override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
						if (generation == token) {
							// Often memory pressure. Pause previews for a while rather than for the whole session.
							cooldownUntil = SystemClock.elapsedRealtime() + RENDERER_COOLDOWN_MS
							fail(token, "renderer gone", permanent = false)
						}
						return true
					}
				}
				addJavascriptInterface(PlayerEvents(token), "PreviewEvents")
				// Some WebViews (Fire TV) play video in a SurfaceView behind the window and rely on the page to
				// punch a hole, which our card's background covers. Put it above the window instead: the player
				// area is inset and nothing else draws over it.
				setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
					override fun onChildViewAdded(parent: View, child: View) {
						if (child is SurfaceView) child.setZOrderOnTop(true)
					}

					override fun onChildViewRemoved(parent: View, child: View) = Unit
				})
			}
			container.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
			web.context.applicationContext.registerComponentCallbacks(attempt)
			// Uncover the player before it is asked to play, it must never play hidden
			playing(true)
			main.postDelayed(attempt.watchdog, WATCHDOG_MS)
			val origin = "https://${BuildConfig.APPLICATION_ID}/"
			web.loadDataWithBaseURL(origin, playerHtml(id, origin), "text/html", "utf-8", null)
		} catch (error: RuntimeException) {
			// No usable WebView on this device
			disabled = true
			Timber.w(error, "Trailer preview WebView unavailable")
			if (active == null) done(PreviewOutcome.DONE) else destroyActive()
		}
	}

	private fun fail(token: Long, reason: String, permanent: Boolean) {
		if (token != generation) return
		val attempt = active ?: return
		if (permanent) unavailable += attempt.id
		Timber.w("Trailer preview %s failed: %s", attempt.id, reason)
		destroyActive(if (permanent) PreviewOutcome.UNAVAILABLE else PreviewOutcome.RETRY)
	}

	private fun destroyActive(outcome: PreviewOutcome = PreviewOutcome.DONE) {
		++generation
		val attempt = active ?: return
		active = null
		main.removeCallbacks(attempt.watchdog)
		attempt.web.context.applicationContext.unregisterComponentCallbacks(attempt)
		attempt.playing(false)
		attempt.web.apply {
			stopLoading()
			(parent as? ViewGroup)?.removeView(this)
			removeJavascriptInterface("PreviewEvents")
			destroy()
		}
		attempt.done(outcome)
	}

	private class PlayerEvents(private val token: Long) {
		@JavascriptInterface
		fun onState(state: Int) {
			main.post {
				if (token == generation) {
					when (state) {
						STATE_PLAYING -> active?.let { main.removeCallbacks(it.watchdog) }
						STATE_ENDED -> destroyActive()
					}
				}
			}
		}

		@JavascriptInterface
		fun onError(code: Int) { main.post { fail(token, "YouTube error $code", YouTubeTrailerId.isPermanentError(code)) } }
	}

	@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION") // Still delivered on older TV devices.
	private class Attempt(
		val owner: Any,
		val id: String,
		val web: WebView,
		val playing: (Boolean) -> Unit,
		val done: (PreviewOutcome) -> Unit,
		token: Long,
	) : ComponentCallbacks2 {
		val watchdog = Runnable { fail(token, "PLAYING timeout", permanent = false) }
		override fun onConfigurationChanged(newConfig: Configuration) = Unit
		override fun onLowMemory() = stop(owner)
		override fun onTrimMemory(level: Int) {
			if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) stop(owner)
		}
	}

	private fun playerHtml(id: String, origin: String) = """
		<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
		<style>html,body,#player{margin:0;width:100%;height:100%;overflow:hidden;background:transparent}</style>
		</head><body><div id="player"></div><script src="https://www.youtube.com/iframe_api"></script><script>
		function onYouTubeIframeAPIReady(){new YT.Player('player',{
		 host:'https://www.youtube-nocookie.com',videoId:'$id',width:'100%',height:'100%',
		 playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,rel:0,playsinline:1,
		 origin:'$origin',widget_referrer:'$origin'},events:{
		 onReady:function(e){e.target.mute();e.target.playVideo();},
		 onStateChange:function(e){PreviewEvents.onState(e.data);},
		 onError:function(e){PreviewEvents.onError(e.data);}}});}
		</script></body></html>
	""".trimIndent()
}
