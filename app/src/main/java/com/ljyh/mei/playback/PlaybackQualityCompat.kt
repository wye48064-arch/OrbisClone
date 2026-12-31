package com.ljyh.mei.playback

import com.ljyh.mei.constants.MusicQuality
import java.util.Locale

/** Ported from MeiloX playback/PlaybackSourcePolicy.kt quality normalization and fallback ladders. */
internal fun normalizePlaybackQuality(quality: String): String =
    when (val normalized = quality.trim().lowercase(Locale.ROOT)) {
        "" -> MusicQuality.EXHIGH.text
        "higher" -> MusicQuality.STANDARD.text
        else -> normalized
    }

internal fun isSupportedPlaybackQuality(quality: String?): Boolean =
    !quality.isNullOrBlank() && MusicQuality.entries.any { it.text == normalizePlaybackQuality(quality) }

internal fun playbackQualityFallbacks(
    requestedQuality: String,
    allowDolby: Boolean = true,
): List<String> {
    val fallbacks = when (normalizePlaybackQuality(requestedQuality)) {
        MusicQuality.STANDARD.text -> listOf(MusicQuality.STANDARD.text)
        MusicQuality.EXHIGH.text -> listOf(
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        MusicQuality.LOSSLESS.text -> listOf(
            MusicQuality.LOSSLESS.text,
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        MusicQuality.HIRES.text -> listOf(
            MusicQuality.HIRES.text,
            MusicQuality.LOSSLESS.text,
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        MusicQuality.JYEFFECT.text -> listOf(
            MusicQuality.JYEFFECT.text,
            MusicQuality.LOSSLESS.text,
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        MusicQuality.SKY.text -> listOf(
            MusicQuality.SKY.text,
            MusicQuality.JYEFFECT.text,
            MusicQuality.LOSSLESS.text,
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        MusicQuality.JYMASTER.text -> listOf(
            MusicQuality.JYMASTER.text,
            MusicQuality.HIRES.text,
            MusicQuality.LOSSLESS.text,
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        MusicQuality.DOLBY.text -> listOf(
            MusicQuality.DOLBY.text,
            MusicQuality.SKY.text,
            MusicQuality.JYEFFECT.text,
            MusicQuality.HIRES.text,
            MusicQuality.LOSSLESS.text,
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
        else -> listOf(
            MusicQuality.EXHIGH.text,
            MusicQuality.STANDARD.text,
        )
    }
    return if (allowDolby) fallbacks else fallbacks.filter { it != MusicQuality.DOLBY.text }
}
