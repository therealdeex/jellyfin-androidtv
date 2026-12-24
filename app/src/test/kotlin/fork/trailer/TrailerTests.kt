package org.jellyfin.androidtv.fork.trailer

import androidx.media3.common.PlaybackException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.mockk
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaUrl
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class TrailerTests : FunSpec({
	test("trailerSources() prefers files on the server to YouTube") {
		val file = BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.TRAILER)
		val movie = BaseItemDto(
			id = UUID.randomUUID(),
			type = BaseItemKind.MOVIE,
			remoteTrailers = listOf(MediaUrl(url = "https://youtu.be/aqz-KE_bpKQ")),
		)

		trailerSources(listOf(file), movie) shouldBe
			listOf(TrailerSource.Local(file.id, null), TrailerSource.YouTube("aqz-KE_bpKQ"))
		trailerSources(emptyList(), null) shouldBe emptyList()
	}

	test("a refused trailer is offered again after a while") {
		val clock = TestTimeSource()
		val repository = TrailerRepository(mockk(), clock)
		val source = TrailerSource.YouTube("aqz-KE_bpKQ")

		repository.isAvailable(source) shouldBe true
		repository.markUnavailable(source)
		clock += 9.minutes
		repository.isAvailable(source) shouldBe false
		clock += 2.minutes
		repository.isAvailable(source) shouldBe true
	}

	test("cropScale() fills the view without distortion") {
		cropScale(videoRatio = 2f, viewRatio = 2f) shouldBe (1f to 1f)
		// Wider than the view: the sides are cut off
		cropScale(videoRatio = 4f, viewRatio = 2f) shouldBe (2f to 1f)
		// Narrower: top and bottom are cut off
		cropScale(videoRatio = 1f, viewRatio = 2f) shouldBe (1f to 2f)
	}

	test("outcomeOf() only retries failures that can go away") {
		outcomeOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) shouldBe PreviewOutcome.RETRY
		outcomeOf(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) shouldBe PreviewOutcome.RETRY
		outcomeOf(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) shouldBe PreviewOutcome.UNAVAILABLE
		outcomeOf(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) shouldBe PreviewOutcome.UNAVAILABLE
	}

	test("youTubePlayerHtml() always starts muted and only unmutes with sound on") {
		val loud = youTubePlayerHtml("aqz-KE_bpKQ", "https://app.test/", sound = true)
		loud shouldContain "videoId:'aqz-KE_bpKQ'"
		loud shouldContain "origin:'https://app.test/'"
		loud shouldContain "mute:1"
		loud shouldContain "sound=true"
		youTubePlayerHtml("aqz-KE_bpKQ", "https://app.test/", sound = false) shouldNotContain "sound=true"
	}
})
