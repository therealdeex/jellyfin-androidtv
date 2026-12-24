package org.jellyfin.androidtv.fork.stage

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** The background of the stage without art. */
val StageBaseColor = Color(0xFF0B0D12)

private const val BASE83 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~"
private const val AVERAGE_START = 2
private const val AVERAGE_END = 6
private const val OPAQUE = 0xFF000000L
private const val MAX_RGB = 0xFFFFFFL
private const val AMBIENT_STRENGTH = 0.16f

/**
 * A dark tint of the average color of an image. The average is part of its blurhash, so the image isn't needed.
 */
internal fun ambientColor(blurHash: String?): Color {
	val average = blurHashAverage(blurHash) ?: return StageBaseColor
	return lerp(StageBaseColor, average, AMBIENT_STRENGTH)
}

internal fun blurHashAverage(blurHash: String?): Color? {
	if (blurHash == null || blurHash.length < AVERAGE_END) return null
	val rgb = blurHash.substring(AVERAGE_START, AVERAGE_END).fold(0L) { value, char ->
		val digit = BASE83.indexOf(char)
		if (digit < 0) return null
		value * BASE83.length + digit
	}
	return if (rgb > MAX_RGB) null else Color(OPAQUE or rgb)
}
