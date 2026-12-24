package org.jellyfin.androidtv.fork.trailer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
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
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jellyfin.androidtv.BuildConfig
import timber.log.Timber
import kotlin.coroutines.resume

/**
 * Plays a trailer with the official YouTube IFrame player in a WebView. Nothing may be drawn over its [view], and
 * it needs at least 200×200 dp.
 *
 * Creating it throws a RuntimeException on devices without a usable WebView.
 */
@SuppressLint("SetJavaScriptEnabled")
class YouTubeTrailerPlayer(
	context: Context,
	private val videoId: String,
	private val sound: Boolean,
) : TrailerPlayer {
	private val main = Handler(Looper.getMainLooper())
	private var released = false
	private var onStarted: (() -> Unit)? = null
	private var onFinished: ((PreviewOutcome) -> Unit)? = null
	private val watchdog = Runnable {
		Timber.w("YouTube trailer %s took too long to start", videoId)
		onFinished?.invoke(PreviewOutcome.RETRY)
	}

	override val view: WebView = WebView(context).apply {
		isFocusable = false
		isFocusableInTouchMode = false
		setBackgroundColor(Color.TRANSPARENT)
		// The page is a black box until the player is ready. It must be visible before it plays though.
		alpha = 0f
		settings.apply {
			javaScriptEnabled = true
			domStorageEnabled = true
			mediaPlaybackRequiresUserGesture = false
			allowFileAccess = false
			allowContentAccess = false
		}
		webViewClient = Client()
		addJavascriptInterface(PlayerEvents(), EVENTS)
		// Some WebViews (Fire TV) play video in a SurfaceView behind the window and rely on the page to punch a
		// hole, which what we draw below covers. Put it above the window instead, nothing else draws over it.
		setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
			override fun onChildViewAdded(parent: View, child: View) {
				if (child is SurfaceView) child.setZOrderOnTop(true)
			}

			override fun onChildViewRemoved(parent: View, child: View) = Unit
		})
	}

	override suspend fun play(onStarted: () -> Unit): PreviewOutcome = suspendCancellableCoroutine { continuation ->
		this.onStarted = onStarted
		onFinished = { outcome ->
			main.removeCallbacks(watchdog)
			if (continuation.isActive) continuation.resume(outcome)
		}
		main.postDelayed(watchdog, START_TIMEOUT_MS)
		val origin = "https://${BuildConfig.APPLICATION_ID}/"
		view.loadDataWithBaseURL(origin, youTubePlayerHtml(videoId, origin, sound), "text/html", "utf-8", null)
	}

	override fun togglePause() = view.evaluateJavascript("togglePause()", null)

	override fun release() {
		released = true
		main.removeCallbacks(watchdog)
		onStarted = null
		onFinished = null
		view.stopLoading()
		view.removeJavascriptInterface(EVENTS)
		view.destroy()
	}

	private inner class Client : WebViewClient() {
		override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame

		@Deprecated("API 23 has no request overload", ReplaceWith("true"))
		override fun shouldOverrideUrlLoading(view: WebView, url: String) = true

		override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
			// Often memory pressure
			Timber.w("YouTube trailer %s lost its renderer", videoId)
			onFinished?.invoke(PreviewOutcome.RETRY)
			return true
		}
	}

	/** Called from a WebView thread. */
	private inner class PlayerEvents {
		@JavascriptInterface
		fun onReady() = post { view.alpha = 1f }

		@JavascriptInterface
		fun onState(state: Int) = post {
			view.alpha = 1f
			when (state) {
				STATE_PLAYING -> {
					main.removeCallbacks(watchdog)
					onStarted?.invoke()
					onStarted = null
				}

				STATE_ENDED -> onFinished?.invoke(PreviewOutcome.DONE)
			}
		}

		@JavascriptInterface
		fun onError(code: Int) = post {
			Timber.w("YouTube trailer %s failed: %s", videoId, code)
			onFinished?.invoke(if (YouTubeTrailerId.isPermanentError(code)) PreviewOutcome.UNAVAILABLE else PreviewOutcome.RETRY)
		}

		private fun post(action: () -> Unit) {
			main.post { if (!released) action() }
		}
	}

	private companion object {
		private const val EVENTS = "PreviewEvents"
		private const val START_TIMEOUT_MS = 12_000L

		// YT.PlayerState
		private const val STATE_ENDED = 0
		private const val STATE_PLAYING = 1
	}
}

/**
 * Starts muted, which always may autoplay, and fades the sound in once the video runs.
 */
internal fun youTubePlayerHtml(videoId: String, origin: String, sound: Boolean) = """
	<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
	<style>html,body,#player{margin:0;width:100%;height:100%;overflow:hidden;background:transparent}</style>
	</head><body><div id="player"></div><script src="https://www.youtube.com/iframe_api"></script><script>
	var player,sound=$sound,audible=false;
	function fadeIn(){if(!sound||audible)return;audible=true;var v=0;player.setVolume(0);player.unMute();
	 var t=setInterval(function(){v=Math.min(100,v+8);player.setVolume(v);if(v>=100)clearInterval(t);},100);}
	function togglePause(){if(player.getPlayerState()==1)player.pauseVideo();else player.playVideo();}
	function onYouTubeIframeAPIReady(){player=new YT.Player('player',{
	 host:'https://www.youtube-nocookie.com',videoId:'$videoId',width:'100%',height:'100%',
	 playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,rel:0,playsinline:1,
	 origin:'$origin',widget_referrer:'$origin'},events:{
	 onReady:function(e){PreviewEvents.onReady();e.target.mute();e.target.playVideo();},
	 onStateChange:function(e){PreviewEvents.onState(e.data);if(e.data==1)fadeIn();},
	 onError:function(e){PreviewEvents.onError(e.data);}}});}
	</script></body></html>
""".trimIndent()
