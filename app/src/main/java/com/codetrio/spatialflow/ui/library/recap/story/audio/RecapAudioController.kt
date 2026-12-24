package com.codetrio.spatialflow.ui.library.recap.story.audio

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.codetrio.spatialflow.data.innertube.YouTubeMusic
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Picks which track URI should play for the active scene without ever cutting out
 * mid-story (Scene 4 keeps playing continuously) or awkwardly fading out at the end:
 * - Scenes 1–8 (`TumbleIntro` .. `OutlineFramePip`): #1 top track
 * - Scenes 9–10 (`CrewIntro` / `ArtistMarqueeCrew`): #2 artist's top track (if available)
 * - Scenes 11–13 (`ArtistLegendMarquee` .. `FinalShareCard`): #1 artist's top track (fallback #1 track)
 */
fun resolveRecapSnippetUri(scene: RecapScene, data: ListeningRecapData): String? {
    val topTrackUri = data.topTrack.audioPreviewUrl?.takeIf { it.isNotBlank() }
    return when (scene) {
        RecapScene.CrewIntro, RecapScene.ArtistMarqueeCrew -> {
            data.topTracks.firstOrNull {
                it.artist.equals(data.secondArtist.name, ignoreCase = true) &&
                    !it.audioPreviewUrl.isNullOrBlank()
            }?.audioPreviewUrl ?: topTrackUri
        }

        RecapScene.ArtistLegendMarquee,
        RecapScene.BlobClusterDissolve,
        RecapScene.FinalShareCard -> {
            data.topTracks.firstOrNull {
                it.artist.equals(data.topArtist.name, ignoreCase = true) &&
                    !it.audioPreviewUrl.isNullOrBlank()
            }?.audioPreviewUrl ?: topTrackUri
        }

        else -> topTrackUri
    }
}

/**
 * Lightweight standalone snippet controller that plays recap songs on its own
 * ExoPlayer (never mutating the main queue) with perceptual squared fades,
 * independent crossfade retirement on track changes, and no audio-focus hijack
 * so SpatialFlow's main player resumes cleanly when the recap closes.
 */
