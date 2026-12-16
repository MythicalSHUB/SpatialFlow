package com.codetrio.spatialflow.service.video

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/**
 * Checks hardware video decoder capabilities from Android's MediaCodecList once per mime-type.
 * Filters out software decoders to prevent thermal throttling and dropped frames during 1080p, 1440p, and 4K playback.
 */
object HardwareDecoders {
    private val byType = ConcurrentHashMap<String, List<MediaCodecInfo.VideoCapabilities>>()

    fun canPlay(type: String, width: Int, height: Int, fps: Int): Boolean =
        byType.getOrPut(type) { find(type) }.any { caps ->
            // Check both landscape and portrait orientations as some decoders only report landscape
            runCatching {
                caps.areSizeAndRateSupported(width, height, fps.toDouble()) ||
                    caps.areSizeAndRateSupported(height, width, fps.toDouble())
            }.getOrDefault(false)
        }

    private fun find(type: String): List<MediaCodecInfo.VideoCapabilities> =
        runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(type, ignoreCase = true) } && info.isHardware() }
                .mapNotNull { runCatching { it.getCapabilitiesForType(type).videoCapabilities }.getOrNull() }
        }.getOrDefault(emptyList())

    private fun MediaCodecInfo.isHardware(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return isHardwareAccelerated
        val lower = name.lowercase()
        return !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.") && !lower.contains(".sw.")
    }
}
