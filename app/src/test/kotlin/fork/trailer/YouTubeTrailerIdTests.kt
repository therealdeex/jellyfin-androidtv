package org.jellyfin.androidtv.fork.trailer

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaUrl
import java.util.UUID

class YouTubeTrailerIdTests : FunSpec({
	val id = "aqz-KE_bpKQ"
	val other = "abcdefghijk"

	test("accepts every supported YouTube host and path") {
		val hosts = listOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
			"youtube-nocookie.com", "www.youtube-nocookie.com")
		hosts.forEach { host ->
			listOf("watch?v=$id", "watch?feature=share&v=$id&t=10", "embed/$id", "shorts/$id", "v/$id").forEach { path ->
				YouTubeTrailerId.parse("https://$host/$path") shouldBe id
			}
		}
		YouTubeTrailerId.parse("https://youtu.be/$id?si=share") shouldBe id
		YouTubeTrailerId.parse("https://WWW.YOUTUBE.COM/watch?v=$id") shouldBe id
		YouTubeTrailerId.parse("http://youtube.com/watch?v=$id") shouldBe id
	}

	test("accepts Kodi plugin videoid and video_id parameters in any order") {
		listOf("videoid", "video_id").forEach { key ->
			YouTubeTrailerId.parse("plugin://plugin.video.youtube/play/?action=play&$key=$id") shouldBe id
		}
	}

	test("rejects other providers, lookalike hosts, malformed URLs and invalid IDs") {
		listOf(
			"https://notyoutube.com/watch?v=$id", "https://youtube.com.evil.test/watch?v=$id",
			"https://evil.youtube.com/watch?v=$id", "https://vimeo.com/$id",
			"https://youtube.com@evil.test/watch?v=$id", "https://evil@youtube.com/watch?v=$id",
			"https://youtu.be/$id/extra", "https://youtube.com/watch?x=$id",
			"https://youtube.com/watch?v=short", "https://youtube.com/watch?v=${id}x",
			"https://youtube.com/embed/aqz.KE_bpKQ", "https://youtube.com/watch?v=%61qz-KE_bpKQ",
			"https://youtube.com/watch?v=<script>123", "javascript://youtube.com/watch?v=$id",
			"plugin://other.youtube/play/?videoid=$id", "not a URL", "", "//youtube.com/watch?v=$id",
		).forEach { YouTubeTrailerId.parse(it) shouldBe null }
	}

	test("lists every valid remote trailer once, in server order") {
		val item = BaseItemDto(type = BaseItemKind.MOVIE, id = UUID.randomUUID(), remoteTrailers = listOf(
			MediaUrl(url = null), MediaUrl(url = "https://vimeo.com/$id"),
			MediaUrl(url = "https://youtu.be/$id"), MediaUrl(url = "https://youtu.be/$other"),
			MediaUrl(url = "https://www.youtube.com/watch?v=$id"),
		))
		item.youTubeTrailerIds() shouldBe listOf(id, other)
		BaseItemDto(type = BaseItemKind.MOVIE, id = UUID.randomUUID()).youTubeTrailerIds() shouldBe emptyList()
	}

	test("only removed, private and embedding refused videos are not tried again at once") {
		listOf(2, 100, 101, 150).forEach { YouTubeTrailerId.isPermanentError(it) shouldBe true }
		listOf(5, 153, 0).forEach { YouTubeTrailerId.isPermanentError(it) shouldBe false }
	}
})