@OptIn(UnstableApi::class)
internal class RecapSnippetController(
    private val context: Context,
    private val scope: CoroutineScope,
    private var dataSourceFactory: DataSource.Factory?
) {
    private var player: ExoPlayer? = null
    private var currentUri: String? = null
    private var loadJob: Job? = null
    private var fadeJob: Job? = null
    private var paused = false
    private var muted = false
    private var released = false
    private var hasPlayedOnce = false

    fun updateDataSourceFactory(factory: DataSource.Factory?) {
        dataSourceFactory = factory
    }

    fun setPaused(pause: Boolean) {
        paused = pause
        player?.playWhenReady = !pause
    }

    fun setMuted(mute: Boolean) {
        if (muted == mute) return
        muted = mute
        fadeJob?.cancel()
        val active = player ?: return
        if (mute) {
            active.volume = 0f
        } else if (active.isPlaying) {
            fadeJob = scope.launch {
                fadeVolume(active, targetVolume = 1f, durationMs = 320L)
            }
        }
    }

    /**
     * Switches to [rawUri] with a perceptual squared crossfade. Existing audio
     * fades out in its own coroutine so rapid taps never leak or cancel a fade.
     */
    fun play(
        rawUri: String,
        fadeInMs: Long = RecapMotion.AUDIO_FADE_IN_MS,
        initialDelayMs: Long = 0L
    ) {
        if (released || rawUri == currentUri) return
        currentUri = rawUri
        fadeJob?.cancel()
        loadJob?.cancel()

        val delayBeforeInit = if (!hasPlayedOnce) initialDelayMs else 0L
        hasPlayedOnce = true

        val previous = player
        player = null
        previous?.let { retire(it, RecapMotion.AUDIO_CROSSFADE_OUT_MS) }

        loadJob = scope.launch {
            if (delayBeforeInit > 0L) {
                delay(delayBeforeInit)
                if (released || currentUri != rawUri) return@launch
            }
            val (item, factory) = resolveMedia(rawUri) ?: return@launch
            if (released || currentUri != rawUri) return@launch

            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(4_000, 10_000, 500, 1_000)
                .setTargetBufferBytes(2 * 1024 * 1024)
                .build()

            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            val exo = runCatching {
                val builder = ExoPlayer.Builder(context)
                    .setLoadControl(loadControl)
                if (factory != null) {
                    builder.setMediaSourceFactory(DefaultMediaSourceFactory(factory))
                }
                builder.build().apply {
                    // Never request audio focus here: main player is paused by RecapStoryDialog
                    // and taking focus would block it from resuming cleanly on dismiss.
                    setAudioAttributes(attrs, false)
                    repeatMode = Player.REPEAT_MODE_ONE
                    volume = 0f
                    setMediaItem(item)
                    prepare()
                    playWhenReady = !paused
                }
            }.getOrNull() ?: return@launch

            if (released || currentUri != rawUri) {
                exo.release()
                return@launch
            }

            player = exo
            // Wait until ExoPlayer actually starts outputting frames before starting the fade-in
            // so slow buffering never swallows the ramp and leaves audio stuck silent at volume 0.
            while (!exo.isPlaying) {
                if (released || currentUri != rawUri || exo.playerError != null) return@launch
                delay(40L)
            }
            if (!muted) {
                fadeJob = scope.launch {
                    fadeVolume(exo, targetVolume = 1f, durationMs = fadeInMs)
                }
            }
        }
    }

    fun stop(fadeOutMs: Long = RecapMotion.AUDIO_FADE_OUT_MS) {
        currentUri = null
        loadJob?.cancel()
        fadeJob?.cancel()
        val active = player ?: return
        player = null
        retire(active, fadeOutMs)
    }

    fun release() {
        released = true
        currentUri = null
        loadJob?.cancel()
        fadeJob?.cancel()
        runCatching { player?.release() }
        player = null
    }

    private suspend fun resolveMedia(rawUri: String): Pair<MediaItem, DataSource.Factory?>? {
        val factory = dataSourceFactory
        if (factory != null) {
            return MediaItem.fromUri(Uri.parse(rawUri)) to factory
        }
        val parsed = Uri.parse(rawUri)
        if (parsed.scheme.equals("innertube", ignoreCase = true)) {
            val videoId = parsed.host?.takeIf { it.isNotBlank() }
                ?: parsed.schemeSpecificPart.removePrefix("//").substringBefore('?').substringBefore('/')
            val resolvedUrl = withContext(Dispatchers.IO) {
                YouTubeMusic.getStreamUrl(videoId = videoId).getOrNull()
            } ?: return null
            return MediaItem.fromUri(Uri.parse(resolvedUrl)) to null
        }
        return MediaItem.fromUri(parsed) to null
    }

    private fun retire(exo: ExoPlayer, fadeOutMs: Long) {
        scope.launch {
            try {
                if (exo.volume > 0.005f && !muted) {
                    fadeVolume(exo, targetVolume = 0f, durationMs = fadeOutMs)
                }
            } finally {
                runCatching { exo.release() }
            }
        }
    }

    private suspend fun fadeVolume(exo: ExoPlayer, targetVolume: Float, durationMs: Long) {
        val start = exo.volume
        val steps = (durationMs / 16L).coerceAtLeast(1L)
        val fadingIn = targetVolume > start
        for (i in 1..steps) {
            if (released) return
            if (fadingIn && muted) {
                exo.volume = 0f
                return
            }
            val t = i.toFloat() / steps.toFloat()
            val curve = if (fadingIn) {
                RecapMotion.perceptualFade(t, fadeIn = true)
            } else {
                1f - RecapMotion.perceptualFade(t, fadeIn = false)
            }
            exo.volume = (start + (targetVolume - start) * curve).coerceIn(0f, 1f)
            delay(16L)
        }
        exo.volume = if (fadingIn && muted) 0f else targetVolume.coerceIn(0f, 1f)
    }
}

/**
 * Syncs scene-aware background music snippets to the Music Recap story.
 * Audio stays continuous through Scene 4 and keeps looping cleanly on the final card / outro
 * until the user pauses, mutes, or dismisses the recap.
 */
@OptIn(UnstableApi::class)
@Composable
fun RecapAudioSyncEffect(
    audioUri: String?,
    dataSourceFactory: DataSource.Factory?,
    isHeld: Boolean,
    isMuted: Boolean,
    fadeOutMs: Long = RecapMotion.AUDIO_FADE_OUT_MS,
    initialDelayMs: Long = 0L
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestHeld by rememberUpdatedState(isHeld)

    val controller = remember(context) {
        RecapSnippetController(context, scope, dataSourceFactory)
    }

    LaunchedEffect(dataSourceFactory) {
        controller.updateDataSourceFactory(dataSourceFactory)
    }

    DisposableEffect(controller, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> controller.setPaused(true)
                Lifecycle.Event.ON_RESUME -> controller.setPaused(latestHeld)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }

    LaunchedEffect(controller, isHeld) {
        controller.setPaused(isHeld)
    }

    LaunchedEffect(controller, isMuted) {
        controller.setMuted(isMuted)
    }

    LaunchedEffect(controller, audioUri) {
        if (audioUri.isNullOrBlank()) {
            controller.stop(fadeOutMs)
        } else {
            controller.play(audioUri, initialDelayMs = initialDelayMs)
        }
    }
}
