package org.jellyfin.androidtv.fork.trailer

import org.jellyfin.sdk.model.api.BaseItemDto
import java.net.URI
import java.net.URISyntaxException

/** Accept only known YouTube URL forms, never arbitrary hosts or HTML supplied by the server. */
object YouTubeTrailerId {
	private val idPattern = Regex("[A-Za-z0-9_-]{11}")
	private val hosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
		"youtube-nocookie.com", "www.youtube-nocookie.com")

	fun parse(url: String): String? = try {
		val uri = URI(url)
		val host = uri.host?.lowercase()
		val parameters = uri.rawQuery.orEmpty().split('&').map { it.split('=', limit = 2) }
		fun parameter(vararg names: String) = parameters.firstOrNull { it.size == 2 && it[0] in names }?.get(1)
		val segments = uri.path.orEmpty().trim('/').split('/')
		val candidate = when {
			uri.scheme == "plugin" && host == "plugin.video.youtube" -> parameter("videoid", "video_id")
			!isWebUrl(uri) -> null
			host == "youtu.be" && segments.size == 1 -> segments[0]
			host !in hosts -> null
			uri.path == "/watch" -> parameter("v")
			segments.size == 2 && segments[0] in setOf("embed", "shorts", "v") -> segments[1]
			else -> null
		}
		candidate?.takeIf { idPattern.matches(it) }
	} catch (_: URISyntaxException) {
		null
	}
	private fun isWebUrl(uri: URI) = uri.scheme in setOf("https", "http") && uri.userInfo == null

	// IFrame player errors that won't go away
	private const val ERROR_INVALID_ID = 2
	private const val ERROR_NOT_FOUND = 100
	private const val ERROR_EMBED_DISABLED = 101
	private const val ERROR_EMBED_DISABLED_ALT = 150
	private val permanentErrors = setOf(ERROR_INVALID_ID, ERROR_NOT_FOUND, ERROR_EMBED_DISABLED, ERROR_EMBED_DISABLED_ALT)

	fun isPermanentError(code: Int) = code in permanentErrors
}

/** Every valid YouTube trailer, in server order, so a blocked one can fall back to the next. */
fun BaseItemDto.youTubeTrailerIds(): List<String> = remoteTrailers.orEmpty()
	.mapNotNull { it.url?.let(YouTubeTrailerId::parse) }
	.distinct()
