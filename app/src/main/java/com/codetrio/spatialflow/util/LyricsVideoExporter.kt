package com.codetrio.spatialflow.util

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Trace
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.di.MediaEntryPoint
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.player.ExtractedPaletteColors
import com.codetrio.spatialflow.ui.player.LyricsShareAspectRatio
import com.codetrio.spatialflow.ui.player.LyricsShareImageOptions
import com.codetrio.spatialflow.ui.player.LyricsShareTheme
import com.codetrio.spatialflow.ui.player.LyricsVideoCard
import com.codetrio.spatialflow.ui.player.LyricsVideoQuality
import com.codetrio.spatialflow.ui.player.PlayerColorExtractor
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtwork
import com.codetrio.spatialflow.ui.explore.resizeCDN
import com.codetrio.spatialflow.ui.player.share.export.BackdropBlurPassEffect
import com.codetrio.spatialflow.ui.player.share.export.LyricsOverlayEffect
import com.codetrio.spatialflow.ui.player.share.export.RenderedVideoFrame
import com.codetrio.spatialflow.ui.player.share.export.SeasonalForegroundEffect
import com.codetrio.spatialflow.ui.player.share.export.ShareFluidBackgroundEffect
import com.codetrio.spatialflow.ui.player.share.export.ShareVideoBackgroundEffect
import com.codetrio.spatialflow.ui.player.share.export.VideoFrameRenderer
import com.codetrio.spatialflow.ui.player.share.export.isLowRamOrThermallyThrottled
import com.codetrio.spatialflow.ui.player.share.theme.SeasonalShadersGlsl
import com.codetrio.spatialflow.ui.player.share.theme.ShareBackdropSource
import com.codetrio.spatialflow.ui.player.share.theme.ShareSeasonalTheme
import com.codetrio.spatialflow.ui.player.share.theme.ShareVideoBackgroundPolicy
import com.codetrio.spatialflow.data.innertube.VideoStreamResolver
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.codetrio.spatialflow.service.video.YouTubeVideoHttp
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

class LyricsAudioExportException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class LyricsVideoClipWindow(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1500L)
}

data class LyricsVideoVisualWord(
    val text: String,
    val startTimeMs: Long,
    val durationMs: Long,
    val isTimed: Boolean
)

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * Builds visual word tokens with exact whitespace gaps from [LyricLine.content]
 * (matching KaraokeLyricsView), falling back to even word timing for line-synced LRC.
 */
fun buildLyricsVideoVisualWords(line: LyricLine, lineEndMs: Long): List<LyricsVideoVisualWord> {
    val mainContent = line.content
    val validTimingWords = line.words.filter {
        !it.isBackground && it.absoluteStartTimeMs >= 0L && it.durationMs > 0L
    }
    if (line.isWordByWord && validTimingWords.isNotEmpty()) {
        val list = mutableListOf<LyricsVideoVisualWord>()
        var lastIdx = 0
        validTimingWords.forEach { word ->
            val wStart = word.charRange.first.coerceIn(0, mainContent.length)
            val wEnd = (word.charRange.last + 1).coerceIn(0, mainContent.length)
            if (wStart > lastIdx) {
                val gapText = mainContent.substring(lastIdx, wStart)
                if (gapText.isNotEmpty()) {
                    val cleanGap = if (gapText.all { it.isWhitespace() }) " " else gapText.replace(WHITESPACE_REGEX, " ")
                    list.add(LyricsVideoVisualWord(text = cleanGap, startTimeMs = 0L, durationMs = 0L, isTimed = false))
                }
            }
            val wordText = if (wEnd > wStart) mainContent.substring(wStart, wEnd) else word.text
            if (wordText.isNotEmpty()) {
                list.add(
                    LyricsVideoVisualWord(
                        text = wordText,
                        startTimeMs = word.absoluteStartTimeMs,
                        durationMs = word.durationMs,
                        isTimed = true
                    )
                )
            }
            lastIdx = wEnd
        }
        if (lastIdx < mainContent.length) {
            val trailingText = mainContent.substring(lastIdx).replace(WHITESPACE_REGEX, " ").trimEnd()
            if (trailingText.isNotEmpty()) {
                list.add(LyricsVideoVisualWord(text = trailingText, startTimeMs = 0L, durationMs = 0L, isTimed = false))
            }
        }
        if (list.isNotEmpty()) return list
    }

    val rawTokens = mainContent.split(" ")
    val nonSpaceTokens = rawTokens.filter { it.isNotEmpty() }
    if (nonSpaceTokens.isEmpty()) {
        return listOf(
            LyricsVideoVisualWord(
                text = mainContent,
                startTimeMs = line.startTimeMs,
                durationMs = (lineEndMs - line.startTimeMs).coerceAtLeast(500L),
                isTimed = true
            )
        )
    }
    val lineDuration = (lineEndMs - line.startTimeMs).coerceAtLeast(600L)
    val wordDur = (lineDuration / nonSpaceTokens.size).coerceAtLeast(150L)
    val list = mutableListOf<LyricsVideoVisualWord>()
    var currentStart = line.startTimeMs
    rawTokens.forEachIndexed { idx, token ->
        if (token.isNotEmpty()) {
            list.add(LyricsVideoVisualWord(text = token, startTimeMs = currentStart, durationMs = wordDur, isTimed = true))
            currentStart += wordDur
            if (idx < rawTokens.lastIndex) {
                list.add(LyricsVideoVisualWord(text = " ", startTimeMs = 0L, durationMs = 0L, isTimed = false))
            }
        }
    }
    return list
}

/**
 * Builds visual word tokens for background vocals ([LyricLine.backgroundContent] / [LyricLine.backgroundWords]),
 * matching [KaraokeLyricsView]'s bracketVisualWords logic.
 */
