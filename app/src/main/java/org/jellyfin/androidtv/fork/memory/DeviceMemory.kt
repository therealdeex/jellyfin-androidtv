package org.jellyfin.androidtv.fork.memory

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import coil3.ImageLoader
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * Limits for TV sticks. A Fire TV with 1.7 GB closes the heaviest app, also the one on the screen, once less than 5% of
 * its swap is free.
 */
object DeviceMemory {
	private const val BYTES_PER_MB = 1024 * 1024
	private const val SMALL_DEVICE_BYTES = 2_300L * BYTES_PER_MB

	/** About 11 seconds of a 45 Mbps movie, and all 50 seconds ExoPlayer wants up to 10 Mbps. Its own limit is 138 MB. */
	private const val SMALL_DEVICE_VIDEO_BUFFER = 64 * BYTES_PER_MB

	private const val MIN_FREE_SWAP_PERCENT = 10

	/** ExoPlayer's defaults, with less video in memory on small devices. */
	@JvmStatic
	@OptIn(UnstableApi::class)
	fun createLoadControl(context: Context): DefaultLoadControl {
		val info = ActivityManager.MemoryInfo().also { context.getSystemService<ActivityManager>()?.getMemoryInfo(it) }
		val builder = DefaultLoadControl.Builder()
		videoBufferLimit(info.totalMem)?.let(builder::setTargetBufferBytes)
		return builder.build()
	}

	/** Null for ExoPlayer's own limit. [totalMemory] is 0 when unknown. */
	internal fun videoBufferLimit(totalMemory: Long): Int? =
		SMALL_DEVICE_VIDEO_BUFFER.takeIf { totalMemory in 1..SMALL_DEVICE_BYTES }

	/** Drops the images kept for screens that are not visible. Those on the screen stay, their views hold on to them. */
	@JvmStatic
	fun releaseImages(imageLoader: ImageLoader) {
		val cache = imageLoader.memoryCache ?: return
		Timber.d("Releasing %d images, %d of at most %d MB", cache.keys.size, cache.size / BYTES_PER_MB, cache.maxSize / BYTES_PER_MB)
		cache.clear()
	}

	/**
	 * ActivityManager.MemoryInfo doesn't include swap. Low is the normal state of a stick in use, so take it as a hint to
	 * free memory and not as a reason to turn features off.
	 */
	fun isSwapLow(): Boolean = try {
		File("/proc/meminfo").useLines { isSwapLow(it) }
	} catch (error: IOException) {
		Timber.d(error, "Unable to read the free swap")
		false
	}

	internal fun isSwapLow(memInfo: Sequence<String>): Boolean {
		val values = memInfo
			.filter { it.startsWith("SwapTotal:") || it.startsWith("SwapFree:") }
			.associate { line -> line.substringBefore(':') to line.filter(Char::isDigit).toLongOrNull() }
		val total = values["SwapTotal"] ?: return false
		val free = values["SwapFree"] ?: return false
		return total > 0 && free * 100 < total * MIN_FREE_SWAP_PERCENT
	}
}
