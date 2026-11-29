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
}

fun BaseItemDto.firstYouTubeTrailerId(): String? = remoteTrailers.orEmpty()
	.firstNotNullOfOrNull { it.url?.let(YouTubeTrailerId::parse) }