fun buildLyricsVideoBgVisualWords(line: LyricLine, bgStartMs: Long, bgEndMs: Long): List<LyricsVideoVisualWord> {
    val content = line.backgroundContent ?: return emptyList()
    val validBgWords = line.backgroundWords.filter { it.absoluteStartTimeMs >= 0L && it.durationMs > 0L }
    if (validBgWords.isNotEmpty()) {
        return validBgWords.mapIndexed { idx, w ->
            val suffix = if (idx < validBgWords.lastIndex) " " else ""
            LyricsVideoVisualWord(
                text = w.text + suffix,
                startTimeMs = w.absoluteStartTimeMs,
                durationMs = w.durationMs,
                isTimed = true
            )
        }
    }
    val rawTokens = content.split(" ")
    val nonSpaceTokens = rawTokens.filter { it.isNotEmpty() }
    if (nonSpaceTokens.isEmpty()) {
        return listOf(
            LyricsVideoVisualWord(
                text = content,
                startTimeMs = bgStartMs,
                durationMs = (bgEndMs - bgStartMs).coerceAtLeast(400L),
                isTimed = true
            )
        )
    }
    val totalDur = (bgEndMs - bgStartMs).coerceAtLeast(600L)
    val wordDur = (totalDur / nonSpaceTokens.size).coerceAtLeast(150L)
    val list = mutableListOf<LyricsVideoVisualWord>()
    var cur = bgStartMs
    rawTokens.forEachIndexed { idx, token ->
        if (token.isNotEmpty()) {
            list.add(LyricsVideoVisualWord(text = token, startTimeMs = cur, durationMs = wordDur, isTimed = true))
            cur += wordDur
            if (idx < rawTokens.lastIndex) {
                list.add(LyricsVideoVisualWord(text = " ", startTimeMs = 0L, durationMs = 0L, isTimed = false))
            }
        }
    }
    return list
}

fun computeLyricsVideoClipWindow(
    selectedLines: List<LyricLine>,
    allLyrics: List<LyricLine>,
    songDurationMs: Long
): LyricsVideoClipWindow {
    if (selectedLines.isEmpty()) return LyricsVideoClipWindow(0L, 5000L)
    val sorted = selectedLines.sortedBy { it.startTimeMs }
    val firstStart = sorted.first().startTimeMs
    val lastLine = sorted.last()

    val mainWordEnd = if (lastLine.isWordByWord && lastLine.words.isNotEmpty()) {
        lastLine.words.maxOf { it.absoluteStartTimeMs + it.durationMs }
    } else {
        0L
    }
    val bgWordEnd = lastLine.backgroundWords.maxOfOrNull { it.absoluteStartTimeMs + it.durationMs } ?: 0L
    val lastWordEnd = maxOf(mainWordEnd, bgWordEnd)

    val nextAllLine = allLyrics
        .filter { !it.isInterlude && it.startTimeMs > lastLine.startTimeMs }
        .minByOrNull { it.startTimeMs }

    val lineBaseEnd = maxOf(lastWordEnd, lastLine.startTimeMs + 3500L)
    val naturalEnd = if (nextAllLine != null) {
        minOf(nextAllLine.startTimeMs, lineBaseEnd + 4000L)
    } else {
        lineBaseEnd
    }

    val startMs = (firstStart - 400L).coerceAtLeast(0L)
    var endMs = naturalEnd + 600L
    if (songDurationMs > 0L) {
        endMs = endMs.coerceAtMost(songDurationMs)
    }
    if (endMs <= startMs + 1500L) {
        endMs = startMs + 3500L
    }
    return LyricsVideoClipWindow(startMs = startMs, endMs = endMs)
}

/**
 * SpatialFlow Media3 Transformer + [VideoFrameRenderer] MP4 exporter.
 * Renders [LyricsVideoCard] offscreen via [BroadcastFrameClock] and composites it
 * via [LyricsOverlayEffect] in OpenGL while Media3 Transformer clips, fades, and muxes
 * the song's audio through SpatialFlow's [playbackDataSourceFactory].
 */
@OptIn(UnstableApi::class)
object LyricsVideoExporter {

    private const val Tag = "LyricsVideoExporter"
    private const val WarmUpFrames = 3
    private const val ReferenceDpWidth = 360f
    private const val FadeInMs = 250L
    private const val FadeOutMs = 700L
    private const val AudioBitrateBps = 192_000
    private const val MaxConsecutiveFrameFailures = 5
    private const val EnableRenderAhead = false

    private class ExportCancelledFlag {
        @Volatile var cancelled = false
    }

    private data class ExportAttempt(
        val quality: LyricsVideoQuality,
        val useYouTubeVideo: Boolean,
        val useCanvas: Boolean,
        val refreshedAudio: Boolean
    )

    internal enum class AudioErrorAction {
        RETRY_WITH_FRESH_STREAM,
        FAIL_WITH_AUDIO_ERROR,
        NONE
    }

    /**
     * Explicit policy guaranteeing lyrics videos NEVER fall back to silent export.
     */
    internal object AudioExportPolicy {
        fun isAudioErrorCode(errorCode: Int?): Boolean =
            errorCode == ExportException.ERROR_CODE_DECODER_INIT_FAILED ||
                errorCode == ExportException.ERROR_CODE_DECODING_FAILED ||
                errorCode == ExportException.ERROR_CODE_AUDIO_PROCESSING_FAILED ||
                errorCode == ExportException.ERROR_CODE_IO_UNSPECIFIED ||
                errorCode == ExportException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                errorCode == ExportException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                errorCode == ExportException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                errorCode == ExportException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                errorCode == ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE

        fun decideAction(
            isAudioError: Boolean,
            hasOnlineVideoId: Boolean,
            alreadyRefreshedAudio: Boolean
        ): AudioErrorAction {
            if (!isAudioError) return AudioErrorAction.NONE
            return if (hasOnlineVideoId && !alreadyRefreshedAudio) {
                AudioErrorAction.RETRY_WITH_FRESH_STREAM
            } else {
                AudioErrorAction.FAIL_WITH_AUDIO_ERROR
            }
        }
    }

    /**
     * Hardware-aware H.264 encoder capability checks for 4K (2160p) and 1080p export presets.
     */
    object VideoEncoderCapabilities {
        private val cache = HashMap<Long, Boolean>()

