package com.codetrio.spatialflow.service.video

enum class VideoQuality(val shortSide: Int) {
    AUTO(0),
    Q2160(2160),
    Q1440(1440),
    Q1080(1080),
    Q720(720),
    Q480(480),
    Q360(360),
    Q240(240),
    Q144(144);

    val label: String
        get() = when (this) {
            AUTO -> "Auto"
            Q2160 -> "4K (2160p)"
            Q1440 -> "2K (1440p)"
            Q1080 -> "1080p"
            Q720 -> "720p"
            Q480 -> "480p"
            Q360 -> "360p"
            Q240 -> "240p"
            Q144 -> "144p"
        }
}

data class VideoTrack(
    val itag: Int,
    val url: String,
    val mimeType: String,
    val codecs: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val initRange: LongRange?,
    val indexRange: LongRange?,
    val contentLength: Long?,
) {
    val shortSide: Int get() = minOf(width, height)
    val chunked: Boolean get() = initRange != null && indexRange != null
}

val List<VideoTrack>.chunked: Boolean get() = isNotEmpty() && all { it.chunked }

data class VideoStreams(
    val videoId: String,
    val tracks: List<VideoTrack>,
    val headers: Map<String, String>,
    val expiresAtMs: Long,
    val durationMs: Long,
    val sharpTracks: List<VideoTrack> = emptyList(),
) {
    val isExpired: Boolean get() = System.currentTimeMillis() > expiresAtMs - 60_000L

    val sizes: List<Int> get() = (tracks + sharpTracks).map { it.shortSide }.distinct().sortedDescending()

    fun tracksFor(shortSide: Int): List<VideoTrack> =
        if (sharpTracks.isNotEmpty() && shortSide > (tracks.lastOrNull()?.shortSide ?: 0)) sharpTracks else tracks

    fun trackFor(shortSide: Int): VideoTrack? {
        val family = tracksFor(shortSide)
        return family.lastOrNull { it.shortSide <= shortSide } ?: family.firstOrNull()
    }
}

private val CodecsPattern = Regex("codecs=\"([^\"]+)\"")
private val CodecFamilies = listOf("avc1", "vp9", "vp09", "av01")
private val SharpFamilies = listOf(
    listOf("vp9", "vp09") to "video/x-vnd.on2.vp9",
    listOf("av01") to "video/av01",
)

fun parseCodecs(mimeType: String): String =
    CodecsPattern.find(mimeType)?.groupValues?.get(1).orEmpty()

fun pickVideoFamily(tracks: List<VideoTrack>): List<VideoTrack> {
    for (family in CodecFamilies) {
        val inFamily = tracks.filter { it.codecs.startsWith(family) }
        if (inFamily.isEmpty()) continue
        return inFamily.onePerSize()
    }
    return emptyList()
}

fun pickSharpFamily(tracks: List<VideoTrack>, aboveShortSide: Int): List<VideoTrack> {
    for ((prefixes, decoderType) in SharpFamilies) {
        val inFamily = tracks.filter { track -> prefixes.any { track.codecs.startsWith(it) } }
            .onePerSize()
            .filter { HardwareDecoders.canPlay(decoderType, it.width, it.height, it.fps) }
        if (inFamily.any { it.shortSide > aboveShortSide }) return inFamily
    }
    return emptyList()
}

private fun List<VideoTrack>.onePerSize(): List<VideoTrack> =
    groupBy { it.shortSide }
        .map { (_, sameSize) -> sameSize.minWith(compareBy({ it.fps }, { it.bitrate })) }
        .sortedBy { it.shortSide }
