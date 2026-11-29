package org.jellyfin.androidtv.fork.trailer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.jellyfin.androidtv.BuildConfig
import timber.log.Timber

/** Main-thread, process-wide owner. An owner token prevents a recycled card from stopping its successor. */
object TrailerPreviewController {
	const val TRAILER_PREVIEWS_ENABLED = true
	private const val MIN_PLAYER_SIZE_DP = 200
	private const val WATCHDOG_MS = 12_000L

	// YT.PlayerState
	private const val STATE_ENDED = 0
	private const val STATE_PLAYING = 1
	private const val STATE_BUFFERING = 3
	private val main = Handler(Looper.getMainLooper())
	private val failed = mutableSetOf<String>()
	private var disabled = false
	private var generation = 0L
	private var active: Attempt? = null

	fun eligible(context: Context, id: String): Boolean = TRAILER_PREVIEWS_ENABLED && !disabled && id !in failed &&
		!(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice

	fun stop(owner: Any) {
		if (active?.owner === owner) destroyActive()
	}

	// Providers can throw different RuntimeException subclasses during construction or initialization.
	@Suppress("TooGenericExceptionCaught")
	@SuppressLint("SetJavaScriptEnabled")
	fun start(owner: Any, container: FrameLayout, id: String, playing: (Boolean) -> Unit) {
		destroyActive()
		if (!eligible(container.context, id) || !Regex("[A-Za-z0-9_-]{11}").matches(id)) return
		val minimumSize = MIN_PLAYER_SIZE_DP * container.resources.displayMetrics.density
		if (container.width < minimumSize || container.height < minimumSize) return
		val token = ++generation
		try {
			val web = WebView(container.context)
			val attempt = Attempt(owner, id, web, playing, token)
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
							disabled = true
							fail(token, "renderer gone")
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
			main.postDelayed(attempt.watchdog, WATCHDOG_MS)
			val origin = "https://${BuildConfig.APPLICATION_ID}/"
			web.loadDataWithBaseURL(origin, playerHtml(id, origin), "text/html", "utf-8", null)
		} catch (error: RuntimeException) {
			disabled = true
			failed += id
			Timber.w(error, "Trailer preview WebView unavailable")
			destroyActive()
		}
	}

	private fun fail(token: Long, reason: String) {
		if (token != generation) return
		active?.let { failed += it.id; Timber.w("Trailer preview %s failed: %s", it.id, reason) }
		destroyActive()
	}

	private fun destroyActive() {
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
	}

	private class PlayerEvents(private val token: Long) {
		@JavascriptInterface
		fun onState(state: Int) {
			main.post {
				if (token == generation) {
					// Uncover the player once it buffers, so it is never hidden while it plays
					when (state) {
						STATE_BUFFERING -> active?.playing?.invoke(true)
						STATE_PLAYING -> active?.let { main.removeCallbacks(it.watchdog); it.playing(true) }
						STATE_ENDED -> destroyActive()
					}
				}
			}
		}

		@JavascriptInterface
		fun onError(code: Int) { main.post { fail(token, "YouTube error $code") } }
	}

	@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION") // Still delivered on older TV devices.
	private class Attempt(
		val owner: Any,
		val id: String,
		val web: WebView,
		val playing: (Boolean) -> Unit,
		token: Long,
	) : ComponentCallbacks2 {
		val watchdog = Runnable { fail(token, "PLAYING timeout") }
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