        @Synchronized
        fun canEncode(w: Int, h: Int, fps: Int, requireHardware: Boolean = false): Boolean {
            val key = (w.toLong() shl 40) or (h.toLong() shl 16) or (fps.toLong() shl 1) or (if (requireHardware) 1L else 0L)
            return cache.getOrPut(key) {
                runCatching {
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                        if (!info.isEncoder) return@any false
                        if (requireHardware) {
                            val isSw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                info.isSoftwareOnly
                            } else {
                                info.name.startsWith("OMX.google.", ignoreCase = true) ||
                                    info.name.startsWith("c2.android.", ignoreCase = true)
                            }
                            if (isSw) return@any false
                        }
                        info.supportedTypes.any { it.equals(MimeTypes.VIDEO_H264, ignoreCase = true) } &&
                            runCatching {
                                val video = info.getCapabilitiesForType(MimeTypes.VIDEO_H264).videoCapabilities
                                    ?: return@runCatching false
                                video.areSizeAndRateSupported(h, w, fps.toDouble()) ||
                                    video.areSizeAndRateSupported(w, h, fps.toDouble())
                            }.getOrDefault(false)
                    }
                }.getOrDefault(false)
            }
        }

        fun dimensionsFor(quality: LyricsVideoQuality, ratio: LyricsShareAspectRatio): Pair<Int, Int> {
            return when (quality) {
                LyricsVideoQuality.UHD_4K -> {
                    val w = when (ratio) {
                        LyricsShareAspectRatio.SQUARE_1_1 -> 2160
                        LyricsShareAspectRatio.PORTRAIT_4_5 -> 2048
                        LyricsShareAspectRatio.STORY_9_16 -> 2160
                    }
                    val h = (w / ratio.ratioAspect).roundToInt().let { (it / 16) * 16 }
                    w to h
                }
                LyricsVideoQuality.FHD_1080P -> ratio.width to ratio.height
            }
        }

        fun is4kSupported(ratio: LyricsShareAspectRatio): Boolean {
            val (w, h) = dimensionsFor(LyricsVideoQuality.UHD_4K, ratio)
            return canEncode(w, h, 30, requireHardware = true)
        }

        fun bitrateFor(quality: LyricsVideoQuality, durationMs: Long): Int {
            val base = when (quality) {
                LyricsVideoQuality.UHD_4K -> 32_000_000
                LyricsVideoQuality.FHD_1080P -> 10_000_000
            }
            val factor = when {
                durationMs <= 60_000L -> 1f
                durationMs >= 120_000L -> 0.65f
                else -> 1f - 0.35f * ((durationMs - 60_000L).toFloat() / 60_000f)
            }
            return (base * factor).roundToInt()
        }
    }

    suspend fun exportLyricsVideo(
        context: Context,
        offscreenHost: ViewGroup,
        colorScheme: ColorScheme,
        typography: Typography,
        song: SongItem?,
        canvasArtwork: CanvasArtwork? = null,
        selectedLines: List<LyricLine>,
        allLyrics: List<LyricLine>,
        options: LyricsShareImageOptions,
        isVideoModeActive: Boolean = false,
        videoSyncOffsetMs: Long = 0L,
        forceVideoBackground: Boolean = false,
        onProgress: (Float, String) -> Unit
    ): Uri {
        val sortedLines = selectedLines.sortedBy { it.startTimeMs }
        require(sortedLines.isNotEmpty()) { "No lyrics selected" }

        val progressLock = Any()
        var highWaterProgress = 0f
        val monotonicProgress: (Float, String) -> Unit = { raw, stage ->
            val next = synchronized(progressLock) {
                val clamped = raw.coerceIn(0f, 1f)
                if (clamped >= highWaterProgress) {
                    highWaterProgress = clamped
                    clamped
                } else {
                    highWaterProgress
                }
            }
            onProgress(next, stage)
        }

        monotonicProgress(0.02f, "Preparing video...")
        withContext(Dispatchers.IO) { sweepStaleExports(context) }

        val clipWindow = computeLyricsVideoClipWindow(sortedLines, allLyrics, song?.duration ?: 0L)
        val effectiveQuality = resolveEffectiveQuality(context, options.videoQuality, clipWindow.durationMs)
        val fps = 30
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, MediaEntryPoint::class.java)
        val songMediaId = song?.videoId ?: song?.id?.toString() ?: "song_audio"
        val ytVideoMediaId = "yt_bg_${song?.videoId ?: "none"}"
        val (rawCanvasUrl, rawFallbackCanvasUrl) = if (options.theme == LyricsShareTheme.FLUID) {
            ShareVideoBackgroundPolicy.resolveCanvasUrls(canvasArtwork)
        } else {
            null to null
        }
        val backdropChoice = ShareVideoBackgroundPolicy.resolveShareBackdropSource(
            isFluidTheme = options.theme == LyricsShareTheme.FLUID,
            isVideoModeActive = isVideoModeActive,
            hasCanvas = !rawCanvasUrl.isNullOrBlank(),
            isRealMusicVideo = song?.isRealMusicVideo == true,
            hasVideoId = !song?.videoId.isNullOrBlank(),
        )
        val shouldCheckYtVideo = backdropChoice == ShareBackdropSource.YOUTUBE_VIDEO

        // Preload cover palette, saturated blurred Fluid cover, Canvas video & optional YouTube video stream before frame 0
        val preloaded = withContext(Dispatchers.IO) {
            val coverAssets = preloadFluidAssets(context, song)
            val ytBg = if (shouldCheckYtVideo && !song?.videoId.isNullOrBlank()) {
                resolveValidatedYouTubeBackground(
                    videoId = song!!.videoId!!,
                    clipStartMs = clipWindow.startMs,
                    clipEndMs = clipWindow.endMs,
                    songDurationMs = song.duration,
                    syncOffsetMs = videoSyncOffsetMs,
                    userForcedOffset = forceVideoBackground,
                )
            } else null
            val canvasUri = if (ytBg == null) {
                resolveReachableCanvasUri(context, rawCanvasUrl, rawFallbackCanvasUrl)
            } else null
            Triple(coverAssets, canvasUri, ytBg)
        }
        val initialPalette = preloaded.first.first
        val initialFluidCover = preloaded.first.second
        val cachedCanvasUri = preloaded.second
        val ytVideoBg = preloaded.third
        Log.i(
            Tag,
            "Resolved backdrop choice=$backdropChoice yt=${ytVideoBg != null} canvas=${!cachedCanvasUri.isNullOrBlank()} " +
                "isVideoModeActive=$isVideoModeActive isRealMv=${song?.isRealMusicVideo} hasCanvas=${!rawCanvasUrl.isNullOrBlank()}"
        )

        var resolvedAudioUri = resolveConcreteAudioUri(
            context = context,
            entryPoint = entryPoint,
            song = song,
            forceRefresh = false
        ) ?: throw LyricsAudioExportException(
            "Could not load audio for this song. Check your connection and try again."
        )

        var attempt = ExportAttempt(
            quality = effectiveQuality,
            useYouTubeVideo = ytVideoBg != null,
            useCanvas = ytVideoBg == null && !cachedCanvasUri.isNullOrBlank(),
            refreshedAudio = false
        )
        var lastError: Throwable? = null

        while (true) {
            val (width, height) = VideoEncoderCapabilities.dimensionsFor(attempt.quality, LyricsShareAspectRatio.STORY_9_16)
            val bitrate = VideoEncoderCapabilities.bitrateFor(attempt.quality, clipWindow.durationMs)
            val totalFrames = (clipWindow.durationMs * fps / 1000L).coerceAtLeast(1L)
            try {
                return runExportPass(
                    context = context,
                    offscreenHost = offscreenHost,
                    colorScheme = colorScheme,
                    typography = typography,
                    song = song,
                    canvasArtwork = if (attempt.useCanvas) canvasArtwork else null,
                    canvasUrl = if (attempt.useCanvas) cachedCanvasUri else null,
                    ytVideoBg = if (attempt.useYouTubeVideo) ytVideoBg else null,
                    ytVideoMediaId = ytVideoMediaId,
                    sortedLines = sortedLines,
                    allLyrics = allLyrics,
                    options = options,
                    clipWindow = clipWindow,
                    width = width,
                    height = height,
                    fps = fps,
                    bitrate = bitrate,
                    totalFrames = totalFrames,
                    songUri = resolvedAudioUri,
                    songMediaId = songMediaId,
                    initialPalette = initialPalette,
                    initialFluidCover = initialFluidCover,
                    onProgress = monotonicProgress
                )
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                lastError = t
                logExportFailure(attempt, t)
                val exportCode = (t as? ExportException)?.errorCode
                // If YouTube video background itself fails (e.g. decode/HTTP 403), drop to Fluid first
                // so a bad video stream never triggers a false audio error.
                if (attempt.useYouTubeVideo && t !is LyricsAudioExportException) {
                    Log.w(Tag, "YouTube video background failed (${describeExportError(t)}), falling back to Fluid")
                    synchronized(progressLock) { highWaterProgress = 0.04f }
                    onProgress(0.04f, "Switching to Fluid background...")
                    attempt = attempt.copy(useYouTubeVideo = false)
                    continue
                }
                val isAudioErr = AudioExportPolicy.isAudioErrorCode(exportCode)
                val audioAction = AudioExportPolicy.decideAction(
                    isAudioError = isAudioErr,
                    hasOnlineVideoId = !song?.videoId.isNullOrBlank(),
                    alreadyRefreshedAudio = attempt.refreshedAudio
                )
                if (audioAction == AudioErrorAction.RETRY_WITH_FRESH_STREAM) {
                    synchronized(progressLock) { highWaterProgress = 0.04f }
                    onProgress(0.04f, "Refreshing audio stream...")
                    val refreshed = resolveConcreteAudioUri(
                        context = context,
                        entryPoint = entryPoint,
                        song = song,
                        forceRefresh = true
                    )
                    if (refreshed == null) {
                        throw LyricsAudioExportException(
                            "Audio stream could not be loaded for export. Please retry.",
                            t
                        )
                    }
                    resolvedAudioUri = refreshed
                    attempt = attempt.copy(refreshedAudio = true)
                    continue
                }
                if (audioAction == AudioErrorAction.FAIL_WITH_AUDIO_ERROR) {
                    throw LyricsAudioExportException(
                        "Failed to process audio for export (${describeExportError(t)}). Please retry.",
                        t
                    )
                }
                val next = nextFallbackAttempt(attempt, t) ?: throw lastError
                val msg = when {
                    next.quality != attempt.quality -> "Switching to 1080p..."
                    else -> "Switching to Fluid background..."
                }
                Log.w(Tag, "Export attempt $attempt failed (${t.message}), falling back to $next", t)
                synchronized(progressLock) { highWaterProgress = 0.04f }
                onProgress(0.04f, msg)
                attempt = next
            }
        }
    }

    private fun logExportFailure(attempt: ExportAttempt, t: Throwable) {
        if (t is ExportException) {
            Log.e(
                Tag,
                "Export failed attempt=$attempt code=${t.errorCode} (${t.errorCodeName}) msg=${t.message} cause=${t.cause?.javaClass?.simpleName}:${t.cause?.message}",
                t
            )
        } else {
            Log.e(Tag, "Export failed attempt=$attempt type=${t.javaClass.simpleName} msg=${t.message}", t)
        }
    }

    private fun describeExportError(t: Throwable): String =
        if (t is ExportException) t.errorCodeName else (t.message ?: t.javaClass.simpleName)

    private fun nextFallbackAttempt(current: ExportAttempt, error: Throwable): ExportAttempt? {
        val code = (error as? ExportException)?.errorCode
        val isOom = error is OutOfMemoryError || error.cause is OutOfMemoryError
        val isEncoderOrFormat = isOom ||
            code == ExportException.ERROR_CODE_ENCODER_INIT_FAILED ||
            code == ExportException.ERROR_CODE_ENCODING_FAILED ||
            code == ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED

        return when {
            isEncoderOrFormat && current.quality == LyricsVideoQuality.UHD_4K ->
                current.copy(quality = LyricsVideoQuality.FHD_1080P)
            current.useYouTubeVideo ->
                current.copy(useYouTubeVideo = false)
            current.useCanvas ->
                current.copy(useCanvas = false)
            current.quality == LyricsVideoQuality.UHD_4K ->
                current.copy(quality = LyricsVideoQuality.FHD_1080P)
            else -> null
        }
    }

    private fun resolveEffectiveQuality(
        context: Context,
        requested: LyricsVideoQuality,
        durationMs: Long
    ): LyricsVideoQuality {
        if (requested != LyricsVideoQuality.UHD_4K) return requested
        if (!VideoEncoderCapabilities.is4kSupported(LyricsShareAspectRatio.STORY_9_16)) return LyricsVideoQuality.FHD_1080P
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.isLowRamDevice == true) return LyricsVideoQuality.FHD_1080P
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
                return LyricsVideoQuality.FHD_1080P
            }
        }
        val estimatedBytes = (VideoEncoderCapabilities.bitrateFor(LyricsVideoQuality.UHD_4K, durationMs) / 8L) * (durationMs / 1000L).coerceAtLeast(1L)
        if (exportDir(context).usableSpace < estimatedBytes * 2L) return LyricsVideoQuality.FHD_1080P
        return requested
    }

    private suspend fun runExportPass(
        context: Context,
        offscreenHost: ViewGroup,
        colorScheme: ColorScheme,
        typography: Typography,
        song: SongItem?,
        canvasArtwork: CanvasArtwork?,
        canvasUrl: String?,
        ytVideoBg: ResolvedYouTubeBg?,
        ytVideoMediaId: String,
        sortedLines: List<LyricLine>,
        allLyrics: List<LyricLine>,
        options: LyricsShareImageOptions,
        clipWindow: LyricsVideoClipWindow,
        width: Int,
        height: Int,
        fps: Int,
        bitrate: Int,
        totalFrames: Long,
        songUri: Uri,
        songMediaId: String,
        initialPalette: ExtractedPaletteColors,
        initialFluidCover: Bitmap?,
        onProgress: (Float, String) -> Unit
    ): Uri {
        val flag = ExportCancelledFlag()
        val playhead = mutableLongStateOf(clipWindow.startMs)
        val hasYtVideo = ytVideoBg != null
        val hasCanvasVideo = !hasYtVideo && !canvasUrl.isNullOrBlank()
        val hasVideoBackdrop = hasYtVideo || hasCanvasVideo
        val useGlFluid = !hasVideoBackdrop && options.theme == LyricsShareTheme.FLUID
        val useLowResEffects = isLowRamOrThermallyThrottled(context)
        val seasonalTheme = ShareSeasonalTheme.fromId(options.seasonalThemeId)
        val fluidUniforms = seasonalTheme.resolveFluidUniforms(initialPalette)

        val frames = withContext(Dispatchers.Main) {
            VideoFrameRenderer(offscreenHost, width, height) {
                MaterialTheme(colorScheme = colorScheme, typography = typography) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(width / ReferenceDpWidth, fontScale = 1f),
                        LocalContentColor provides Color.White
                    ) {
                        LyricsVideoCard(
                            currentSong = song,
                            selectedLines = sortedLines,
                            allLyrics = allLyrics,
                            options = options,
                            canvasArtwork = canvasArtwork,
                            transparentBackground = hasVideoBackdrop || useGlFluid,
                            positionMsProvider = { playhead.longValue },
                            initialPaletteColors = initialPalette,
                            initialFluidCover = initialFluidCover,
                            renderBackgroundInGl = true,
                            isPreviewActive = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        val outFile = newTempExportFile(context)
        val exportStartNs = System.nanoTime()
        var feederRef: ComposeFrameFeeder? = null
        try {
            withContext(Dispatchers.Main) {
                frames.warmUp(WarmUpFrames)
            }
            val exporter = ComposeFrameFeeder(
                frames = frames,
                playhead = playhead,
                startMs = clipWindow.startMs,
                flag = flag,
                totalFrames = totalFrames,
                onProgress = onProgress
            ).also { feederRef = it }

            val overlayEffects = buildList {
                add(LyricsOverlayEffect(exporter::frameAt))
                if (seasonalTheme.hasForegroundEffects) {
                    add(
                        SeasonalForegroundEffect(
                            lightsEnabled = seasonalTheme.stringLightsEnabled,
                            snowStrength = seasonalTheme.snowFrontStrength,
                            seed = seasonalTheme.seed,
                        )
                    )
                }
            }
            val carrierEffects = buildList {
                add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_STRETCH_TO_FIT))
                if (useGlFluid) {
                    add(
                        ShareFluidBackgroundEffect(
                            uniforms = fluidUniforms,
                            blurredCover = initialFluidCover,
                            useLowResEffects = useLowResEffects,
                        )
                    )
                }
                if (!hasVideoBackdrop) {
                    addAll(overlayEffects)
                }
            }
            val carrierItem = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(carrierImage(context)))
                    .setImageDurationMs(clipWindow.durationMs)
                    .build()
            )
                .setFrameRate(fps)
                .setEffects(Effects(emptyList(), carrierEffects))
                .build()

            val sequences = buildList {
                add(EditedMediaItemSequence.Builder(listOf(carrierItem)).build())
                if (hasYtVideo && ytVideoBg != null) {
                    // YouTube video stays at 100% full output resolution (NEVER downscaled by low-res mode)
                    val ytEffects = listOf(
                        Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP),
                        ShareVideoBackgroundEffect(
                            dimFactor = 0.54f,
                            tintColor = seasonalTheme.videoTintColor ?: Color.Transparent,
                            tintStrength = seasonalTheme.videoTintStrength,
                            snowBackStrength = seasonalTheme.snowBackStrength,
                            seed = seasonalTheme.seed,
                        )
                    )
                    val clippedYtBuilder = MediaItem.Builder()
                        .setMediaId(ytVideoMediaId)
                        .setUri(ytVideoBg.url)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs((clipWindow.startMs + ytVideoBg.syncOffsetMs).coerceAtLeast(0L))
                                .setEndPositionMs((clipWindow.endMs + ytVideoBg.syncOffsetMs).coerceAtLeast(1500L))
                                .setRelativeToDefaultPosition(false)
                                .build()
                        )
                    if (!ytVideoBg.mimeType.isNullOrBlank()) {
                        clippedYtBuilder.setMimeType(ytVideoBg.mimeType.substringBefore(';').trim())
                    }
                    val clippedYt = clippedYtBuilder.build()
                    val ytItem = EditedMediaItem.Builder(clippedYt)
                        .setRemoveAudio(true)
                        .setEffects(Effects(emptyList(), ytEffects))
                        .build()
                    add(EditedMediaItemSequence.Builder(listOf(ytItem)).build())
                } else if (hasCanvasVideo) {
                    val blurW = (width / 4).coerceAtLeast(180).let { (it / 2) * 2 }
                    val blurH = (height / 4).coerceAtLeast(320).let { (it / 2) * 2 }
                    val blurUnit = (blurH / 480f).coerceAtLeast(0.5f)
                    val canvasEffects = buildList {
                        add(Presentation.createForWidthAndHeight(blurW, blurH, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
                        add(BackdropBlurPassEffect(horizontal = true, stepPx = 5.5f * blurUnit))
                        add(BackdropBlurPassEffect(horizontal = false, stepPx = 5.5f * blurUnit))
                        add(BackdropBlurPassEffect(horizontal = true, stepPx = 8.5f * blurUnit))
                        add(BackdropBlurPassEffect(horizontal = false, stepPx = 8.5f * blurUnit, dimFactor = 0.72f))
                        add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_STRETCH_TO_FIT))
                        if (seasonalTheme.videoTintStrength > 0.001f || seasonalTheme.snowBackStrength > 0.01f) {
                            add(
                                ShareVideoBackgroundEffect(
                                    dimFactor = 1f,
                                    tintColor = seasonalTheme.videoTintColor ?: Color.Transparent,
                                    tintStrength = seasonalTheme.videoTintStrength,
                                    snowBackStrength = seasonalTheme.snowBackStrength,
                                    seed = seasonalTheme.seed,
                                )
                            )
                        }
                    }
                    val canvasMediaBuilder = MediaItem.Builder().setUri(canvasUrl!!)
                    if (ShareVideoBackgroundPolicy.isHlsCanvasUrl(canvasUrl)) {
                        canvasMediaBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    }
                    val canvasItem = EditedMediaItem.Builder(canvasMediaBuilder.build())
                        .setRemoveAudio(true)
                        .setEffects(Effects(emptyList(), canvasEffects))
                        .build()
                    add(EditedMediaItemSequence.Builder(listOf(canvasItem)).setIsLooping(true).build())
                }
                val clippedSong = MediaItem.Builder()
                    .setMediaId(songMediaId)
                    .setUri(songUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clipWindow.startMs)
                            .setEndPositionMs(clipWindow.endMs)
                            .setRelativeToDefaultPosition(false)
                            .build()
                    )
                    .build()
                val audioItem = EditedMediaItem.Builder(clippedSong)
                    .setRemoveVideo(true)
                    .setEffects(Effects(listOf(CosineAudioFadeProcessor(clipWindow.durationMs)), emptyList()))
                    .build()
                add(EditedMediaItemSequence.Builder(listOf(audioItem)).build())
            }

            val composition = Composition.Builder(sequences)
                .apply {
                    if (hasVideoBackdrop) {
                        setVideoCompositorSettings(BackdropCompositorSettings(Size(width, height)))
                        setEffects(Effects(emptyList(), overlayEffects))
                    }
                }
                .build()
            val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, MediaEntryPoint::class.java)
            val ytFactory = if (ytVideoBg != null) {
                DefaultMediaSourceFactory(
                    OkHttpDataSource.Factory(YouTubeVideoHttp.client)
                        .setDefaultRequestProperties(ytVideoBg.headers)
                )
            } else null
            val mediaSources = CompositeMediaSourceFactory(
                songId = songMediaId,
                song = DefaultMediaSourceFactory(entryPoint.playbackDataSourceFactory()),
                ytVideoId = if (ytVideoBg != null) ytVideoMediaId else null,
                ytVideo = ytFactory,
                local = DefaultMediaSourceFactory(DefaultDataSource.Factory(context))
            )

            runTransformer(context, composition, outFile, mediaSources, bitrate, flag, onProgress)
            onProgress(1f, "Done!")
            return withContext(Dispatchers.IO) {
                saveMp4ToGalleryOrShare(context, outFile, "SpatialFlow_Lyrics_${System.currentTimeMillis()}")
            }
        } finally {
            val exportMs = (System.nanoTime() - exportStartNs) / 1_000_000L
            val rtFactor = exportMs.toFloat() / clipWindow.durationMs.coerceAtLeast(1L)
            val rt = Runtime.getRuntime()
            val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
            val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus ?: -1
            } else -1
            Log.i(
                Tag,
                "Export ${width}x$height @ $fps fps canvas=$hasCanvasVideo audio=${songUri != null} " +
                    "time=${exportMs}ms (${"%.2f".format(rtFactor)}x) heap=${usedMb}MB thermal=$thermal " +
                    "feeder=[${feederRef?.summary() ?: "none"}] ${frames.summary()}"
            )
            withContext(Dispatchers.Main) {
                frames.release()
            }
            outFile.delete()
        }
    }

    private class ComposeFrameFeeder(
        private val frames: VideoFrameRenderer,
        private val playhead: MutableLongState,
        private val startMs: Long,
        private val flag: ExportCancelledFlag,
        private val totalFrames: Long,
        private val onProgress: (Float, String) -> Unit
    ) {
        private val main = Handler(Looper.getMainLooper())
        private var lastPtsUs = -1L
        private var drawn = 0L
        private var consecutiveFailures = 0
        private var lastReportedProgress = -1f
        private val frameSamplesUs = ArrayList<Long>(512)

        fun frameAt(presentationTimeUs: Long): RenderedVideoFrame? {
            if (flag.cancelled) return null
            val t0 = System.nanoTime()
            Trace.beginSection("SpatialFlow.LyricsVideoExporter.frameAt")
            try {
                val done = CountDownLatch(1)
                var result: RenderedVideoFrame? = null
                main.post {
                    if (flag.cancelled) {
                        done.countDown()
                        return@post
                    }
                    frames.scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        result = try {
                            draw(presentationTimeUs).also { consecutiveFailures = 0 }
                        } catch (t: Throwable) {
                            consecutiveFailures++
                            Log.e(Tag, "Frame draw failed ($consecutiveFailures/$MaxConsecutiveFrameFailures) at $presentationTimeUs us", t)
                            if (consecutiveFailures >= MaxConsecutiveFrameFailures) {
                                flag.cancelled = true
                                null
                            } else {
                                frames.lastFrame
                            }
                        }
                        done.countDown()
                    }
                }
                while (!done.await(250, TimeUnit.MILLISECONDS)) {
                    if (flag.cancelled) return null
                }
                return result
            } finally {
                Trace.endSection()
                frameSamplesUs.add((System.nanoTime() - t0) / 1000L)
            }
        }

        private suspend fun draw(presentationTimeUs: Long): RenderedVideoFrame {
            val stepMs = if (lastPtsUs < 0L) 0.0 else (presentationTimeUs - lastPtsUs) / 1000.0
            lastPtsUs = presentationTimeUs
            playhead.longValue = startMs + presentationTimeUs / 1000L
            frames.advance(stepMs)
            val frame = frames.capture()
            drawn++
            val p = min(0.92f, (drawn.toFloat() / totalFrames.coerceAtLeast(1L)) * 0.92f)
            if (drawn == 1L || p - lastReportedProgress >= 0.005f) {
                lastReportedProgress = p
                onProgress(p, "Rendering video...")
            }
            return frame
        }

        fun summary(): String {
            if (frameSamplesUs.isEmpty()) return "n=0"
            val sorted = frameSamplesUs.sorted()
            val avg = sorted.sum() / sorted.size
            val p95 = sorted[((sorted.size - 1) * 95 / 100).coerceIn(0, sorted.lastIndex)]
            return "n=${sorted.size} avg=${avg}us p95=${p95}us renderAhead=$EnableRenderAhead"
        }
    }

    private suspend fun runTransformer(
        context: Context,
        composition: Composition,
        out: File,
        sources: MediaSource.Factory,
        bitrate: Int,
        flag: ExportCancelledFlag,
        onProgress: (Float, String) -> Unit
    ) = suspendCancellableCoroutine { continuation ->
        val mainHandler = Handler(Looper.getMainLooper())
        lateinit var transformer: Transformer
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (continuation.isActive) continuation.resume(Unit)
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                out.delete()
                if (continuation.isActive) continuation.resumeWithException(exportException)
            }
        }
        val encoders = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(bitrate)
                    .setiFrameIntervalSeconds(1f)
                    .build()
            )
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder()
                    .setBitrate(AudioBitrateBps)
                    .build()
            )
            .setEnableFallback(true)
            .build()
        val loaders = DefaultAssetLoaderFactory(
            context,
            DefaultDecoderFactory.Builder(context).build(),
            Clock.DEFAULT,
            sources,
            DataSourceBitmapLoader(context)
        )
        transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoders)
            .setAssetLoaderFactory(loaders)
            .addListener(listener)
            .build()

        val progressHolder = ProgressHolder()
        val progressPoll = object : Runnable {
            override fun run() {
                if (flag.cancelled || !continuation.isActive) return
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE && progressHolder.progress >= 92) {
                    val blended = (0.92f + ((progressHolder.progress - 92).coerceIn(0, 8) / 8f) * 0.07f).coerceAtMost(0.99f)
                    onProgress(blended, "Finalizing MP4...")
                }
                mainHandler.postDelayed(this, 250L)
            }
        }

        mainHandler.post {
            if (flag.cancelled) return@post
            transformer.start(composition, out.path)
            mainHandler.postDelayed(progressPoll, 250L)
        }
        continuation.invokeOnCancellation {
            flag.cancelled = true
            mainHandler.post {
                mainHandler.removeCallbacks(progressPoll)
                transformer.cancel()
                out.delete()
            }
        }
    }

    private class CompositeMediaSourceFactory(
        private val songId: String,
        private val song: MediaSource.Factory,
        private val ytVideoId: String? = null,
        private val ytVideo: MediaSource.Factory? = null,
        private val local: MediaSource.Factory
    ) : MediaSource.Factory {
        override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory = apply {
            song.setDrmSessionManagerProvider(drmSessionManagerProvider)
            ytVideo?.setDrmSessionManagerProvider(drmSessionManagerProvider)
            local.setDrmSessionManagerProvider(drmSessionManagerProvider)
        }

        override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
            song.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
            ytVideo?.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
            local.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        }

        override fun getSupportedTypes(): IntArray =
            (song.supportedTypes.toSet() + (ytVideo?.supportedTypes?.toSet() ?: emptySet()) + local.supportedTypes.toSet()).toIntArray()

        override fun createMediaSource(mediaItem: MediaItem): MediaSource = when {
            mediaItem.mediaId == songId -> song.createMediaSource(mediaItem)
            ytVideoId != null && ytVideo != null && mediaItem.mediaId == ytVideoId -> ytVideo.createMediaSource(mediaItem)
            else -> local.createMediaSource(mediaItem)
        }
    }

    private data class ResolvedYouTubeBg(
        val url: String,
        val headers: Map<String, String>,
        val mimeType: String?,
        val syncOffsetMs: Long,
    )

    private suspend fun resolveValidatedYouTubeBackground(
        videoId: String,
        clipStartMs: Long,
        clipEndMs: Long,
        songDurationMs: Long,
        syncOffsetMs: Long,
        userForcedOffset: Boolean,
    ): ResolvedYouTubeBg? {
        return runCatching {
            val adaptive = VideoStreamResolver.resolveAdaptiveVideoStreams(videoId)
            val streamRes = VideoStreamResolver.resolveVideoStream(videoId, preferredHeight = 720)
            val info = (streamRes as? com.codetrio.spatialflow.domain.error.Result.Success<*>)?.data
                as? com.codetrio.spatialflow.data.innertube.VideoStreamInfo
                ?: return null
            // If ANDROID_VR adaptive metadata failed while InnerTubeXResolver succeeded, fall back to songDurationMs
            val videoDurMs = adaptive?.durationMs?.takeIf { it > 0L }
                ?: songDurationMs.takeIf { it > 0L }
                ?: 0L
            val decision = ShareVideoBackgroundPolicy.evaluate(
                clipStartMs = clipStartMs,
                clipEndMs = clipEndMs,
                songDurationMs = songDurationMs,
                videoDurationMs = videoDurMs,
                syncOffsetMs = syncOffsetMs,
                userForcedOffset = userForcedOffset,
            )
            if (decision !is ShareVideoBackgroundPolicy.Decision.Accepted) {
                Log.i(Tag, "Skipping YT video bg for $videoId: $decision")
                return null
            }
            val headers = info.headers.ifEmpty {
                adaptive?.headers ?: emptyMap()
            }
            ResolvedYouTubeBg(
                url = info.streamUrl,
                headers = headers,
                mimeType = info.mimeType,
                syncOffsetMs = decision.syncOffsetMs,
            )
        }.getOrElse {
            Log.w(Tag, "YT video bg resolution failed for $videoId: ${it.message}")
            null
        }
    }

    private class CosineAudioFadeProcessor(private val lengthMs: Long) : BaseAudioProcessor() {
        private var sampleRate = 0
        private var channels = 0
        private var encoding = C.ENCODING_INVALID
        private var frame = 0L

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            sampleRate = inputAudioFormat.sampleRate
            channels = inputAudioFormat.channelCount
            encoding = inputAudioFormat.encoding
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val input = inputBuffer.order(ByteOrder.nativeOrder())
            val sampleBytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
            val frameBytes = sampleBytes * channels.coerceAtLeast(1)
            val frames = input.remaining() / frameBytes
            val output = replaceOutputBuffer(frames * frameBytes)
            val fadeIn = (sampleRate * FadeInMs / 1000L).coerceAtLeast(1L)
            val fadeOut = (sampleRate * FadeOutMs / 1000L).coerceAtLeast(1L)
            val total = sampleRate * lengthMs / 1000L
            repeat(frames) {
                val linear = minOf(1f, frame.toFloat() / fadeIn, (total - frame).toFloat() / fadeOut).coerceIn(0f, 1f)
                val gain = if (linear >= 1f) 1f else 0.5f * (1f - cos(PI.toFloat() * linear))
                repeat(channels) {
                    if (encoding == C.ENCODING_PCM_FLOAT) {
                        output.putFloat(input.float * gain)
                    } else {
                        output.putShort((input.short * gain).toInt().toShort())
                    }
                }
                frame++
            }
            input.position(input.limit())
            output.flip()
        }

        override fun onFlush() {
            frame = 0L
        }
    }

    private class BackdropCompositorSettings(private val size: Size) : VideoCompositorSettings {
        private val hidden = StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        private val shown = StaticOverlaySettings.Builder().build()

        override fun getOutputSize(inputSizes: List<Size>): Size = size

        override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings =
            if (inputId == 0) hidden else shown
    }

    private suspend fun resolveConcreteAudioUri(
        context: Context,
        entryPoint: com.codetrio.spatialflow.di.MediaEntryPoint,
        song: SongItem?,
        forceRefresh: Boolean
    ): Uri? = withContext(Dispatchers.IO) {
        if (song == null) return@withContext null

        // 1. Offline downloaded copy (fastest & zero network flakiness)
        SongDownloader.getDownloadedSongUri(context, song)?.let { return@withContext it }

        // 2. Direct local file/content URI when valid
        val pathUri = song.path?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        if (pathUri != null && (pathUri.scheme == "file" || pathUri.scheme == "content" || pathUri.scheme == "android.resource")) {
            return@withContext pathUri
        }

        // 3. Online YouTube/InnerTube song — resolve to real HTTP URL while still routing
        //    through entryPoint.playbackDataSourceFactory() so all player headers & client
        //    settings (InnerTubeXResolver.headersFor / StreamClientUtils) apply identically.
        val videoId = song.videoId?.takeIf { it.isNotBlank() }
        if (videoId != null) {
            if (!forceRefresh) {
                runCatching { entryPoint.playbackDataSourceFactory().innertubeResolver?.invoke(videoId) }
                    .getOrNull()
                    ?.let { return@withContext it }
            }
            val res = runCatching {
                entryPoint.streamRepository().getStreamUrl(
                    videoId = videoId,
                    title = song.title,
                    artist = song.artist,
                    isRetry = forceRefresh,
                    durationMs = song.duration.takeIf { it > 0L }
                )
            }.getOrNull()
            val url = (res as? com.codetrio.spatialflow.domain.error.Result.Success<*>)?.data as? String
            if (!url.isNullOrBlank()) {
                return@withContext Uri.parse(url)
            }
            if (forceRefresh) return@withContext null
        }

        // 4. Fallback to any other scheme on song (e.g. deezer://, tidal-dash://, https://, content://)
        pathUri ?: song.contentUri
    }

    private suspend fun preloadFluidAssets(
        context: Context,
        song: SongItem?
    ): Pair<ExtractedPaletteColors, Bitmap?> {
        val url = song?.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: return ExtractedPaletteColors.Default to null
        return runCatching {
            val req = ImageRequest.Builder(context)
                .data(url.resizeCDN(140))
                .size(140)
                .allowHardware(false)
                .build()
            val drawable = context.imageLoader.execute(req).drawable
            val bmp = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                ?: return@runCatching ExtractedPaletteColors.Default to null
            val palette = song.videoId?.let { PlayerColorExtractor.extractFromBitmap(it, bmp) }
                ?: ExtractedPaletteColors.Default
            val blurred = SeasonalShadersGlsl.prepareBlurredFluidCover(bmp)
            palette to blurred
        }.getOrElse { ExtractedPaletteColors.Default to null }
    }

    private fun exportDir(context: Context): File = File(context.cacheDir, "videos").apply { mkdirs() }

    private fun carrierImage(context: Context): File {
        val file = File(exportDir(context), "carrier.png")
        if (!file.exists()) {
            val black = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.BLACK) }
            file.outputStream().use { black.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return file
    }

    private fun newTempExportFile(context: Context): File =
        File(exportDir(context), "export_${System.currentTimeMillis()}.mp4")

    private fun sweepStaleExports(context: Context) {
        val dir = exportDir(context)
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith("export_") && f.name.endsWith(".mp4")) {
                f.delete()
            }
        }
    }

    private fun resolveReachableCanvasUri(
        context: Context,
        primaryUrl: String?,
        fallbackUrl: String?,
    ): String? {
        val candidates = listOfNotNull(primaryUrl, fallbackUrl)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        for (url in candidates) {
            if (ShareVideoBackgroundPolicy.isHlsCanvasUrl(url)) return url
            val cached = ensureCachedCanvasUri(context, url)
            if (!cached.isNullOrBlank()) return cached
            Log.w(Tag, "Skipping unreachable Canvas URL: $url")
        }
        return null
    }

    private fun ensureCachedCanvasUri(context: Context, rawUrl: String): String? {
        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) return rawUrl
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(rawUrl.toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }
        val cached = File(exportDir(context), "canvas_$hash.mp4")
        if (cached.exists() && cached.length() > 1024L) {
            return Uri.fromFile(cached).toString()
        }
        val tmp = File(exportDir(context), "canvas_$hash.tmp")
        return runCatching {
            val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 15000
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                Log.w(Tag, "Canvas HTTP $code for $rawUrl")
                conn.disconnect()
                return@runCatching null
            }
            conn.inputStream.use { input ->
                tmp.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
            }
            if (tmp.length() > 1024L && tmp.renameTo(cached)) {
                Uri.fromFile(cached).toString()
            } else {
                tmp.delete()
                null
            }
        }.getOrElse {
            tmp.delete()
            Log.w(Tag, "Canvas pre-cache failed for $rawUrl: ${it.message}")
            null
        }
    }

    private fun saveMp4ToGalleryOrShare(context: Context, sourceMp4: File, fileName: String): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$fileName.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SpatialFlow")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to create MediaStore video record")
            try {
                val out = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Failed to open MediaStore output stream")
                out.use { stream ->
                    FileInputStream(sourceMp4).use { input ->
                        input.copyTo(stream, 64 * 1024)
                    }
                }
                val clearPending = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, clearPending, null, null)
                return uri
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val dir = exportDir(context)
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith("SpatialFlow_Lyrics_") && f.name.endsWith(".mp4")) f.delete()
            }
            val dest = File(dir, "$fileName.mp4")
            sourceMp4.copyTo(dest, overwrite = true)
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
        }
    }
}
