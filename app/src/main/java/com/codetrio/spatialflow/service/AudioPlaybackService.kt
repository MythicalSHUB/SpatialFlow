@file:Suppress("DEPRECATION")

package com.codetrio.spatialflow.service

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.ui.graphics.asAndroidPath
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.telegram.toFormatTag
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.innertube.YouTubeMusic
import com.codetrio.spatialflow.data.innertube.InnerTubeXResolver
import com.codetrio.spatialflow.util.AudioFileManager
import com.codetrio.spatialflow.util.FFmpegCommandBuilder
import com.codetrio.spatialflow.util.PlaybackStateManager
import com.codetrio.spatialflow.util.SongDownloader
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

import com.codetrio.spatialflow.crossmix.CrossmixLength
import com.codetrio.spatialflow.crossmix.CrossmixMode
import com.codetrio.spatialflow.crossmix.CrossmixSettings
import com.codetrio.spatialflow.crossmix.CrossmixTempoMatch
import com.codetrio.spatialflow.crossmix.TransportEffect
import com.codetrio.spatialflow.crossmix.CrossmixAnalysisRepository
import com.codetrio.spatialflow.crossmix.audio.CrossmixClockSink
import com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor
import com.codetrio.spatialflow.crossmix.playback.CrossmixDirector
import com.codetrio.spatialflow.crossmix.playback.TransportTransitions
import com.codetrio.spatialflow.service.automix.AutoMixTransitionWindow
import com.codetrio.spatialflow.service.automix.AutoMixUiState
import kotlinx.coroutines.withTimeout

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class AudioPlaybackService : MediaSessionService() {

    @Inject
    lateinit var cacheDataSourceFactory: androidx.media3.datasource.cache.CacheDataSource.Factory

    @Inject
    lateinit var playbackDataSourceFactory: com.codetrio.spatialflow.data.sourcepool.SchemeRoutingDataSource.Factory

    @Inject
    lateinit var streamRepository: com.codetrio.spatialflow.domain.repository.StreamRepository

    @Inject
    lateinit var lastFmScrobbleManager: com.codetrio.spatialflow.domain.lastfm.LastFmScrobbleManager

    companion object {
        private const val TAG = "AudioPlaybackService"
        
        const val ACTION_PLAY = "com.codetrio.spatialflow.ACTION_PLAY"
        const val ACTION_PAUSE = "com.codetrio.spatialflow.ACTION_PAUSE"
        const val ACTION_PREVIOUS = "com.codetrio.spatialflow.ACTION_PREVIOUS"
        const val ACTION_NEXT = "com.codetrio.spatialflow.ACTION_NEXT"
        const val ACTION_TOGGLE_LOOP = "com.codetrio.spatialflow.ACTION_TOGGLE_LOOP"
        const val ACTION_CYCLE_PLAYBACK_MODE = "com.codetrio.spatialflow.ACTION_CYCLE_PLAYBACK_MODE"
        const val ACTION_TOGGLE_FAV = "com.codetrio.spatialflow.ACTION_TOGGLE_FAV"
        const val ACTION_DUMP_BIT_PERFECT_DIAGNOSTICS = "com.codetrio.spatialflow.ACTION_DUMP_BIT_PERFECT_DIAGNOSTICS"
        const val ACTION_MEDIA_NOTIFICATION_DISMISSED = "com.codetrio.spatialflow.ACTION_MEDIA_NOTIFICATION_DISMISSED"
        const val ACTION_TEST_CROSSMIX = "com.codetrio.spatialflow.ACTION_TEST_CROSSMIX"
        const val EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT = "com.codetrio.spatialflow.EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT"

        fun testCrossmix(context: Context) {
            val intent = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_TEST_CROSSMIX
            }
            context.startService(intent)
        }

        private const val PREFS_NAME = "AppSettings"
        private const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        private const val KEY_CROSSFADE_DURATION = "crossfade_duration"
        private const val KEY_AUDIO_FOCUS = "audio_focus"
        private const val KEY_DISCONNECT_ACTION = "disconnect_action"
        private const val KEY_RESUME_ON_CONNECT = "resume_on_connect"
        const val KEY_AUTOMIX_ENABLED = "automix_enabled"

        val CMD_TOGGLE_LOOP = SessionCommand(ACTION_TOGGLE_LOOP, Bundle.EMPTY)
        val CMD_CYCLE_PLAYBACK_MODE = SessionCommand(ACTION_CYCLE_PLAYBACK_MODE, Bundle.EMPTY)
        val CMD_TOGGLE_FAV = SessionCommand(ACTION_TOGGLE_FAV, Bundle.EMPTY)

        @Volatile
        var currentInstance: AudioPlaybackService? = null
            internal set

        internal fun computeCrossfadeDurationMs(
            crossfadeEnabled: Boolean,
            crossfadeMode: String,
            configuredDurationSec: Float,
            isBitPerfect: Boolean
        ): Int = CrossfadeGuard.computeCrossfadeDurationMs(
            crossfadeEnabled = crossfadeEnabled,
            crossfadeMode = crossfadeMode,
            configuredDurationSec = configuredDurationSec,
            isBitPerfect = isBitPerfect
        )

        internal fun shouldExecuteCrossfade(
            crossfadeDurationMs: Int,
            isBitPerfectProvider: () -> Boolean,
            onBypassed: (() -> Unit)? = null
        ): Boolean = CrossfadeGuard.shouldExecuteCrossfade(
            crossfadeDurationMs = crossfadeDurationMs,
            isBitPerfectProvider = isBitPerfectProvider,
            onBypassed = onBypassed
        )

        fun dumpBitPerfectDiagnostics(): String {
            return currentInstance?.logBitPerfectDiagnostics() ?: buildString {
                val src = com.codetrio.spatialflow.service.dac.UsbDacManager.liveSourceStats.value
                val runtime = com.codetrio.spatialflow.service.dac.UsbDacManager.runtimeState.value
                val result = runtime.bitPerfectResult
                val dacState = com.codetrio.spatialflow.service.dac.UsbDacManager.liveDacStats.value
                appendLine("========== SpatialFlow Bit-Perfect Diagnostics ==========")
                appendLine("Active Track: Service not active / No track playing")
                appendLine("Source Format:")
                appendLine("  sampleRate: ${src.sampleRateHz}")
                appendLine("  bitDepth: ${src.bitDepth}")
                appendLine("  channelCount: ${src.channelCount}")
                appendLine("  mimeType: ${src.mimeType}")
                appendLine("BitPerfectResult: $result")
                appendLine("Connected Hardware: ${dacState.deviceName} (isUsbDac=${dacState.isUsbDac})")
                appendLine("Mixer Mode: ${dacState.mixerModeSummary}")
                appendLine("Active Output Rate: ${runtime.outputSampleRate} Hz (${runtime.outputBitDepth}-bit)")
                appendLine("--- adb dumpsys command (active track extraction) ---")
                appendLine("Command: adb shell dumpsys audio")
                appendLine("Alternative: adb shell dumpsys media.audio_flinger")
                appendLine("--- Sink AudioTrack Format ---")
                appendLine("output format not accessible via Media3")
                appendLine("=========================================================")
            }.also { Log.i(TAG, it) }
        }
    }

    private val binder: IBinder = LocalBinder()
    private val serviceScope = MainScope()
    internal lateinit var playerManager: CrossfadePlayerManager
    internal val player: ExoPlayer get() = playerManager.player

    private var remoteCastPlayer: androidx.media3.cast.RemoteCastPlayer? = null
    @Volatile
    var isCastSessionActive: Boolean = false
        private set
    private var castLoadGeneration: Long = 0L
    private val _activePlayerFlow = MutableStateFlow<Player?>(null)
    val activePlayerFlow: StateFlow<Player?> = _activePlayerFlow.asStateFlow()
    internal val activeMediaPlayer: Player
        get() = if (isCastSessionActive) remoteCastPlayer ?: player else player

    fun getActivePlaybackPositionMs(): Long {
        return if (isCastSessionActive) {
            try {
                remoteCastPlayer?.currentPosition?.coerceAtLeast(0L)
                    ?: (viewModel?.currentPosition?.value?.toLong() ?: 0L)
            } catch (_: Throwable) {
                viewModel?.currentPosition?.value?.toLong() ?: 0L
            }
        } else if (::playerManager.isInitialized) {
            player.currentPosition.coerceAtLeast(0L)
        } else {
            0L
        }
    }

    fun getActivePlaybackDurationMs(): Long {
        if (!isCastSessionActive && !::playerManager.isInitialized) return 0L
        return try {
            activeMediaPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    fun onCastVideoModeChanged(enabled: Boolean) {
        if (!isCastSessionActive) return
        if (!com.codetrio.spatialflow.service.cast.CastManager.hasVideoOutCapabilityNow()) return
        val rPlayer = remoteCastPlayer ?: return
        val song = currentSong ?: viewModel?.currentSong?.value
        val pos = try { rPlayer.currentPosition.coerceAtLeast(0L) } catch (_: Throwable) { 0L }
        val wasPlaying = try { rPlayer.playWhenReady || rPlayer.isPlaying } catch (_: Throwable) { false }
        val repeat = try { rPlayer.repeatMode } catch (_: Throwable) { Player.REPEAT_MODE_OFF }
        val shuffle = try { rPlayer.shuffleModeEnabled } catch (_: Throwable) { serviceShuffleEnabled }
        loadTrackIntoRemoteCast(
            song = song,
            fallbackUri = originalSourceUri ?: currentSourceUri ?: song?.contentUri,
            positionMs = pos,
            autoPlay = wasPlaying,
            repeatMode = repeat,
            shuffleEnabled = shuffle,
            preferVideo = enabled
        )
    }

    private val castMediaItemConverter by lazy {
        com.codetrio.spatialflow.service.cast.SpatialCastMediaItemConverter(
            resolvedStreamUriProvider = { mediaId ->
                val cur = currentSong ?: viewModel?.currentSong?.value
                val fromCurrent = if (cur != null && cur.id.toString() == mediaId) {
                    currentSourceUri?.takeIf {
                        com.codetrio.spatialflow.service.cast.SpatialCastMediaItemConverter.isCastableUri(it)
                    }
                } else null
                fromCurrent ?: queuePreloader.getResolvedUriByVideoId(mediaId) ?: run {
                    val songIdLong = mediaId.toLongOrNull()
                    if (songIdLong != null) queuePreloader.getResolvedUri(songIdLong) else null
                }
            },
            resolvedArtworkUriProvider = { mediaId ->
                val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
                val matched = songs.firstOrNull { it.id.toString() == mediaId || it.videoId == mediaId }
                    ?: currentSong?.takeIf { it.id.toString() == mediaId || it.videoId == mediaId }
                matched?.thumbnailUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.toUri()
            }
        )
    }

    val isPlaybackActuallyPlaying: Boolean
        get() = if (isCastSessionActive) {
            remoteCastPlayer?.let { it.playWhenReady && it.playbackState == Player.STATE_READY } == true
        } else if (::playerManager.isInitialized) {
            player.playWhenReady && player.playbackState == Player.STATE_READY
        } else false

    private var mediaSession: MediaSession? = null
    internal var viewModel: PlayerSharedViewModel? = null
    private lateinit var handler: Handler
    private lateinit var progressUpdateRunnable: Runnable
    private val effectsExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val appSettings by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }
    private var viewModelObservationJob: Job? = null
    private var persistenceJob: Job? = null
    private var lastPersistedMs: Long = 0L
    private var cachedAudioFormat: String = ""

    val queuePreloader by lazy {
        QueuePreloader(applicationContext, cacheDataSourceFactory, serviceScope)
    }

    val artworkPreloader by lazy {
        com.codetrio.spatialflow.util.ArtworkPreloader(applicationContext, serviceScope)
    }

    val hapticManager by lazy {
        com.codetrio.spatialflow.util.PlayerHapticManager(applicationContext)
    }

    val visualizerTap by lazy {
        com.codetrio.spatialflow.service.dac.PlaybackVisualizerTap(applicationContext, hapticManager)
    }

    val liveManager by lazy {
        com.codetrio.spatialflow.service.live.SpatialFlowLiveManager(applicationContext)
    }

    fun cancelInFlightLoads() {
        resolveJob?.cancel()
        cancelBufferStallWatchdog()
        resolveTargetSongId = null
        setProcessingState(false)
        preloadJob?.cancel()
        queuePreloader.cancel()
        artworkPreloader.cancel()
    }

    private var artworkRequestToken: Long = 0L
    private var artworkPrepareToken: Long = 0L
    private var activeArtworkDisposable: coil.request.Disposable? = null
    private var activeArtworkUrl: String? = null
    private var currentArtworkIdentity: String? = null
    private val streamRetryAttempts = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val watchdogRetryAttempts = java.util.concurrent.ConcurrentHashMap<String, Int>()
    @Volatile private var consecutivePlaybackFailures: Int = 0
    @Volatile private var currentPlaybackError: String? = null
    @Volatile private var playbackFlowStartMs: Long = 0L
    private var isUpdatingMetadataOnly: Boolean = false
    private var originalServicePlaylist: List<SongItem>? = null

    private val serviceSkipDebouncer by lazy {
        SkipDebouncer(
            scope = serviceScope,
            debounceMs = 150L,
            onInstantMetadataUpdate = { targetIdx ->
                val songs = servicePlaylist
                if (targetIdx in songs.indices) {
                    val song = songs[targetIdx]
                    serviceCurrentIndex = targetIdx
                    currentSong = song
                    currentSongName = song.title
                    currentArtist = song.artist
                }
            },
            onCancelInFlightLoads = { cancelInFlightLoads() },
            onCommitSkip = { targetIdx -> playSongAtIndex(targetIdx) }
        )
    }

    private fun handleExternalSkip(next: Boolean) {
        val vm = viewModel
        if (vm != null) {
            if (next) vm.playNextSong(force = true, fromUser = true) else vm.playPreviousSong()
            return
        }
        val songs = servicePlaylist
        if (songs.isEmpty()) return
        if (!next) {
            val pos = activeMediaPlayer.currentPosition
            if (pos > 3000L) {
                activeMediaPlayer.seekTo(0)
                return
            }
            serviceSkipDebouncer.skipPrevious(serviceCurrentIndex, songs.size) { baseIdx ->
                val prev = baseIdx - 1
                if (prev < 0) {
                    if (serviceRepeatMode == PlayerSharedViewModel.REPEAT_ALL) songs.size - 1 else 0
                } else prev
            }
        } else {
            serviceSkipDebouncer.skipNext(serviceCurrentIndex, songs.size) { baseIdx ->
                val nextIdx = baseIdx + 1
                if (nextIdx >= songs.size) {
                    if (serviceRepeatMode == PlayerSharedViewModel.REPEAT_ALL || serviceRepeatMode == PlayerSharedViewModel.REPEAT_ONE) 0 else baseIdx
                } else nextIdx
            }
        }
    }

    private var notificationProvider: SpatialFlowMediaNotificationProvider? = null
    private val favoritesManager by lazy { com.codetrio.spatialflow.util.FavoritesManager(this) }

    // Scalar state tracking for notification deduplication (Artwork / Notification Memory Rule)
    private var lastNotifTitle: String? = null
    private var lastNotifArtist: String? = null
    private var lastNotifArtworkIdentity: String? = null
    private var lastNotifIsPlaying: Boolean? = null
    private var lastNotifRepeatMode: Int? = null
    private var lastNotifShuffleState: Boolean? = null
    private var lastNotifIsFav: Boolean? = null

    private var currentSourceUri: Uri? = null
    private var originalSourceUri: Uri? = null
    private var preUpgradeFallbackUri: Uri? = null
    private var preUpgradeFormatTag: String? = null
    private var preUpgradeProvider: String? = null
    private var pendingUpgradeUrl: String? = null
    private var pendingUpgradeVideoId: String? = null
    private var isProcessing = false
    private var isNextSongPreCached = false
    var currentSong: SongItem? = null
        private set
    private var currentSongName = "SpatialFlow"
    private var currentArtist = "Unknown Artist"
    private var currentAlbumArt: Bitmap? = null
    private var notificationAlbumArt: Bitmap? = null
    private var currentlyLoadedPath: String? = null
    private var shouldAutoPlay = false
    private var pendingSeekPos: Long = -1
    
    // Instant cancellation of stale stream resolutions — prevents race conditions on rapid clicks
    private var resolveJob: Job? = null
    // Track the unique song ID that the current resolution is targeting
    private var resolveTargetSongId: String? = null
    private var isFetchingRelatedProactively = false

    private lateinit var telemetryManager: com.codetrio.spatialflow.data.innertube.YouTubeTelemetryManager

    private var audioFocusEnabled = true
    @Volatile internal var hapticPauseInBackground = true
    private var autoplayEnabled = true
    private var disconnectAction = "pause"
    private var resumeOnConnect = false
    private var audioDeviceReceiver: BroadcastReceiver? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wasPausedByFocusLoss = false
    private var audioManager: AudioManager? = null

    // Short-lived WakeLock strictly for pre-prepare async URL resolution (active playback uses ExoPlayer.setWakeMode)
    private var resolveWakeLock: PowerManager.WakeLock? = null

    internal fun acquireResolutionWakeLock() {
        try {
            if (resolveWakeLock == null) {
                val pm = getSystemService(POWER_SERVICE) as? PowerManager
                resolveWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SpatialFlow:ResolveWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (resolveWakeLock?.isHeld != true) {
                resolveWakeLock?.acquire(60_000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to acquire resolution WakeLock: ${e.message}")
        }
    }

    internal fun releaseResolutionWakeLock() {
        try {
            if (resolveWakeLock?.isHeld == true) {
                resolveWakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing resolution WakeLock: ${e.message}")
        }
    }

    // --- Autonomous Service-Side Queue & Playback State ---
    var servicePlaylist: List<SongItem> = emptyList()
        private set
    var serviceCurrentIndex: Int = -1
        private set
    var serviceRepeatMode: Int = PlayerSharedViewModel.REPEAT_OFF
        private set
    var serviceShuffleEnabled: Boolean = false
        private set
    var serviceAutoplayEnabled: Boolean = true
        private set
    private var nextPredictedShuffleIndex: Int = -1
    private val servicePlayedShuffledIds = mutableSetOf<Long>()
    private val shuffleRandom = java.util.Random()
    var currentQueueStrategy: com.codetrio.spatialflow.player.queue.Queue? = null

    fun setServicePlaylist(songs: List<SongItem>, currentIndex: Int = -1, queue: com.codetrio.spatialflow.player.queue.Queue? = null) {
        servicePlaylist = songs
        originalServicePlaylist = null
        if (currentIndex in songs.indices) {
            serviceCurrentIndex = currentIndex
        }
        if (queue != null) {
            currentQueueStrategy = queue
        }
        nextPredictedShuffleIndex = -1
    }

    private fun applyServiceShuffleOrder(enabled: Boolean) {
        serviceShuffleEnabled = enabled
        val active = activeMediaPlayer
        if (active.shuffleModeEnabled != enabled) {
            active.shuffleModeEnabled = enabled
        }
        val list = servicePlaylist
        if (list.isEmpty()) return
        val curIdx = serviceCurrentIndex.takeIf { it in list.indices } ?: 0
        val current = list[curIdx]
        if (enabled) {
            if (originalServicePlaylist == null) {
                originalServicePlaylist = list
            }
            val rest = list.toMutableList().apply { removeAt(curIdx) }
            rest.shuffle(shuffleRandom)
            servicePlaylist = listOf(current) + rest
            serviceCurrentIndex = 0
        } else {
            val orig = originalServicePlaylist
            if (orig != null) {
                val restoredIdx = orig.indexOfFirst { it.id == current.id }.takeIf { it >= 0 } ?: 0
                servicePlaylist = orig
                serviceCurrentIndex = restoredIdx
                originalServicePlaylist = null
            }
        }
        nextPredictedShuffleIndex = -1
        refreshNativeQueue()
    }

    fun addSongsToServicePlaylist(newSongs: List<SongItem>) {
        if (newSongs.isEmpty()) return
        val current = servicePlaylist.toMutableList()
        val existingIds = current.map { it.id }.toSet()
        val unique = newSongs.filter { it.id !in existingIds }
        if (unique.isEmpty()) return
        current.addAll(unique)
        servicePlaylist = current
        viewModel?.let { vm ->
            val vmList = vm.songList.value
            val vmIds = vmList.map { it.id }.toSet()
            val forVm = unique.filter { it.id !in vmIds }
            if (forVm.isNotEmpty()) {
                vm.addSongsToQueue(forVm)
            }
        }
        refreshNativeQueue()
    }

    fun peekNextSongIndex(ignoreRepeatOne: Boolean = false): Int {
        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
        if (songs.isEmpty()) return -1

        if (!ignoreRepeatOne && serviceRepeatMode == PlayerSharedViewModel.REPEAT_ONE) {
            return if (serviceCurrentIndex in songs.indices) serviceCurrentIndex else 0
        }

        if (serviceShuffleEnabled && songs.size > 1) {
            val next = serviceCurrentIndex + 1
            return if (next >= songs.size) {
                if (serviceRepeatMode == PlayerSharedViewModel.REPEAT_ALL || (ignoreRepeatOne && serviceRepeatMode == PlayerSharedViewModel.REPEAT_ONE)) 0 else -1
            } else {
                next
            }
        }

        val next = serviceCurrentIndex + 1
        return if (next >= songs.size) {
            if (serviceRepeatMode == PlayerSharedViewModel.REPEAT_ALL || (ignoreRepeatOne && serviceRepeatMode == PlayerSharedViewModel.REPEAT_ONE)) 0 else -1
        } else next
    }

    fun checkQueueAndFetchMore() {
        if (!serviceAutoplayEnabled) return
        val queue = currentQueueStrategy
        val currentIdx = serviceCurrentIndex
        val listSize = servicePlaylist.size

        if (queue != null && listSize - currentIdx <= 5 && queue.hasNextPage()) {
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val nextItems = queue.nextPage()
                    if (nextItems.isNotEmpty()) {
                        withContext(Dispatchers.Main) {
                            if (serviceAutoplayEnabled) {
                                addSongsToServicePlaylist(nextItems)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to fetch next queue page in service", e)
                }
            }
        } else if (listSize - currentIdx <= 3 && (queue == null || !queue.hasNextPage()) && serviceAutoplayEnabled) {
            fetchAutoplayContinuation()
        }
    }

    private var isServiceFetchingRadio = false

    fun fetchAutoplayContinuation(onComplete: ((Boolean) -> Unit)? = null) {
        if (!serviceAutoplayEnabled || isServiceFetchingRadio) {
            onComplete?.invoke(false)
            return
        }
        val songForRadio = currentSong ?: servicePlaylist.lastOrNull() ?: return
        if (songForRadio.videoId.isNullOrEmpty()) {
            onComplete?.invoke(false)
            return
        }

        isServiceFetchingRadio = true
        serviceScope.launch(Dispatchers.IO) {
            try {
                val radioQueue = com.codetrio.spatialflow.player.queue.YouTubeQueue.radio(songForRadio)
                currentQueueStrategy = radioQueue
                val status = radioQueue.getInitialStatus()
                val existingIds = servicePlaylist.mapNotNull { it.videoId }.toSet()
                val newItems = status.items.filter { it.videoId != null && it.videoId !in existingIds }
                withContext(Dispatchers.Main) {
                    if (newItems.isNotEmpty() && serviceAutoplayEnabled) {
                        addSongsToServicePlaylist(newItems)
                        onComplete?.invoke(true)
                    } else {
                        onComplete?.invoke(false)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to fetch radio autoplay continuation in service", e)
                withContext(Dispatchers.Main) { onComplete?.invoke(false) }
            } finally {
                isServiceFetchingRadio = false
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                Log.d(TAG, "Audio focus GAIN: wasPausedByFocusLoss=$wasPausedByFocusLoss")
                if (!isCrossfading && !transportTransitions.isFading) {
                    player.volume = currentBaseVolume
                }
                if (wasPausedByFocusLoss) {
                    wasPausedByFocusLoss = false
                    play()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d(TAG, "Audio focus LOSS: pausing playback")
                wasPausedByFocusLoss = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.d(TAG, "Audio focus LOSS_TRANSIENT: pausing playback")
                if (player.isPlaying || (nextPlayer?.isPlaying == true)) {
                    wasPausedByFocusLoss = true
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                Log.d(TAG, "Audio focus LOSS_TRANSIENT_CAN_DUCK: ducking volume")
                if (isBitPerfectNow()) {
                    return@OnAudioFocusChangeListener
                }
                if (player.isPlaying) {
                    player.volume = currentBaseVolume * 0.2f
                }
                if (nextPlayer?.isPlaying == true) {
                    nextPlayer?.volume = currentBaseVolume * 0.2f
                }
            }
        }
    }


    private var equalizerEffect: Equalizer?
        get() = if (::playerManager.isInitialized) playerManager.equalizerEffect else null
        set(value) { if (::playerManager.isInitialized) playerManager.equalizerEffect = value }
    private var bassBoostEffect: BassBoost?
        get() = if (::playerManager.isInitialized) playerManager.bassBoostEffect else null
        set(value) { if (::playerManager.isInitialized) playerManager.bassBoostEffect = value }
    private var loudnessEnhancer: LoudnessEnhancer?
        get() = if (::playerManager.isInitialized) playerManager.loudnessEnhancer else null
        set(value) { if (::playerManager.isInitialized) playerManager.loudnessEnhancer = value }
    private var lastEffectsSessionId: Int
        get() = if (::playerManager.isInitialized) playerManager.lastEffectsSessionId else -1
        set(value) { if (::playerManager.isInitialized) playerManager.lastEffectsSessionId = value }

    private val mainProcessor get() = playerManager.mainProcessor
    private val nextProcessor get() = playerManager.nextProcessor

    private var crossfadeDurationMs: Int
        get() = if (::playerManager.isInitialized) playerManager.crossfadeDurationMs else 0
        set(value) { if (::playerManager.isInitialized) playerManager.crossfadeDurationMs = value }
    private val isCrossfading: Boolean
        get() = if (::playerManager.isInitialized) playerManager.isCrossfading else false
    private val crossfadeNextSongStarted: Boolean
        get() = if (::playerManager.isInitialized) playerManager.crossfadeNextSongStarted else false
    private val nextPlayer: ExoPlayer?
        get() = if (::playerManager.isInitialized) playerManager.nextPlayer else null

    private var currentBaseVolume: Float
        get() = if (::playerManager.isInitialized) playerManager.currentBaseVolume else 1.0f
        set(value) { if (::playerManager.isInitialized) playerManager.currentBaseVolume = value }
    private var rawBaseVolume: Float = 1.0f

    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var preloadJob: Job? = null
    private var lastPreloadNextSongId: Long? = null
    private var lastPreloadRequestedAtMs: Long = 0L

    private var is8DEnabled = false
    private var hasProcessed8D = false
    private var reverbIntensity = 1.0f

    // --- SpatialFlow Crossmix & Transition Engine ---
    val playerCrossmixProcessors = java.util.WeakHashMap<Player, CrossmixTransitionAudioProcessor>()
    val crossmixStatus = kotlinx.coroutines.flow.MutableStateFlow("")
    val crossmixAnalysisRepository by lazy { CrossmixAnalysisRepository(this) { playbackDataSourceFactory } }
    val crossmixDirector by lazy { CrossmixDirector(serviceScope, CrossmixHost(), crossmixAnalysisRepository) }
    val transportTransitions by lazy { TransportTransitions({ serviceScope }, TransportHost()) }

    var crossmixMode: CrossmixMode = CrossmixMode.OFF
    var crossmixStyle: String = "auto"
    var crossmixLength: CrossmixLength = CrossmixLength.MEDIUM
    var crossmixTempoMatch: CrossmixTempoMatch = CrossmixTempoMatch.OFF
    var crossmixAlwaysMix: Boolean = false
    var crossmixStunts: Boolean = false
    var crossfadeGapless: Boolean = true
    var transportEffect: TransportEffect = TransportEffect.OFF

    val crossmixSettings: CrossmixSettings get() = CrossmixSettings(
        length = crossmixLength,
        tempoMatch = crossmixTempoMatch,
        style = if (crossmixStyle.equals("auto", ignoreCase = true)) null else com.codetrio.spatialflow.crossmix.CrossmixStyle.entries.firstOrNull { it.name.equals(crossmixStyle, ignoreCase = true) },
        stunts = crossmixStunts,
        alwaysMix = crossmixAlwaysMix
    )


    private fun setProcessingState(processing: Boolean) {
        this.isProcessing = processing
        viewModel?.postIsProcessing(processing)
    }

    private fun setPlaybackErrorState(message: String?) {
        this.currentPlaybackError = message
        viewModel?.postPlaybackError(message)
    }

    private var bufferStallWatchdogJob: Job? = null
    private val rebufferDetector = RollingRebufferDetector()
    private var hasReachedReadyForTrack: Boolean = false
    private var pendingPreloadRunnable: Runnable? = null

    private fun isOnlineUri(uri: Uri?): Boolean {
        val scheme = uri?.scheme ?: return false
        return scheme == "http" || scheme == "https" || scheme == "innertube" || scheme == "tidal-dash" || scheme == "deezer"
    }

    private fun cancelScheduledPreload() {
        pendingPreloadRunnable?.let { handler.removeCallbacks(it) }
        pendingPreloadRunnable = null
    }

    private fun failoverFromThrottledStream(host: String?, reason: String) {
        val curUri = currentSourceUri ?: return
        val scheme = curUri.scheme
        if (scheme != "http" && scheme != "https") return
        val targetHost = host?.ifBlank { null } ?: curUri.host.orEmpty()
        if (targetHost.isBlank()) return

        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady
        val failedUrl = curUri.toString()

        Log.w(TAG, "[PLAYBACK_STEP] Failing over throttled stream host=$targetHost reason=$reason pos=${resumePos}ms")
        com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.markHostThrottled(targetHost)
        com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.markUrlFailed(failedUrl)
        cancelBufferStallWatchdog()
        cancelScheduledPreload()

        // 1. Prefer immediate rollback to pre-upgrade stream if this track was hot-swapped to lossless
        val rollbackUri = preUpgradeFallbackUri
        val rollbackVid = pendingUpgradeVideoId
        if (rollbackUri != null && (pendingUpgradeUrl == null || pendingUpgradeUrl == failedUrl)) {
            val origFmt = preUpgradeFormatTag.orEmpty()
            val origProv = preUpgradeProvider.orEmpty()
            clearUpgradeRollbackState()
            if (rollbackVid != null) {
                com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(rollbackVid)
                if (origFmt.isNotBlank()) YouTubeMusic.setResolvedFormatTag(rollbackVid, origFmt)
                if (origProv.isNotBlank()) YouTubeMusic.setResolvedProvider(rollbackVid, origProv)
            }
            setResolvedStreamFormat(origFmt)
            setResolvedStreamProvider(origProv)
            invalidateAudioFormatCache()
            viewModel?.updatePlaybackFormat(origFmt)
            viewModel?.updatePlaybackProvider(origProv)
            currentSourceUri = rollbackUri
            hasReachedReadyForTrack = false
            val idx = player.currentMediaItemIndex.coerceAtLeast(0)
            val rollbackItem = buildMediaItem(rollbackUri)
            if (player.mediaItemCount > 0 && idx in 0 until player.mediaItemCount) {
                player.replaceMediaItem(idx, rollbackItem)
            } else {
                player.setMediaItem(rollbackItem)
            }
            player.seekTo(idx, resumePos)
            StreamingDiagnostics.onTrackStarted(
                isOnline = isOnlineUri(rollbackUri),
                label = "${currentSongName.ifBlank { rollbackUri.host ?: "unknown" }} (failover_rollback)"
            )
            player.prepare()
            if (wasPlaying) player.play()
            com.codetrio.spatialflow.ui.SnackbarController.showMessage(
                "Switched from slow server to ${origFmt.ifBlank { "standard audio" }}"
            )
            return
        }

        // 2. Otherwise invalidate cached lossless & YouTube stream URL and re-resolve via originalSourceUri
        val song = this@AudioPlaybackService.currentSong ?: viewModel?.currentSong?.value
        val vid = getCurrentVideoId() ?: originalSourceUri?.takeIf { it.scheme == "innertube" }?.host ?: song?.videoId
        if (!vid.isNullOrBlank()) {
            com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(vid)
            YouTubeMusic.invalidateStreamCache(vid)
        }
        song?.id?.let { queuePreloader.invalidate(it) }
        val reloadUri = originalSourceUri ?: song?.contentUri ?: return
        if (reloadUri.toString() == failedUrl) {
            Log.w(TAG, "[PLAYBACK_STEP] Cannot failover: reloadUri matches failedUrl ($targetHost)")
            return
        }
        com.codetrio.spatialflow.ui.SnackbarController.showMessage("Slow server detected — switching mirror...")
        loadAndPlay(reloadUri, resumePos)
    }

    private fun startBufferStallWatchdog() {
        bufferStallWatchdogJob?.cancel()
        val activeUri = currentSourceUri
        val watchUri = originalSourceUri ?: activeUri
        val watchHost = activeUri?.host.orEmpty()
        val watchKey = watchUri?.host ?: watchUri?.toString().orEmpty()
        val isHttpStream = activeUri?.scheme == "http" || activeUri?.scheme == "https"
        val stallStartMs = android.os.SystemClock.elapsedRealtime()
        bufferStallWatchdogJob = serviceScope.launch {
            var lastBufferedPos = player.bufferedPosition
            var slowExtensions = 0
            while (isActive) {
                delay(4000L)
                if (!isActive || player.playbackState != Player.STATE_BUFFERING || !player.playWhenReady) {
                    return@launch
                }

                val elapsedStallMs = android.os.SystemClock.elapsedRealtime() - stallStartMs
                val currentBuffered = player.bufferedPosition
                val madeProgress = currentBuffered > lastBufferedPos + 500L

                if (isHttpStream && elapsedStallMs >= 12_000L && !rebufferDetector.hasFailoverFired() &&
                    (StreamingDiagnostics.isBelowEstimatedBitrate(0.75) || !madeProgress) &&
                    rebufferDetector.markFailoverTriggered()
                ) {
                    failoverFromThrottledStream(watchHost, "watchdog_${elapsedStallMs}ms")
                    return@launch
                }

                // Do not wipe cache or restart if slow network is still making buffer progress before 12s
                if (madeProgress && slowExtensions < 2) {
                    slowExtensions++
                    Log.d(TAG, "[PLAYBACK_STEP] Watchdog slow network progress for $watchKey (+${currentBuffered - lastBufferedPos}ms buffered); waiting without cache wipe")
                    lastBufferedPos = currentBuffered
                    continue
                }

                if (elapsedStallMs < 8000L) {
                    continue
                }

                val resumePos = player.currentPosition.coerceAtLeast(0L)
                val attempt = watchdogRetryAttempts.getOrDefault(watchKey, 0) + 1
                if (attempt > 2) {
                    Log.e(TAG, "[PLAYBACK_STEP] Watchdog retry cap (2/2) exhausted for $watchKey at ${resumePos}ms -> surfacing Retry")
                    player.pause()
                    player.stop()
                    setProcessingState(false)
                    viewModel?.setIsPlaying(false)
                    setPlaybackErrorState("Buffering timed out. Tap Retry.")
                    return@launch
                }

                watchdogRetryAttempts[watchKey] = attempt
                Log.w(TAG, "[PLAYBACK_STEP] Watchdog stalled (#$attempt/2) for $watchKey at resumePos=${resumePos}ms")

                if (attempt >= 2 && watchUri?.scheme == "innertube" && watchKey.isNotBlank()) {
                    // Only evict stale stream URL on second stalled attempt
                    YouTubeMusic.invalidateStreamCache(watchKey)
                    com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(watchKey)
                    val targetSong = servicePlaylist.find { it.videoId == watchKey || it.id.toString() == watchKey }
                        ?: this@AudioPlaybackService.currentSong
                        ?: viewModel?.currentSong?.value
                    targetSong?.let { queuePreloader.invalidate(it.id) }
                }

                if (watchUri != null) {
                    loadAndPlay(watchUri, resumePos)
                } else {
                    setProcessingState(false)
                    setPlaybackErrorState("Playback stalled. Tap Retry.")
                }
                return@launch
            }
        }
    }

    private fun cancelBufferStallWatchdog() {
        bufferStallWatchdogJob?.cancel()
        bufferStallWatchdogJob = null
    }

    private val mainPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                liveManager.onPlaybackStarted()
            } else {
                liveManager.onPlaybackStopped()
            }
            syncVisualizerTap(isPlayingOverride = isPlaying)
            viewModel?.postIsPlaying(isPlaying)
            telemetryManager.onPlaybackStateChanged(isPlaying)
            if (::lastFmScrobbleManager.isInitialized) {
                lastFmScrobbleManager.onPlaybackStateChanged(isPlaying)
            }
            updateDiscordPresence(isPausedOverride = !isPlaying)
            com.codetrio.spatialflow.service.dac.UsbDacManager.setPlaybackActive(isPlaying)
            if (isPlaying) {
                handler.removeCallbacks(progressUpdateRunnable)
                handler.post(progressUpdateRunnable)
                startPersistenceJob()
            } else {
                handler.removeCallbacks(progressUpdateRunnable)
                persistenceJob?.cancel()
                persistenceJob = null
            }
            updateMediaSessionCustomLayout()
            refreshNotification()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            serviceShuffleEnabled = shuffleModeEnabled
            nextPredictedShuffleIndex = -1
            viewModel?.let { vm ->
                if (vm.isShuffleEnabled.value != shuffleModeEnabled) {
                    vm.setShuffleEnabled(shuffleModeEnabled)
                }
            }
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            // Only invalidate UI cache — resolvedStreamFormatTag stays intact.
            // getActiveAudioFormat() will re-derive from Tier 1 (resolved tag) first.
            invalidateAudioFormatCache()
            val fmt = getActiveAudioFormat()
            if (fmt.isNotEmpty()) viewModel?.updatePlaybackFormat(fmt)
        }

        @RequiresApi(Build.VERSION_CODES.O)
        override fun onPlaybackStateChanged(state: Int) {
            val stateName = when (state) {
                Player.STATE_IDLE -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"
                Player.STATE_ENDED -> "ENDED"
                else -> state.toString()
            }
            val elapsedMs = if (playbackFlowStartMs > 0L) System.currentTimeMillis() - playbackFlowStartMs else -1L
            Log.d(TAG, "[PLAYBACK_STEP] ExoPlayer state=$stateName playWhenReady=${player.playWhenReady} pos=${player.currentPosition}ms buffered=${player.bufferedPosition}ms totalElapsed=${elapsedMs}ms")

            val isPlayingState = player.playWhenReady && state == Player.STATE_READY
            viewModel?.postIsPlaying(isPlayingState)

            if (state == Player.STATE_BUFFERING) {
                setProcessingState(true)
                if (hasReachedReadyForTrack && player.playWhenReady && isOnlineUri(currentSourceUri) &&
                    (currentSourceUri?.scheme == "http" || currentSourceUri?.scheme == "https") &&
                    rebufferDetector.recordBufferingStall()
                ) {
                    failoverFromThrottledStream(currentSourceUri?.host, "repeated_buffering")
                    return
                }
                startBufferStallWatchdog()
            } else {
                cancelBufferStallWatchdog()
                if (state == Player.STATE_READY || state == Player.STATE_ENDED || state == Player.STATE_IDLE) {
                    setProcessingState(false)
                }
            }

            if (state == Player.STATE_READY) {
                hasReachedReadyForTrack = true
                consecutivePlaybackFailures = 0
                setPlaybackErrorState(null)
                viewModel?.setPlaybackReady(true)
                if (!isCrossfading && !transportTransitions.isFading && player.volume == 0f) {
                    Log.w(TAG, "[PLAYBACK_STEP] Unexpected player.volume==0f on STATE_READY; restoring base volume")
                    applyCurrentBaseVolume()
                }
                val activeVid = getCurrentVideoId()
                if (!activeVid.isNullOrEmpty()) {
                    streamRetryAttempts.remove(activeVid)
                    watchdogRetryAttempts.remove(activeVid)
                    if (com.codetrio.spatialflow.service.quality.QualityUpgradeManager.isPending(activeVid)) {
                        lookForBetterCopy(activeVid)
                    }
                }
                originalSourceUri?.toString()?.let { watchdogRetryAttempts.remove(it) }
                if (currentStreamContentLength > 0 && player.duration > 0) {
                    computeAndApplyRealBitrate(currentStreamContentLength, player.duration)
                }
                // Re-derive format from authoritative tag (Tier 1) or ExoPlayer (Tier 2)
                invalidateAudioFormatCache()
                val fmt = getActiveAudioFormat()
                if (fmt.isNotEmpty()) viewModel?.updatePlaybackFormat(fmt)
                if (pendingSeekPos >= 0) {
                    player.seekTo(pendingSeekPos)
                    pendingSeekPos = -1
                }
                initializeAudioEffectsSafe()
                updateDiscordPresence()

                if (crossmixMode == CrossmixMode.CROSSMIX && !isBitPerfectNow()) {
                    crossmixDirector.schedule()
                }
                
                // Preload next track strictly after current playback has buffered ahead safely (>=15s on online streams)
                cancelScheduledPreload()
                val targetUriForPreload = currentSourceUri
                fun schedulePreloadWhenBuffered(delayMs: Long) {
                    val runnable = Runnable {
                        if (player.playbackState == Player.STATE_READY && currentSourceUri == targetUriForPreload) {
                            val isOnline = isOnlineUri(currentSourceUri)
                            val bufferedAheadMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
                            val remainingMs = if (player.duration > 0L) (player.duration - player.currentPosition).coerceAtLeast(0L) else Long.MAX_VALUE
                            val nearEndFullyBuffered = remainingMs <= 15_000L && bufferedAheadMs >= (remainingMs - 1000L).coerceAtLeast(0L)
                            if (!isOnline || bufferedAheadMs >= 15_000L || nearEndFullyBuffered) {
                                pendingPreloadRunnable = null
                                preloadNextSongIntoQueue()
                            } else {
                                schedulePreloadWhenBuffered(3000L)
                            }
                        } else {
                            pendingPreloadRunnable = null
                        }
                    }
                    pendingPreloadRunnable = runnable
                    handler.postDelayed(runnable, delayMs)
                }
                schedulePreloadWhenBuffered(delayMs = 1500L)
            }
            
            if (state == Player.STATE_ENDED) {
                handlePlaybackCompleted()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            setProcessingState(false)
            cancelBufferStallWatchdog()
            val curUri = currentSourceUri
            Log.e(
                TAG,
                "[PLAYBACK_STEP] ExoPlayer onPlayerError code=${error.errorCodeName}(${error.errorCode}) host=${curUri?.host} c=${curUri?.getQueryParameter("c")} pos=${player.currentPosition}ms msg=${error.message}",
                error
            )

            // --- QUALITY UPGRADE ROLLBACK: if swapped lossless stream fails, restore pre-upgrade stream ---
            val failedUpgradeUrl = pendingUpgradeUrl
            val rollbackUri = preUpgradeFallbackUri
            val rollbackVid = pendingUpgradeVideoId
            if (failedUpgradeUrl != null && rollbackUri != null && curUri?.toString() == failedUpgradeUrl) {
                Log.w(TAG, "Upgraded stream failed (${error.errorCodeName}); rolling back to original stream $rollbackUri")
                com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.markUrlFailed(failedUpgradeUrl)
                rollbackVid?.let { com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(it) }
                val origFmt = preUpgradeFormatTag.orEmpty()
                val origProv = preUpgradeProvider.orEmpty()
                pendingUpgradeUrl = null
                preUpgradeFallbackUri = null
                preUpgradeFormatTag = null
                preUpgradeProvider = null
                pendingUpgradeVideoId = null
                if (rollbackVid != null && origFmt.isNotBlank()) YouTubeMusic.setResolvedFormatTag(rollbackVid, origFmt)
                if (rollbackVid != null && origProv.isNotBlank()) YouTubeMusic.setResolvedProvider(rollbackVid, origProv)
                setResolvedStreamFormat(origFmt)
                setResolvedStreamProvider(origProv)
                invalidateAudioFormatCache()
                viewModel?.updatePlaybackFormat(origFmt)
                viewModel?.updatePlaybackProvider(origProv)
                com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.notifyUpgradeFailed(
                    "Lossless stream failed; restored ${origFmt.ifBlank { "original audio" }}"
                )
                currentSourceUri = rollbackUri
                val currentPos = player.currentPosition.coerceAtLeast(0L)
                val wasPlaying = player.playWhenReady
                val idx = player.currentMediaItemIndex.coerceAtLeast(0)
                val rollbackItem = buildMediaItem(rollbackUri)
                if (player.mediaItemCount > 0 && idx in 0 until player.mediaItemCount) {
                    player.replaceMediaItem(idx, rollbackItem)
                } else {
                    player.setMediaItem(rollbackItem)
                }
                player.seekTo(idx, currentPos)
                player.prepare()
                if (wasPlaying) player.play()
                return
            }
            
            // --- LOCAL AUDIO FALLBACK RECOVERY ---
            val currentSong = this@AudioPlaybackService.currentSong ?: viewModel?.currentSong?.value
            val directPath = currentSong?.path
            if (curUri != null && curUri.scheme == "content" && !directPath.isNullOrBlank()) {
                val file = File(directPath)
                if (file.exists() && file.canRead()) {
                    Log.w(TAG, "Content URI failed playback ($curUri). Retrying with direct file: $directPath")
                    val fileUri = Uri.fromFile(file)
                    currentSourceUri = fileUri
                    loadAndPlay(fileUri, player.currentPosition.coerceAtLeast(0L))
                    return
                }
            }

            // --- EXPIRED STREAM URL RECOVERY & PLAYBACK RESILIENCE ---
            var currentCause: Throwable? = error.cause
            var isRecoverableStreamError = when (error.errorCode) {
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> true
                else -> false
            }
            var httpException: androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException? = null
            while (currentCause != null) {
                if (currentCause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                    isRecoverableStreamError = true
                    httpException = currentCause
                    break
                }
                if (currentCause is androidx.media3.datasource.HttpDataSource.HttpDataSourceException ||
                    currentCause is androidx.media3.common.ParserException ||
                    currentCause is java.io.IOException) {
                    isRecoverableStreamError = true
                    break
                }
                currentCause = currentCause.cause
            }

            val errDetail = httpException?.responseCode?.let { "HTTP $it" }
                ?: error.localizedMessage?.takeIf { it.isNotBlank() }
                ?: error.errorCodeName

            if (isRecoverableStreamError) {
                val currentPos = player.currentPosition.coerceAtLeast(0L)
                val originalUri = originalSourceUri
                val videoId = originalUri?.host
                if (originalUri != null && originalUri.scheme == "innertube" && !videoId.isNullOrEmpty()) {
                    val attempts = streamRetryAttempts.getOrDefault(videoId, 0)
                    if (attempts < 2) {
                        streamRetryAttempts[videoId] = attempts + 1
                        Log.w(TAG, "[PLAYBACK_STEP] Stream error ($errDetail) [Attempt ${attempts + 1}/2]. Evicting stale URL and re-resolving $videoId at ${currentPos}ms")

                        // Blacklist failing URL so LosslessStreamResolver never returns it again
                        // Invalidate YouTubeMusic and Lossless caches
                        YouTubeMusic.invalidateStreamCache(videoId)
                        com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(videoId)
                        val fallbackProvider = "YouTube Music (InnerTubeX)"
                        YouTubeMusic.setResolvedProvider(videoId, fallbackProvider)
                        setResolvedStreamProvider(fallbackProvider)

                        // Crucial: Invalidate QueuePreloader so it doesn't return the stale 403/404 URI!
                        val targetSong = servicePlaylist.find { it.videoId == videoId || it.id.toString() == videoId }
                                         ?: viewModel?.songList?.value?.find { it.videoId == videoId || it.id.toString() == videoId }
                                         ?: this@AudioPlaybackService.currentSong
                                         ?: viewModel?.currentSong?.value
                        targetSong?.let { queuePreloader.invalidate(it.id) }

                        val wasPlaying = player.playWhenReady
                        if (wasPlaying) {
                            loadAndPlay(originalUri, currentPos)
                        } else {
                            loadAudio(originalUri, currentPos)
                        }
                        return // Bypass skip-to-next fallback
                    } else {
                        Log.e(TAG, "[PLAYBACK_STEP] Exceeded error retry limit for $videoId ($errDetail).")
                        streamRetryAttempts.remove(videoId)
                    }
                }
            }
            // ------------------------------------

            viewModel?.setIsPlaying(false)
            
            // Auto-recovery: reset player and check circuit breaker before skipping
            try {
                player.stop()
                player.clearMediaItems()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Player reset during error recovery failed: ${e.message}")
            }

            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            consecutivePlaybackFailures++
            if (songs.size <= 1) {
                Log.e(TAG, "[PLAYBACK_STEP] Single-track queue exhausted retries ($errDetail); showing Retry")
                setPlaybackErrorState("Playback failed ($errDetail). Tap Retry.")
                setProcessingState(false)
                return
            }
            if (consecutivePlaybackFailures >= 3) {
                val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
                val isConnected = cm?.activeNetwork?.let { net ->
                    cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                } == true
                if (!isConnected) {
                    Log.e(TAG, "Playback circuit breaker tripped: No internet connection. Halting auto-skip.")
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("No internet connection")
                    setPlaybackErrorState("No internet connection. Tap Retry.")
                    setProcessingState(false)
                    return
                }
                if (consecutivePlaybackFailures >= 5) {
                    Log.e(TAG, "Playback circuit breaker tripped: $consecutivePlaybackFailures consecutive failures. Halting auto-skip.")
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Playback paused: Unable to stream tracks")
                    setPlaybackErrorState("Unable to stream ($errDetail). Tap Retry.")
                    setProcessingState(false)
                    return
                }
            }

            val delayMs = (400L * consecutivePlaybackFailures).coerceIn(400L, 2000L)
            handler.postDelayed({
                playNext(force = true)
            }, delayMs)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                hasReachedReadyForTrack = false
            }
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                Log.d(TAG, "Auto-transition detected natively")
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (isUpdatingMetadataOnly && reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                Log.d(TAG, "Ignoring PLAYLIST_CHANGED transition from metadata artwork update")
                return
            }
            Log.i("MEDIA_CHANGE", "reason=$reason index=${player.currentMediaItemIndex} id=${mediaItem?.mediaId}")
            com.codetrio.spatialflow.util.ConsoleLogger.player("Track Transition: reason=$reason index=${player.currentMediaItemIndex} id=${mediaItem?.mediaId}")
            streamRetryAttempts.clear()
            watchdogRetryAttempts.clear()
            setPlaybackErrorState(null)
            applyEffectsFromViewModelAsync()
            // Song changed: clear both tiers so the new song gets fresh resolution
            clearFormatForSongChange()
            val fmt = getActiveAudioFormat()
            if (fmt.isNotEmpty()) viewModel?.updatePlaybackFormat(fmt)
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                Log.d(TAG, "⚡ NATIVE GAPLESS TRANSITION COMPLETED! Resynchronizing autonomous queue & UI.")
                consecutivePlaybackFailures = 0
                isNextSongPreCached = false
                
                // Sleep Timer Interception flags
                var interceptForSleepTimer = false
                viewModel?.let { vm ->
                    if (vm.sleepTimerMode.value == PlayerSharedViewModel.SleepTimerMode.END_OF_SONG) {
                        interceptForSleepTimer = true
                    }
                    if (vm.sleepTimerMode.value == PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE) {
                        if (vm.currentSongIndex.value == vm.songList.value.size - 1) {
                            interceptForSleepTimer = true
                        }
                    }
                }

                // Maintain a 2-item sliding window queue: 
                // Safely excise the deprecated previous item to purge expired URL reference and free heap memory.
                if (player.mediaItemCount > 1) {
                    player.removeMediaItem(0)
                }

                // Use mediaId-based resync for accuracy in Shuffle Mode
                val transitionedMediaId = mediaItem?.mediaId
                val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
                
                // Find exact match by mediaId (stable song identifier)
                val matchedIdx = if (!transitionedMediaId.isNullOrEmpty()) {
                    songs.indexOfFirst { it.id.toString() == transitionedMediaId }
                } else {
                    -1
                }
                
                val nextIdx = if (matchedIdx >= 0) matchedIdx else peekNextSongIndex()
                if (nextIdx >= 0 && nextIdx < songs.size) {
                    serviceCurrentIndex = nextIdx
                    nextPredictedShuffleIndex = -1
                    val song = songs[nextIdx]
                    this@AudioPlaybackService.currentSong = song
                    currentSongName = song.title
                    currentArtist = song.artist
                    song.id.let { servicePlayedShuffledIds.add(it) }

                    // Resync source URIs to prevent onPlayerError / watchdog from retrying previous song!
                    val activeUri = mediaItem?.localConfiguration?.uri ?: song.contentUri
                    originalSourceUri = song.contentUri
                    currentSourceUri = activeUri
                    cancelScheduledPreload()
                    rebufferDetector.onTrackChanged(song.id.toString())
                    hasReachedReadyForTrack = (player.playbackState == Player.STATE_READY)
                    StreamingDiagnostics.onTrackStarted(
                        isOnline = isOnlineUri(activeUri) || isOnlineUri(song.contentUri),
                        label = "${song.title} (auto)"
                    )

                    if (song.thumbnailUrl != null) {
                        setSongMetadataByUrl(song.title, song.thumbnailUrl, song.id.toString(), song.artist)
                    } else {
                        setSongMetadataForLocalSong(song)
                    }
                    if (!song.videoId.isNullOrEmpty()) {
                        telemetryManager.onSongChanged(song.videoId!!, song.duration)
                    }
                    if (::lastFmScrobbleManager.isInitialized) {
                        lastFmScrobbleManager.onTrackChanged(song)
                    }
                    updateDiscordPresence()
                    PlaybackStateManager.saveState(applicationContext, song, 0L, songs, nextIdx)
                    syncLiveTelemetryToDacManager()

                    viewModel?.let { vm ->
                        vm.updateSongIndexOnly(nextIdx)
                        vm.setCurrentSong(song)
                    }
                    
                    if (interceptForSleepTimer) {
                        pause()
                        viewModel?.setSleepTimerMode(PlayerSharedViewModel.SleepTimerMode.OFF)
                    }

                    updateBaseVolume()
                    handler.postDelayed({ 
                        preloadNextSongIntoQueue() 
                        checkQueueAndFetchMore()
                    }, 300)
                }
            }
        }
    }


    override fun onCreate() {
        super.onCreate()
        currentInstance = this
        handler = Handler(Looper.getMainLooper())
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager

        telemetryManager = com.codetrio.spatialflow.data.innertube.YouTubeTelemetryManager(
            context = this,
        )

        // Resolving DataSource hook: seamlessly resolve innertube:// URIs for StreamPcmDecoder & ExoPlayer
        playbackDataSourceFactory.innertubeResolver = { videoId ->
            val preResolved = queuePreloader.getResolvedUriByVideoId(videoId)
            if (preResolved != null) {
                preResolved
            } else if (Looper.myLooper() == Looper.getMainLooper()) {
                Log.w(TAG, "innertubeResolver invoked on Main thread for $videoId; skipping blocking resolution")
                null
            } else {
                val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
                val targetSong = songs.find { it.videoId == videoId || it.id.toString() == videoId }
                val localUri = targetSong?.let { SongDownloader.getDownloadedSongUri(this@AudioPlaybackService, it) }
                if (localUri != null) {
                    queuePreloader.putResolvedUriByVideoId(videoId, localUri)
                    localUri
                } else {
                    val result = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                        streamRepository.getStreamUrl(
                            videoId = videoId,
                            title = targetSong?.title,
                            artist = targetSong?.artist,
                            durationMs = targetSong?.duration?.takeIf { it > 0 }
                        )
                    }
                    val url = (result as? com.codetrio.spatialflow.domain.error.Result.Success<*>)?.data as? String
                    if (!url.isNullOrEmpty()) {
                        val resUri = url.toUri()
                        queuePreloader.putResolvedUriByVideoId(videoId, resUri)
                        targetSong?.id?.let { queuePreloader.putResolvedUri(it, resUri) }
                        resUri
                    } else null
                }
            }
        }
        
        initializePlayer()
        StreamingDiagnostics.onUnderrunListener = { elapsedNoFeedMs ->
            handler.post {
                val curUri = currentSourceUri
                if ((curUri?.scheme == "http" || curUri?.scheme == "https") && rebufferDetector.recordUnderrun()) {
                    failoverFromThrottledStream(curUri.host, "underrun_${elapsedNoFeedMs}ms")
                }
            }
        }
        setupMediaSession()
        loadAudioPreferences()
        setupPreferenceListener()
        hapticManager.onHapticsEnabledChangedListener = {
            syncVisualizerTap()
        }
        registerAudioDeviceReceiver()
        setupProgressTracking()
        cleanCache()

        com.codetrio.spatialflow.service.dac.UsbDacManager.init(this)
        com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.init(this)
        fixedLineOutVolumeManager.restoreAtStartup(com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value)
        serviceScope.launch(Dispatchers.IO) {
            try {
                com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager.refreshIfNeeded(this@AudioPlaybackService)
            } catch (_: Throwable) {}
        }
        serviceScope.launch {
            telemetryProcessor.pipelineStats.collect { stats ->
                com.codetrio.spatialflow.service.dac.UsbDacManager.updatePipelineStats(stats)
            }
        }
        serviceScope.launch {
            com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.collect {
                loadAudioPreferences()
                checkAndApplyDacRouting()
            }
        }
        serviceScope.launch {
            com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.isAtmosActive.collect { isAtmosActive ->
                applySpatialAndDspRouting(isAtmosActive)
            }
        }
        serviceScope.launch {
            com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.headroomMultiplier.collect {
                applyCurrentBaseVolume()
            }
        }
        serviceScope.launch {
            transportTransitions.playIntent.collect { intent ->
                if (intent != null) {
                    viewModel?.postIsPlaying(intent)
                }
            }
        }
        com.codetrio.spatialflow.discord.DiscordPresenceManager.start(this)
        com.codetrio.spatialflow.telegram.TelegramClient.startIfSessionExists(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_MEDIA_NOTIFICATION_DISMISSED) {
            if (!player.isPlaying) {
                val originalDeleteIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT, android.app.PendingIntent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT)
                }
                try {
                    originalDeleteIntent?.send()
                } catch (_: Throwable) {}
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        intent?.action?.let { action ->
            when (action) {
                ACTION_PLAY -> play()
                ACTION_PAUSE -> pause()
                ACTION_PREVIOUS -> playPrevious()
                ACTION_NEXT -> playNext()
                ACTION_TEST_CROSSMIX -> crossmixDirector.testMix()
                ACTION_TOGGLE_LOOP -> {
                    viewModel?.toggleLoopMode() ?: cycleNotificationPlaybackMode()
                }
                ACTION_CYCLE_PLAYBACK_MODE -> {
                    cycleNotificationPlaybackMode()
                }
                ACTION_TOGGLE_FAV -> {
                    val vm = viewModel
                    if (vm != null) {
                        vm.toggleFavorite()
                    } else {
                        currentSong?.let { song ->
                            val newState = !favoritesManager.isFavorite(song.id)
                            favoritesManager.setFavorite(song.id, newState)
                            updateMediaSessionCustomLayout()
                        }
                    }
                }
                ACTION_DUMP_BIT_PERFECT_DIAGNOSTICS -> {
                    logBitPerfectDiagnostics()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == SERVICE_INTERFACE) super.onBind(intent) else binder
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val keepAlive = isPlaybackActuallyPlaying ||
            isProcessing ||
            isCrossfading ||
            resolveJob?.isActive == true ||
            (::playerManager.isInitialized && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
        if (!keepAlive) {
            fixedLineOutVolumeManager.restoreSavedVolume()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    fun dismissService() {
        cancelInFlightLoads()
        setPlaybackErrorState(null)
        player.stop()
        player.clearMediaItems()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        com.codetrio.spatialflow.discord.DiscordPresenceManager.stop()
        fixedLineOutVolumeManager.restoreSavedVolume()
        if (currentInstance == this) {
            currentInstance = null
        }
        if (::playerManager.isInitialized && player.isPlaying) {
            val pos = player.currentPosition
            if (pos > 0) {
                PlaybackStateManager.savePosition(applicationContext, pos)
            }
        }
        unregisterAudioDeviceReceiver()
        abandonAudioFocus()
        com.codetrio.spatialflow.service.dac.UsbDacManager.clearMixerConfig()
        com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.release()
        try { visualizerTap.release() } catch (_: Exception) {}
        try { hapticManager.release() } catch (_: Exception) {}
        try { liveManager.release() } catch (_: Exception) {}
        prefListener?.let {
            appSettings.unregisterOnSharedPreferenceChangeListener(it)
        }
        StreamingDiagnostics.onUnderrunListener = null
        cancelScheduledPreload()
        handler.removeCallbacksAndMessages(null)
        
        viewModelObservationJob?.cancel()
        viewModelObservationJob = null
        resolveJob?.cancel()
        resolveJob = null
        preloadJob?.cancel()
        preloadJob = null
        persistenceJob?.cancel()
        persistenceJob = null
        
        activeArtworkDisposable?.dispose()
        activeArtworkDisposable = null
        activeArtworkUrl = null
        currentArtworkIdentity = null
        notificationProvider = null
        invalidateArtworkBytes()

        crossmixDirector.release()
        crossmixAnalysisRepository.close()
        AutoMixUiState.enabled.value = false
        AutoMixUiState.resetTransition()
        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.reset()

        try {
            remoteCastPlayer?.removeListener(castPlayerListener)
            remoteCastPlayer?.setSessionAvailabilityListener(null)
            remoteCastPlayer?.release()
            remoteCastPlayer = null
        } catch (_: Throwable) {}
        isCastSessionActive = false
        com.codetrio.spatialflow.service.cast.CastManager.attachRemotePlayer(null)

        playerManager.release()
        viewModel?.cleanupBgScope()
        mediaSession?.release()
        effectsExecutor.shutdownNow()
        releaseResolutionWakeLock()
        serviceScope.cancel()
    }

    private val castPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isCastSessionActive) return
            syncVisualizerTap(isPlayingOverride = false)
            viewModel?.postIsPlaying(isPlaying)
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(isPlaying = isPlaying)
            if (isPlaying) {
                handler.removeCallbacks(progressUpdateRunnable)
                handler.post(progressUpdateRunnable)
            } else {
                handler.removeCallbacks(progressUpdateRunnable)
            }
            refreshNotification()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (!isCastSessionActive) return
            val isBuffering = state == Player.STATE_BUFFERING
            viewModel?.postIsProcessing(isBuffering)
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                isBuffering = isBuffering,
                isPlaying = remoteCastPlayer?.playWhenReady == true && state == Player.STATE_READY
            )
            if (state == Player.STATE_READY) {
                viewModel?.setPlaybackReady(true)
                val dur = remoteCastPlayer?.duration ?: -1L
                if (dur > 0) viewModel?.setDuration(dur.toInt())
            }
            if (state == Player.STATE_ENDED) {
                handlePlaybackCompleted()
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (!isCastSessionActive) return
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                speed = playbackParameters.speed
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!isCastSessionActive) return
            Log.w(TAG, "RemoteCastPlayer error: ${error.errorCodeName}: ${error.message}")
            if (isCurrentCastStreamVideoHls && !hasAttemptedProgressiveVideoFallback) {
                hasAttemptedProgressiveVideoFallback = true
                val rPlayer = remoteCastPlayer
                val pos = try { rPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L } catch (_: Throwable) { 0L }
                val repeat = try { rPlayer?.repeatMode ?: Player.REPEAT_MODE_OFF } catch (_: Throwable) { Player.REPEAT_MODE_OFF }
                val shuffle = try { rPlayer?.shuffleModeEnabled ?: serviceShuffleEnabled } catch (_: Throwable) { serviceShuffleEnabled }
                val song = activeCastVideoSong ?: currentSong ?: viewModel?.currentSong?.value
                loadTrackIntoRemoteCast(
                    song = song,
                    fallbackUri = activeCastFallbackUri ?: originalSourceUri ?: currentSourceUri ?: song?.contentUri,
                    positionMs = pos,
                    autoPlay = true,
                    repeatMode = repeat,
                    shuffleEnabled = shuffle,
                    preferVideo = true,
                    preferProgressiveOnly = true
                )
                return
            }
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                isBuffering = false,
                isPlaying = false,
                warningMessage = error.localizedMessage ?: "Unable to stream track on Cast receiver"
            )
        }
    }

    private var isCurrentCastStreamVideoHls = false
    private var hasAttemptedProgressiveVideoFallback = false
    private var activeCastVideoSong: SongItem? = null
    private var activeCastFallbackUri: Uri? = null

    private fun buildCastMediaItem(
        uri: Uri,
        song: SongItem?,
        mimeType: String?,
        mediaType: Int
    ): MediaItem {
        val base = buildMediaItem(
            uri = uri,
            title = song?.title ?: currentSongName,
            artist = song?.artist ?: currentArtist,
            songId = song?.id?.toString() ?: "",
            artworkUri = song?.getAlbumArtUri()
        )
        val meta = base.mediaMetadata.buildUpon()
            .setMediaType(mediaType)
            .build()
        val builder = base.buildUpon().setMediaMetadata(meta)
        if (!mimeType.isNullOrBlank()) {
            builder.setMimeType(mimeType)
        }
        return castMediaItemConverter.normalizeForCast(builder.build())
    }

    private fun loadTrackIntoRemoteCast(
        song: SongItem?,
        fallbackUri: Uri?,
        positionMs: Long,
        autoPlay: Boolean,
        repeatMode: Int,
        shuffleEnabled: Boolean,
        preferVideo: Boolean = (viewModel?.isVideoModeEnabled?.value == true),
        preferProgressiveOnly: Boolean = false
    ) {
        val rPlayer = remoteCastPlayer ?: return
        val loadGen = ++castLoadGeneration
        if (!preferProgressiveOnly) {
            hasAttemptedProgressiveVideoFallback = false
        }
        isCurrentCastStreamVideoHls = false

        val resolvedSong = song ?: this.currentSong ?: viewModel?.currentSong?.value
        val candidateUri = fallbackUri ?: originalSourceUri ?: currentSourceUri ?: resolvedSong?.contentUri
        val vid = resolvedSong?.videoId?.takeIf { it.isNotBlank() }
            ?: candidateUri?.takeIf { it.scheme == "innertube" }?.host

        val shouldTryVideo = preferVideo &&
            resolvedSong?.hasRealVideo == true &&
            !vid.isNullOrBlank() &&
            com.codetrio.spatialflow.service.cast.CastManager.hasVideoOutCapabilityNow()

        if (shouldTryVideo && resolvedSong != null && vid != null) {
            activeCastVideoSong = resolvedSong
            activeCastFallbackUri = candidateUri
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                isPlaying = autoPlay,
                isBuffering = true,
                title = resolvedSong.title,
                artist = resolvedSong.artist,
                artworkUrl = resolvedSong.thumbnailUrl,
                isTrackCastable = true,
                warningMessage = null
            )
            val preferredHeight = com.codetrio.spatialflow.util.QualityModeSelector.getVideoQualityPreference(this)
            serviceScope.launch {
                val videoInfo = withContext(Dispatchers.IO) {
                    com.codetrio.spatialflow.data.innertube.VideoStreamResolver.resolveCastMuxedVideoStream(
                        videoId = vid,
                        preferredHeight = preferredHeight,
                        preferProgressiveOnly = preferProgressiveOnly
                    )
                }
                if (loadGen != castLoadGeneration || !isCastSessionActive) return@launch
                if (videoInfo != null) {
                    isCurrentCastStreamVideoHls = videoInfo.mimeType.equals(
                        androidx.media3.common.MimeTypes.APPLICATION_M3U8,
                        ignoreCase = true
                    )
                    val videoMediaItem = buildCastMediaItem(
                        uri = videoInfo.streamUrl.toUri(),
                        song = resolvedSong,
                        mimeType = videoInfo.mimeType,
                        mediaType = androidx.media3.common.MediaMetadata.MEDIA_TYPE_VIDEO
                    )
                    rPlayer.setMediaItem(videoMediaItem, positionMs.coerceAtLeast(0L))
                    rPlayer.repeatMode = repeatMode
                    rPlayer.shuffleModeEnabled = shuffleEnabled
                    rPlayer.prepare()
                    if (autoPlay) {
                        rPlayer.play()
                    }
                    com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                        isPlaying = autoPlay,
                        isBuffering = true,
                        title = resolvedSong.title,
                        artist = resolvedSong.artist,
                        artworkUrl = resolvedSong.thumbnailUrl,
                        isTrackCastable = true,
                        warningMessage = null
                    )
                    refreshNotification()
                } else {
                    loadAudioCastTrack(
                        song = resolvedSong,
                        candidateUri = candidateUri,
                        vid = vid,
                        positionMs = positionMs,
                        autoPlay = autoPlay,
                        repeatMode = repeatMode,
                        shuffleEnabled = shuffleEnabled,
                        loadGen = loadGen,
                        fallbackWarning = "Muxed Cast video unavailable for this track; playing Cast audio."
                    )
                }
            }
            return
        }

        loadAudioCastTrack(
            song = resolvedSong,
            candidateUri = candidateUri,
            vid = vid,
            positionMs = positionMs,
            autoPlay = autoPlay,
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
            loadGen = loadGen
        )
    }

    private fun loadAudioCastTrack(
        song: SongItem?,
        candidateUri: Uri?,
        vid: String?,
        positionMs: Long,
        autoPlay: Boolean,
        repeatMode: Int,
        shuffleEnabled: Boolean,
        loadGen: Long,
        fallbackWarning: String? = null
    ) {
        val rPlayer = remoteCastPlayer ?: return
        if (candidateUri == null) {
            setProcessingState(false)
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                isPlaying = false,
                isBuffering = false,
                isTrackCastable = true,
                warningMessage = fallbackWarning
            )
            refreshNotification()
            return
        }

        val normalizedItem = buildCastMediaItem(
            uri = candidateUri,
            song = song,
            mimeType = null,
            mediaType = androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC
        )
        val castUri = normalizedItem.localConfiguration?.uri

        if (!com.codetrio.spatialflow.service.cast.SpatialCastMediaItemConverter.isCastableUri(castUri)) {
            if (candidateUri.scheme == "innertube" && !vid.isNullOrBlank()) {
                com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                    isPlaying = autoPlay,
                    isBuffering = true,
                    title = song?.title ?: currentSongName,
                    artist = song?.artist ?: currentArtist,
                    artworkUrl = song?.thumbnailUrl,
                    isTrackCastable = true,
                    warningMessage = fallbackWarning
                )
                serviceScope.launch {
                    val urlRes = withContext(Dispatchers.IO) {
                        (streamRepository.getStreamUrl(
                            videoId = vid,
                            title = song?.title,
                            artist = song?.artist,
                            durationMs = song?.duration?.takeIf { it > 0 }
                        ) as? com.codetrio.spatialflow.domain.error.Result.Success)?.data
                    }
                    if (loadGen != castLoadGeneration || !isCastSessionActive) return@launch
                    if (!urlRes.isNullOrBlank()) {
                        val resolvedUri = urlRes.toUri()
                        currentSourceUri = resolvedUri
                        queuePreloader.putResolvedUriByVideoId(vid, resolvedUri)
                        song?.id?.let { queuePreloader.putResolvedUri(it, resolvedUri) }
                        val resolvedItem = buildCastMediaItem(
                            uri = resolvedUri,
                            song = song,
                            mimeType = null,
                            mediaType = androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC
                        )
                        rPlayer.setMediaItem(resolvedItem, positionMs.coerceAtLeast(0L))
                        rPlayer.repeatMode = repeatMode
                        rPlayer.shuffleModeEnabled = shuffleEnabled
                        rPlayer.prepare()
                        if (autoPlay) rPlayer.play()
                        com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                            isPlaying = autoPlay,
                            isBuffering = true,
                            title = song?.title ?: currentSongName,
                            artist = song?.artist ?: currentArtist,
                            artworkUrl = song?.thumbnailUrl,
                            isTrackCastable = true,
                            warningMessage = fallbackWarning
                        )
                    } else {
                        rPlayer.pause()
                        setProcessingState(false)
                        setPlaybackErrorState("Could not resolve Chromecast stream URL. Tap Retry.")
                        com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                            isPlaying = false,
                            isBuffering = false,
                            title = song?.title ?: currentSongName,
                            artist = song?.artist ?: currentArtist,
                            artworkUrl = song?.thumbnailUrl,
                            isTrackCastable = false,
                            warningMessage = "Could not resolve an HTTPS stream URL for Chromecast playback."
                        )
                    }
                    refreshNotification()
                }
                return
            }

            rPlayer.pause()
            setProcessingState(false)
            setPlaybackErrorState("Cast stream unavailable")
            com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
                isPlaying = false,
                isBuffering = false,
                title = song?.title ?: currentSongName,
                artist = song?.artist ?: currentArtist,
                artworkUrl = song?.thumbnailUrl,
                isTrackCastable = false,
                warningMessage = "Offline/encrypted tracks cannot stream to the default Chromecast receiver. Select an online track to Cast."
            )
            refreshNotification()
            return
        }

        rPlayer.setMediaItem(normalizedItem, positionMs.coerceAtLeast(0L))
        rPlayer.repeatMode = repeatMode
        rPlayer.shuffleModeEnabled = shuffleEnabled
        rPlayer.prepare()
        if (autoPlay) {
            rPlayer.play()
        }
        com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
            isPlaying = autoPlay,
            isBuffering = true,
            title = song?.title ?: currentSongName,
            artist = song?.artist ?: currentArtist,
            artworkUrl = song?.thumbnailUrl,
            isTrackCastable = true,
            warningMessage = fallbackWarning
        )
        refreshNotification()
    }

    private fun transferLocalToCast() {
        val rPlayer = remoteCastPlayer ?: return
        val wasPlaying = if (::playerManager.isInitialized) (player.playWhenReady || player.isPlaying) else false
        val pos = if (::playerManager.isInitialized) player.currentPosition.coerceAtLeast(0L) else 0L
        val localRepeat = if (::playerManager.isInitialized) player.repeatMode else Player.REPEAT_MODE_OFF
        val localShuffle = if (::playerManager.isInitialized) player.shuffleModeEnabled else serviceShuffleEnabled

        if (isCrossfading) {
            playerManager.cancelCrossfade()
        }
        transportTransitions.cancel()
        if (::playerManager.isInitialized) {
            player.pause()
        }
        abandonAudioFocus()

        isCastSessionActive = true
        mediaSession?.setPlayer(buildForwardingPlayer(rPlayer))
        _activePlayerFlow.value = activeMediaPlayer
        com.codetrio.spatialflow.service.cast.CastManager.refreshActiveSessionTelemetry()
        com.codetrio.spatialflow.service.cast.CastManager.refreshRoutes()

        val song = currentSong ?: viewModel?.currentSong?.value
        val candidateUri = originalSourceUri ?: currentSourceUri ?: song?.contentUri
        loadTrackIntoRemoteCast(
            song = song,
            fallbackUri = candidateUri,
            positionMs = pos,
            autoPlay = wasPlaying,
            repeatMode = localRepeat,
            shuffleEnabled = localShuffle
        )
    }

    private fun transferCastToLocal() {
        if (!isCastSessionActive) return
        castLoadGeneration++
        val rPlayer = remoteCastPlayer
        val pos = try { rPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L } catch (_: Throwable) { 0L }
        val wasPlaying = try { rPlayer?.playWhenReady == true } catch (_: Throwable) { false }

        isCastSessionActive = false
        try {
            rPlayer?.stop()
            rPlayer?.clearMediaItems()
        } catch (_: Throwable) {}

        com.codetrio.spatialflow.service.cast.CastManager.updateRemotePlaybackTelemetry(
            isPlaying = false,
            isBuffering = false,
            isTrackCastable = true,
            warningMessage = null
        )

        if (::playerManager.isInitialized) {
            mediaSession?.setPlayer(buildForwardingPlayer(player))
            _activePlayerFlow.value = activeMediaPlayer
            if (player.currentMediaItem != null) {
                player.seekTo(pos)
                if (wasPlaying) {
                    playRaw()
                } else {
                    pauseRaw()
                }
            } else {
                val uri = originalSourceUri ?: currentSong?.contentUri ?: viewModel?.songUri?.value
                if (uri != null) {
                    if (wasPlaying) {
                        loadAndPlay(uri, pos)
                    } else {
                        loadAudio(uri, pos)
                    }
                }
            }
        }
        refreshNotification()
    }

    private fun initializePlayer() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        audioFocusEnabled = prefs.getBoolean(KEY_AUDIO_FOCUS, true)
        Log.d(TAG, "initializePlayer: audioFocusEnabled=$audioFocusEnabled")
        playerManager = CrossfadePlayerManager(this, serviceScope) { proc, masterDsp, reverb, eightD, tel, filter, spatial ->
            buildExoPlayer(proc, masterDsp, reverb, eightD, tel, filter, spatial, false)
        }
        player.addListener(mainPlayerListener)
        _activePlayerFlow.value = activeMediaPlayer

        // Safely create RemoteCastPlayer if GMS & Cast Framework are supported on this device
        remoteCastPlayer = com.codetrio.spatialflow.service.cast.CastManager.createRemoteCastPlayerSafely(
            context = this,
            mediaItemConverter = castMediaItemConverter
        )?.also { castPlayer ->
            castPlayer.addListener(castPlayerListener)
            castPlayer.setSessionAvailabilityListener(object : androidx.media3.cast.SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    transferLocalToCast()
                }

                override fun onCastSessionUnavailable() {
                    transferCastToLocal()
                }
            })
            if (castPlayer.isCastSessionAvailable) {
                transferLocalToCast()
            }
        }

        checkAndApplyDacRouting()
    }

    val telemetryProcessor: com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor
        get() = playerManager.mainTelemetryProcessor

    private fun buildPlaybackAudioAttributes(
        isAtmosActive: Boolean = com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.isAtmosActive.value
    ): AudioAttributes {
        val isUsbDac = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        val behavior = if (isAtmosActive && !isUsbDac) {
            C.SPATIALIZATION_BEHAVIOR_AUTO
        } else {
            C.SPATIALIZATION_BEHAVIOR_NEVER
        }
        return AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(behavior)
            .setAllowedCapturePolicy(C.ALLOW_CAPTURE_BY_ALL)
            .build()
    }

    private fun applySpatialAndDspRouting(isAtmosActive: Boolean) {
        val attrs = buildPlaybackAudioAttributes(isAtmosActive)
        if (::playerManager.isInitialized) {
            if (player.audioAttributes != attrs) {
                player.setAudioAttributes(attrs, false)
            }
            playerManager.nextPlayer?.let { next ->
                if (next.audioAttributes != attrs) {
                    next.setAudioAttributes(attrs, false)
                }
            }
        }

        val spatialAudioWanted = viewModel?.isSpatialAudioEnabled?.value ?: false
        playerManager.setSpatialAudioEnabled(spatialAudioWanted && !isAtmosActive)

        Log.d(TAG, "Dolby Atmos spatial routing updated: isAtmosActive=$isAtmosActive, behavior=${attrs.spatializationBehavior}")
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        val isAtmosActive = com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.isAtmosActive.value
        playerManager.setSpatialAudioEnabled(enabled && !isAtmosActive)
        checkAndApplyDacRouting()
    }

    fun logBitPerfectDiagnostics(): String {
        val src = com.codetrio.spatialflow.service.dac.UsbDacManager.liveSourceStats.value
        val runtime = com.codetrio.spatialflow.service.dac.UsbDacManager.runtimeState.value
        val result = runtime.bitPerfectResult
        val dacState = com.codetrio.spatialflow.service.dac.UsbDacManager.liveDacStats.value
        val trackTitle = currentSong?.title ?: "No track playing"
        val trackArtist = currentSong?.artist ?: "Unknown Artist"

        val diag = buildString {
            appendLine("========== SpatialFlow Bit-Perfect Diagnostics ==========")
            appendLine("Active Track: $trackTitle ($trackArtist)")
            appendLine("Source Format:")
            appendLine("  sampleRate: ${src.sampleRateHz}")
            appendLine("  bitDepth: ${src.bitDepth}")
            appendLine("  channelCount: ${src.channelCount}")
            appendLine("  mimeType: ${src.mimeType}")
            appendLine("BitPerfectResult: $result")
            appendLine("Connected Hardware: ${dacState.deviceName} (isUsbDac=${dacState.isUsbDac})")
            appendLine("Mixer Mode: ${dacState.mixerModeSummary}")
            appendLine("Active Output Rate: ${runtime.outputSampleRate} Hz (${runtime.outputBitDepth}-bit)")
            appendLine("--- Oboe AAudio Native Engine ---")
            appendLine("Oboe Engine Available: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.isAvailable}")
            appendLine("Oboe Stream Open: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.isStreamOpen}")
            appendLine("Oboe Sharing Mode: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.sharingMode} (Exclusive=${com.codetrio.spatialflow.service.dac.NativeOboeEngine.isExclusive})")
            appendLine("Oboe Audio API: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.audioApi}")
            appendLine("Oboe Native Rate: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.actualSampleRate} Hz")
            appendLine("Oboe Native Bit Depth: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.bitDepth}-bit")
            appendLine("Oboe Frames Per Burst: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.framesPerBurst}")
            appendLine("Oboe Buffer Size Frames: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.bufferSizeInFrames}")
            appendLine("Oboe Underruns (XRuns): ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.underflowCount}")
            appendLine("Oboe Last Result/Error: ${com.codetrio.spatialflow.service.dac.NativeOboeEngine.lastError}")
            appendLine("Pure Music Mode: All Effects Stripped=${playerManager.isDspBypassed} (Unity Volume=1.0f)")
            appendLine("--- adb dumpsys command (active track extraction) ---")
            appendLine("Command: adb shell dumpsys audio")
            appendLine("Alternative: adb shell dumpsys media.audio_flinger")
            appendLine("=========================================================")
        }
        Log.i(TAG, diag)
        return diag
    }

    internal val fixedLineOutVolumeManager by lazy {
        com.codetrio.spatialflow.service.dac.FixedLineOutVolumeManager(
            prefs = appSettings,
            setStreamVolume = { stream, index, flags ->
                (getSystemService(AUDIO_SERVICE) as? AudioManager)?.setStreamVolume(stream, index, flags)
            },
            getStreamVolume = { stream ->
                (getSystemService(AUDIO_SERVICE) as? AudioManager)?.getStreamVolume(stream) ?: 0
            },
            getStreamMaxVolume = { stream ->
                (getSystemService(AUDIO_SERVICE) as? AudioManager)?.getStreamMaxVolume(stream) ?: 15
            }
        )
    }

    internal fun applyDacVolumeSettings() {
        if (!::playerManager.isInitialized) return
        val dacConnected = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        if (!dacConnected) {
            // Option A (Hearing/IEM safe): auto-reset Line-Out Mode when DAC disconnects
            com.codetrio.spatialflow.util.QualityModeSelector.clearDacFixedVolume(this)
        }
        val isFixedVolume = dacConnected && com.codetrio.spatialflow.util.QualityModeSelector.isDacFixedVolumeEnabled(this)

        if (isFixedVolume) {
            fixedLineOutVolumeManager.applyFixedVolume {
                if (!isCrossfading && !transportTransitions.isFading) {
                    player.volume = 1.0f
                    playerManager.nextPlayer?.volume = 1.0f
                }
            }
        } else {
            fixedLineOutVolumeManager.restoreSavedVolume()
            applyCurrentBaseVolume()
        }
    }

    private data class DacRoutingState(
        val isDirectUsbBound: Boolean,
        val isDspBypassed: Boolean,
        val activeList: List<String>,
        val dacDeviceId: Int? = null
    )

    private var lastDacRoutingState: DacRoutingState? = null

    internal fun checkAndApplyDacRouting() {
        if (!::playerManager.isInitialized) return
        val dacConnected = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        val dacDirectEnabled = com.codetrio.spatialflow.util.QualityModeSelector.isDacDirectModeEnabled(this)
        val bitPerfectEnabled = com.codetrio.spatialflow.util.QualityModeSelector.isDacBitPerfectEnabled(this)
        val usbExclusiveEnabled = com.codetrio.spatialflow.util.QualityModeSelector.isUsbExclusiveModeEnabled(this)
        // Bit-Perfect lock applies strictly when BOTH USB DAC is connected AND Bit-Perfect is ON.
        // Effects remain active on Speakers, Wired, Bluetooth, and USB Audio with Bit-Perfect OFF.
        val isBitPerfectMode = com.codetrio.spatialflow.audio.dsp.EffectsLockPolicy.isLockedByBitPerfect(
            isDacConnected = dacConnected,
            isBitPerfectEnabled = bitPerfectEnabled
        )
        val dacDevice = com.codetrio.spatialflow.service.dac.UsbDacManager.activeDacDevice

        val shouldBypassDsp = isBitPerfectMode
        val activeList = emptyList<String>()

        // Direct USB controls whether audio is specifically bound to the USB DAC hardware
        val isDirectUsbBound = dacConnected && (usbExclusiveEnabled && dacDirectEnabled) && dacDevice != null

        val desiredState = DacRoutingState(
            isDirectUsbBound = isDirectUsbBound,
            isDspBypassed = shouldBypassDsp,
            activeList = activeList,
            dacDeviceId = if (isDirectUsbBound) dacDevice.id else null
        )

        val stateChanged = lastDacRoutingState != desiredState
        if (stateChanged) {
            val deviceChanged = lastDacRoutingState?.dacDeviceId != desiredState.dacDeviceId ||
                lastDacRoutingState?.isDirectUsbBound != desiredState.isDirectUsbBound

            if (deviceChanged) {
                if (isDirectUsbBound) {
                    player.setPreferredAudioDevice(dacDevice)
                    playerManager.nextPlayer?.setPreferredAudioDevice(dacDevice)
                } else {
                    // When Direct USB is turned off or disconnected, fall back to default system routing
                    player.setPreferredAudioDevice(null)
                    playerManager.nextPlayer?.setPreferredAudioDevice(null)
                }
            }

            if (shouldBypassDsp) {
                playerManager.stripAllEffectsForDac()
            }

            lastDacRoutingState = desiredState
        }

        playerManager.isDspBypassed = shouldBypassDsp
        playerManager.mainTelemetryProcessor.activeDspList = activeList
        playerManager.nextTelemetryProcessor?.activeDspList = activeList
        playerManager.mainTelemetryProcessor.isDspBypassed = shouldBypassDsp
        playerManager.nextTelemetryProcessor?.isDspBypassed = shouldBypassDsp
        playerManager.mainProcessor.enabled = !shouldBypassDsp
        playerManager.nextProcessor?.enabled = !shouldBypassDsp
        playerManager.mainTransitionFilter.isDspBypassed = shouldBypassDsp
        playerManager.nextTransitionFilter?.isDspBypassed = shouldBypassDsp

        applyDacVolumeSettings()
        syncVisualizerTap()
    }

    /**
     * Synchronizes the post-effects [PlaybackVisualizerTap] (`RECORD_AUDIO`) with the active
     * ExoPlayer audio session whenever playback, haptics toggle, permission, or DAC bypass changes.
     */
    internal fun syncVisualizerTap(isPlayingOverride: Boolean? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { syncVisualizerTap(isPlayingOverride) }
            return
        }
        if (!::playerManager.isInitialized) return
        val sessionId = try {
            player.audioSessionId
        } catch (_: Exception) {
            C.AUDIO_SESSION_ID_UNSET
        }
        val playing = isPlayingOverride ?: try {
            player.isPlaying
        } catch (_: Exception) {
            false
        }
        val shouldCapture = playing &&
            !isCastSessionActive &&
            !isBitPerfectNow() &&
            hapticManager.isHapticsEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1
        visualizerTap.sync(audioSessionId = sessionId, shouldCapture = shouldCapture)
    }

    private fun isBitPerfectNow(): Boolean {
        val dacConnected = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        return dacConnected && com.codetrio.spatialflow.util.QualityModeSelector.isBitPerfectActive(this)
    }

    /**
     * Determines whether Media3's DefaultAudioSink may safely open a Float32 AudioTrack.
     *
     * Safeguards:
     * - Built-in Phone Speaker / Earpiece / Wired 3.5mm: ALWAYS returns false (16-bit safe PCM),
     *   preventing Samsung SoundAlive / AudioFlinger float-to-int conversion distortion and clipping.
     * - Standard lossy Bluetooth (SBC, AAC, regular 16-bit aptX, unverified codecs): ALWAYS returns
     *   false (16-bit safe PCM).
     * - Verified Hi-Res / Lossless Bluetooth (LDAC, SSC, LHDC, aptX HD/Lossless/Adaptive >16-bit or >48kHz),
     *   USB DAC fallback, and Float-capable HDMI / Line-Digital: permits Float32 AudioTrack.
     */
    private fun shouldEnableFloatOutput(): Boolean {
        val isDacConnected = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        if (isDacConnected) {
            val dacDevice = com.codetrio.spatialflow.service.dac.UsbDacManager.activeDacDevice
            if (dacDevice != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                return dacDevice.encodings.contains(android.media.AudioFormat.ENCODING_PCM_FLOAT)
            }
            return true
        }

        if (com.codetrio.spatialflow.service.dac.UsbDacManager.isHighResBluetoothActive()) {
            return true
        }

        val audioManager = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager ?: return false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            val externalRoute = devices.firstOrNull { dev ->
                dev.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                dev.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                dev.type == android.media.AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                dev.type == android.media.AudioDeviceInfo.TYPE_HDMI
            }
            if (externalRoute != null) {
                return externalRoute.encodings.contains(android.media.AudioFormat.ENCODING_PCM_FLOAT)
            }
        }
        return false
    }

    private fun buildExoPlayer(
        processor: StereoBalanceProcessor,
        masterDsp: com.codetrio.spatialflow.audio.dsp.SpatialFlowMasterDspProcessor,
        reverb: ReverbAudioProcessor,
        eightD: EightDAudioProcessor,
        telemetry: com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor,
        filter: com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor,
        spatial: SpatialAudioProcessor,
        handleAudioFocus: Boolean
    ): ExoPlayer {
        val renderersFactory = object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            init {
                setEnableDecoderFallback(true)
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                // Filter out Samsung's broken c2.sec.flac.decoder which emits invalid timestamps
                setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                    val selector = if (mimeType == androidx.media3.common.MimeTypes.AUDIO_FLAC) {
                        androidx.media3.exoplayer.mediacodec.MediaCodecSelector.PREFER_SOFTWARE
                    } else {
                        androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT
                    }
                    val candidates = selector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                    if (mimeType == androidx.media3.common.MimeTypes.AUDIO_FLAC) {
                        candidates.filterNot { codec ->
                            val name = codec.name.lowercase(java.util.Locale.ROOT)
                            name == "c2.sec.flac.decoder" || (name.startsWith("omx.sec.") && name.contains("flac"))
                        }
                    } else {
                        candidates
                    }
                }
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                fun buildDefaultSink(allowFloat: Boolean): androidx.media3.exoplayer.audio.DefaultAudioSink =
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(allowFloat)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessorChain(
                            com.codetrio.spatialflow.service.dac.BitPerfectAudioProcessorChain(
                                telemetryProcessor = telemetry,
                                balanceProcessor = processor,
                                filterProcessor = filter,
                                masterDspProcessor = masterDsp,
                                spatialAudioProcessor = spatial,
                                eightDProcessor = eightD,
                                reverbProcessor = reverb
                            ) {
                                (if (::playerManager.isInitialized) playerManager.isDspBypassed else false) ||
                                    com.codetrio.spatialflow.util.QualityModeSelector.isBitPerfectActive(this@AudioPlaybackService)
                            }
                        )
                        .build()

                // Always keep fallbackSink on 16-bit safe PCM so built-in speakers (Samsung SoundAlive)
                // and lossy Bluetooth routes never inherit Float32 if DAC/Hi-Res BT disconnects mid-session.
                val speakerFallbackSink = buildDefaultSink(allowFloat = false)
                val dacFallbackSink = buildDefaultSink(allowFloat = true)
                val oboeSink = com.codetrio.spatialflow.service.dac.OboeAudioSink(
                    fallbackSink = speakerFallbackSink,
                    dacFallbackSink = dacFallbackSink,
                    shouldUseFloatFallbackProvider = { shouldEnableFloatOutput() }
                )
                return com.codetrio.spatialflow.crossmix.audio.CrossmixClockSink(oboeSink, filter)
            }

            override fun buildVideoRenderers(
                context: Context, extensionRendererMode: Int, mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                enableDecoderFallback: Boolean, eventHandler: Handler, eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long, out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                // AudioPlaybackService only plays audio. Never instantiate hardware video decoders.
            }
        }
        
        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
            .setFlacExtractorFlags(androidx.media3.extractor.flac.FlacExtractor.FLAG_DISABLE_ID3_METADATA)

        val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
            playbackDataSourceFactory,
            extractorsFactory
        )

        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                45000,  // minBufferMs (45s buffer for Lossless/Hi-Res resilience)
                120000, // maxBufferMs (up to 120s in memory)
                500,    // bufferForPlaybackMs (500ms fast startup)
                5000    // bufferForPlaybackAfterRebufferMs (5s cushion prevents 1.5s drain/underrun thrashing)
            )
            .setBackBuffer(15000, true) // Retain 15s of back buffer for instantaneous rewinds
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val playerInstance = ExoPlayer.Builder(this)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setHandleAudioBecomingNoisy(disconnectAction != "none")
            .build()

        playerInstance.trackSelectionParameters = playerInstance.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()

        val isAtmos = com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.isAtmosActive.value
        val isUsbDac = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        val spatializationBehavior = if (isAtmos && !isUsbDac) {
            C.SPATIALIZATION_BEHAVIOR_AUTO
        } else {
            C.SPATIALIZATION_BEHAVIOR_NEVER
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(spatializationBehavior)
            .setAllowedCapturePolicy(C.ALLOW_CAPTURE_BY_ALL)
            .build()
        playerInstance.setAudioAttributes(attrs, handleAudioFocus)
        playerInstance.setWakeMode(C.WAKE_MODE_NETWORK)
        playerInstance.skipSilenceEnabled = false

        // Add real-time format and DAC synchronization analytics listener
        StreamingDiagnostics.attachToPlayer(playerInstance) { playerInstance == player }
        playerInstance.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onAudioSessionIdChanged(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                audioSessionId: Int
            ) {
                if (playerInstance == player && audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                    // Re-sync visualizer tap & DSP snapshot across AudioTrack rebuilds and lossless hot-swaps
                    syncVisualizerTap()
                    initializeAudioEffectsSafe()
                }
            }

            override fun onLoadCompleted(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                // Only active player updates stream length, and only for local files where dataSpec.length is the complete file.
                // HTTP streaming chunks (typically ~1.3MB) must NEVER be treated as the total song content length!
                if (playerInstance == player) {
                    val uri = currentSourceUri
                    if (uri != null && uri.scheme != "http" && uri.scheme != "https") {
                        val dataLen = loadEventInfo.dataSpec.length
                        if (dataLen > 0 && currentStreamContentLength <= 0) {
                            currentStreamContentLength = dataLen
                            val dur = player.duration
                            if (dur > 0) {
                                computeAndApplyRealBitrate(dataLen, dur)
                            }
                        }
                    }
                }
            }

            override fun onAudioInputFormatChanged(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                // Only the currently active player pushes telemetry and updates format.
                // Preloading nextPlayer in AutoMix must never pollute active track telemetry!
                if (playerInstance == player) {
                    val sampleRate = format.sampleRate
                    val bitDepth = when (format.pcmEncoding) {
                        C.ENCODING_PCM_24BIT -> 24
                        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                        C.ENCODING_PCM_16BIT -> 16
                        else -> if (format.sampleMimeType?.contains("flac", ignoreCase = true) == true) 24 else 16
                    }
                    val rawBitrateBps = if (format.bitrate > 0) format.bitrate else 0
                    val existingBitrate = com.codetrio.spatialflow.service.dac.UsbDacManager.liveSourceStats.value.bitrateBps
                    val finalBitrateBps = if (rawBitrateBps > 0) rawBitrateBps else existingBitrate

                    syncLiveTelemetryToDacManager()
                    
                    val isAtmosFormat = with(com.codetrio.spatialflow.audio.dolby.DolbyAtmosExtensions) {
                        format.isDolbyAtmos()
                    }
                    val curSong = viewModel?.currentSong?.value
                    val hasAtmos = isAtmosFormat || curSong?.hasDolbyAtmos == true
                    com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.updateCurrentTrackAtmosStatus(
                        hasAtmosStream = hasAtmos,
                        mimeType = format.sampleMimeType,
                        channelCount = format.channelCount
                    )

                    checkAndApplyDacRouting()

                    if (currentStreamContentLength > 0 && player.duration > 0) {
                        computeAndApplyRealBitrate(currentStreamContentLength, player.duration)
                    }
                }
            }
        })

        return playerInstance.also {
            playerCrossmixProcessors[it] = filter
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (!audioFocusEnabled) return true
        if (audioManager == null) {
            audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val playbackAttrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAttrs)
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
            audioFocusRequest = request
            audioManager?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager?.requestAudioFocus(audioFocusChangeListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        if (audioManager == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let {
                audioManager?.abandonAudioFocusRequest(it)
            }
        } else {
            @Suppress("DEPRECATION")
            audioManager?.abandonAudioFocus(audioFocusChangeListener)
        }
    }

    /**
     * Format detection pipeline (rebuilt from scratch).
     *
     * Two-tier authority:
     *   Tier 1 — `resolvedStreamFormatTag`: Set once during stream URL resolution in
     *            loadAudio(). This is the ground-truth format from InnerTube/NewPipe
     *            and is NEVER cleared by ExoPlayer lifecycle callbacks. Only cleared
     *            on explicit song change (onMediaItemTransition).
     *   Tier 2 — ExoPlayer format inspection: Used only as a fallback for local files
     *            or when Tier 1 is unavailable (should be rare for streaming).
     *
     * `cachedAudioFormat` is the final formatted string cache for UI consumption.
     */

    /** Authoritative format tag from stream resolution — never touched by ExoPlayer callbacks */
    private var resolvedStreamFormatTag: String = ""

    private val probeOkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private var streamProbeJob: Job? = null
    @Volatile private var currentStreamContentLength: Long = -1L

    fun computeAndApplyRealBitrate(totalBytes: Long, durationMs: Long) {
        if (totalBytes <= 0 || durationMs <= 0) return
        val durationSec = durationMs / 1000.0
        if (durationSec <= 0) return
        val bps = (totalBytes * 8) / durationSec
        val kbps = (bps / 1000).toInt()
        if (kbps <= 0) return

        Log.d(TAG, "Calculated real streaming VBR bitrate: $kbps kbps (bytes: $totalBytes, duration: ${durationMs}ms)")

        // Re-derive active format tag with real bitrate
        val currentTag = resolvedStreamFormatTag.ifEmpty { getActiveAudioFormat() }
        val currentSource = com.codetrio.spatialflow.service.dac.UsbDacManager.liveSourceStats.value

        val codec = when {
            currentTag.contains("FLAC", ignoreCase = true) || currentSource.mimeType.contains("flac", ignoreCase = true) -> "FLAC"
            currentTag.contains("WAV", ignoreCase = true) || currentSource.mimeType.contains("wav", ignoreCase = true) -> "WAV"
            currentTag.contains("OPUS", ignoreCase = true) || currentSource.mimeType.contains("opus", ignoreCase = true) -> "OPUS"
            currentTag.contains("AAC", ignoreCase = true) || currentSource.mimeType.contains("mp4a", ignoreCase = true) || currentSource.mimeType.contains("aac", ignoreCase = true) -> "AAC"
            currentTag.contains("MP3", ignoreCase = true) || currentSource.mimeType.contains("mpeg", ignoreCase = true) -> "MP3"
            else -> detectFormatFromExoPlayer().split("•").firstOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: "OPUS"
        }

        val isLossless = codec == "FLAC" || codec == "WAV"

        // Sanity guard: A genuine Lossless/FLAC file cannot mathematically be less than 350 kbps.
        // If kbps < 350, it is guaranteed to be an HTTP chunk artifact or lossy stream. Never label it as Lossless or Hi-Res!
        if (isLossless && kbps < 350) {
            Log.w(TAG, "Rejecting implausible lossless bitrate $kbps kbps (bytes: $totalBytes) - preserving existing tag: $currentTag")
            return
        }

        // Update live source telemetry stats & stream diagnostics with verified bitrate
        StreamingDiagnostics.setEstimatedStreamBitrateBps(kbps * 1000)
        com.codetrio.spatialflow.service.dac.UsbDacManager.updateSourceStats(
            currentSource.copy(bitrateBps = kbps * 1000)
        )

        val newTag = when {
            isLossless || currentTag.contains("FLAC", true) || codec.equals("FLAC", true) -> {
                val realDepth = if (currentSource.bitDepth > 0) currentSource.bitDepth else 16
                val realRate = if (currentSource.sampleRateHz > 0) currentSource.sampleRateHz else 44100
                if (realDepth >= 24 || realRate > 48000) {
                    val rateKhz = if (realRate % 1000 == 0) "${realRate / 1000}" else "${realRate / 1000.0}"
                    "FLAC • ${realDepth}-bit / $rateKhz kHz"
                } else {
                    "FLAC • 16-bit / 44.1 kHz"
                }
            }
            codec.equals("OPUS", true) || currentTag.contains("OPUS", true) -> {
                "OPUS • $kbps kbps"
            }
            codec.equals("AAC", true) || currentTag.contains("AAC", true) -> {
                "AAC • $kbps kbps"
            }
            else -> {
                "$codec • $kbps kbps"
            }
        }

        setResolvedStreamFormat(newTag)
        viewModel?.updatePlaybackFormat(newTag)
        syncLiveTelemetryToDacManager()
    }

    private fun updateDiscordPresence(isPausedOverride: Boolean? = null) {
        val song = currentSong ?: (viewModel?.currentSongIndex?.value?.let { idx ->
            viewModel?.songList?.value?.getOrNull(idx)
        } ?: viewModel?.currentSong?.value) ?: return
        val pos = if (::playerManager.isInitialized) player.currentPosition else 0L
        val playing = if (isPausedOverride != null) !isPausedOverride else (if (::playerManager.isInitialized) player.isPlaying else false)
        serviceScope.launch {
            com.codetrio.spatialflow.discord.DiscordPresenceManager.updateNow(
                context = this@AudioPlaybackService,
                song = song,
                positionMs = pos,
                isPaused = !playing,
                isPlaying = playing
            )
        }
    }

    fun syncLiveTelemetryToDacManager() {
        val activePlayer = if (::playerManager.isInitialized && playerManager.nextPlayer?.isPlaying == true && !player.isPlaying) {
            playerManager.nextPlayer!!
        } else {
            player
        }
        val song = currentSong ?: (viewModel?.currentSongIndex?.value?.let { idx ->
            viewModel?.songList?.value?.getOrNull(idx)
        } ?: viewModel?.currentSong?.value)
        val fmt = activePlayer.audioFormat
        val currentSource = com.codetrio.spatialflow.service.dac.UsbDacManager.liveSourceStats.value

        val sampleRate = if ((fmt?.sampleRate ?: 0) > 0) fmt!!.sampleRate else (currentSource.sampleRateHz.takeIf { it > 0 } ?: 44100)
        val bitDepth = when (fmt?.pcmEncoding) {
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> {
                if (currentSource.sampleRateHz == sampleRate && currentSource.bitDepth in listOf(16, 24)) {
                    currentSource.bitDepth
                } else {
                    32
                }
            }
            C.ENCODING_PCM_16BIT -> {
                if (currentSource.sampleRateHz == sampleRate && currentSource.bitDepth == 24 &&
                    fmt.sampleMimeType?.contains("flac", ignoreCase = true) == true
                ) {
                    24
                } else {
                    16
                }
            }
            else -> if (fmt?.sampleMimeType?.contains("flac", ignoreCase = true) == true) 24 else (currentSource.bitDepth.takeIf { it > 0 } ?: 16)
        }
        val channels = if ((fmt?.channelCount ?: 0) > 0) fmt!!.channelCount else (currentSource.channelCount.takeIf { it > 0 } ?: 2)

        val activeTag = resolvedStreamFormatTag.ifEmpty { getActiveAudioFormat() }
        val rawMime = fmt?.sampleMimeType
            ?: (if (activeTag.contains("FLAC", true)) "audio/flac"
            else if (activeTag.contains("OPUS", true)) "audio/opus"
            else if (activeTag.contains("AAC", true)) "audio/mp4a-latm"
            else if (activeTag.contains("MP3", true)) "audio/mpeg"
            else currentSource.mimeType.takeIf { it != "Unknown" } ?: "audio/raw")

        val codecName = when {
            activeTag.contains("FLAC", ignoreCase = true) || rawMime.contains("flac", ignoreCase = true) -> "FLAC"
            activeTag.contains("OPUS", ignoreCase = true) || rawMime.contains("opus", ignoreCase = true) -> "OPUS"
            activeTag.contains("AAC", ignoreCase = true) || rawMime.contains("mp4a", ignoreCase = true) || rawMime.contains("aac", ignoreCase = true) -> "AAC"
            activeTag.contains("MP3", ignoreCase = true) || rawMime.contains("mpeg", ignoreCase = true) -> "MP3"
            activeTag.contains("WAV", ignoreCase = true) || rawMime.contains("wav", ignoreCase = true) -> "WAV"
            else -> detectFormatFromExoPlayer().split("•").firstOrNull()?.trim().takeIf { !it.isNullOrBlank() } ?: "PCM"
        }

        val calculatedBps = if (currentStreamContentLength > 0 && activePlayer.duration > 0) {
            ((currentStreamContentLength * 8) / (activePlayer.duration / 1000.0)).toInt()
        } else {
            fmt?.bitrate?.takeIf { it > 0 } ?: currentSource.bitrateBps
        }
        val finalBitrateBps = if (calculatedBps > 0) calculatedBps else currentSource.bitrateBps

        com.codetrio.spatialflow.service.dac.UsbDacManager.updateSourceStats(
            com.codetrio.spatialflow.service.dac.SourceAudioStats(
                title = song?.title,
                artist = song?.artist,
                codec = codecName,
                formatTag = activeTag.ifEmpty { "$codecName • $bitDepth-bit ${sampleRate / 1000.0}kHz" },
                mimeType = rawMime,
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                channelCount = channels,
                bitrateBps = finalBitrateBps,
                isPlaying = activePlayer.isPlaying
            )
        )
        com.codetrio.spatialflow.service.dac.UsbDacManager.updateTrackFormat(sampleRate, bitDepth, channels)
    }

    private fun probeStreamContentLength(uri: Uri, targetDurationMs: Long = 0L) {
        streamProbeJob?.cancel()
        currentStreamContentLength = -1L
        val urlStr = uri.toString()
        if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
            val file = File(uri.path ?: "")
            if (file.exists() && file.length() > 0) {
                currentStreamContentLength = file.length()
                val dur = if (targetDurationMs > 0) targetDurationMs else player.duration
                if (dur > 0) {
                    computeAndApplyRealBitrate(currentStreamContentLength, dur)
                }
            }
            return
        }

        streamProbeJob = serviceScope.launch(Dispatchers.IO) {
            try {
                // Defer length probe so it does not compete with ExoPlayer's initial chunk fetch
                kotlinx.coroutines.delay(2500L)
                val reqBuilder = okhttp3.Request.Builder()
                    .url(urlStr)
                    .header("Range", "bytes=0-0")
                    .header("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME} (Android)")
                    .get()
                if (com.codetrio.spatialflow.data.muzo.MuzoAccountManager.isMuzoMediaUrl(urlStr)) {
                    com.codetrio.spatialflow.data.muzo.MuzoAccountManager
                        .resolveMediaRequestHeaders(urlStr)
                        .forEach { (headerName, headerValue) ->
                            reqBuilder.header(headerName, headerValue)
                        }
                }
                val req = reqBuilder.build()

                probeOkHttpClient.newCall(req).execute().use { resp ->
                    var total = -1L
                    val contentRange = resp.header("Content-Range")
                    if (!contentRange.isNullOrBlank() && contentRange.contains("/")) {
                        val totalPart = contentRange.substringAfter("/").trim()
                        total = totalPart.toLongOrNull() ?: -1L
                    }
                    if (total <= 0L) {
                        total = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    }
                    if (total > 0L) {
                        currentStreamContentLength = total
                        withContext(Dispatchers.Main) {
                            val dur = if (targetDurationMs > 0) targetDurationMs else player.duration
                            if (dur > 0) {
                                computeAndApplyRealBitrate(total, dur)
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                Log.d(TAG, "Content length probe non-critical: ${e.message}")
            }
        }
    }

    fun getActiveAudioFormat(): String {
        // Fast path: return cached result
        if (cachedAudioFormat.isNotEmpty()) return cachedAudioFormat

        // Tier 1: Check authoritative resolved tag (from stream resolution)
        if (resolvedStreamFormatTag.isNotEmpty()) {
            cachedAudioFormat = resolvedStreamFormatTag
            return resolvedStreamFormatTag
        }

        // Tier 1b: Check YouTubeMusic.resolvedFormatTags map by videoId
        val videoId = getCurrentVideoId()
        if (!videoId.isNullOrEmpty()) {
            val fetchedTag = YouTubeMusic.getResolvedFormatTag(videoId)
            if (!fetchedTag.isNullOrEmpty()) {
                resolvedStreamFormatTag = fetchedTag
                cachedAudioFormat = fetchedTag
                return fetchedTag
            }
        }

        // Tier 2: ExoPlayer format inspection (local files, rare streaming fallback)
        if (Looper.myLooper() != Looper.getMainLooper()) return ""
        return detectFormatFromExoPlayer()
    }

    private var resolvedStreamProvider: String = ""

    fun getActiveStreamProvider(): String = resolvedStreamProvider

    fun setResolvedStreamProvider(provider: String) {
        if (provider.isNotBlank()) {
            resolvedStreamProvider = provider
            viewModel?.updatePlaybackProvider(provider)
            Log.d(TAG, "setResolvedStreamProvider: $provider")
        }
    }

    /**
     * Set the authoritative stream format tag. Called from loadAudio() after
     * stream URL resolution. This is the single source of truth for streaming formats.
     */
    fun setResolvedStreamFormat(tag: String) {
        if (tag.isNotBlank()) {
            resolvedStreamFormatTag = tag
            cachedAudioFormat = tag
            Log.d(TAG, "setResolvedStreamFormat: $tag")
        }
    }

    /**
     * Called ONLY on song change (media item transition). Clears both tiers
     * so the next song gets a fresh resolution.
     */
    fun clearFormatForSongChange() {
        resolvedStreamFormatTag = ""
        cachedAudioFormat = ""
        resolvedStreamProvider = ""
        currentStreamContentLength = -1L
        preUpgradeFallbackUri = null
        preUpgradeFormatTag = null
        preUpgradeProvider = null
        pendingUpgradeUrl = null
        pendingUpgradeVideoId = null
        streamProbeJob?.cancel()
        qualityUpgradeJob?.cancel()
        viewModel?.updatePlaybackFormat("")
        viewModel?.updatePlaybackProvider("")
        com.codetrio.spatialflow.service.dac.UsbDacManager.clearSourceStats()
        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.reset()
    }

    fun invalidateAudioFormatCache() {
        // Only clear the UI cache, NEVER touch resolvedStreamFormatTag.
        // This allows ExoPlayer callbacks to re-derive from the authoritative tag
        // without losing the ground-truth format.
        cachedAudioFormat = ""
    }

    private fun getCurrentVideoId(): String? {
        val song = this.currentSong
            ?: servicePlaylist.getOrNull(serviceCurrentIndex)
            ?: viewModel?.currentSongIndex?.value?.let { idx ->
                viewModel?.songList?.value?.getOrNull(idx)
            }
            ?: viewModel?.currentSong?.value

        return song?.videoId
            ?: song?.contentUri?.let { if (it.scheme == "innertube") it.host else null }
            ?: activeMediaPlayer.currentMediaItem?.mediaId?.takeIf { it.length == 11 }
    }

    private var qualityUpgradeJob: kotlinx.coroutines.Job? = null

    fun upgradeQualityNow() {
        val activeVid = getCurrentVideoId()
        if (activeVid.isNullOrBlank()) {
            com.codetrio.spatialflow.ui.SnackbarController.showMessage("No track playing to upgrade")
            return
        }
        val currentSong = this.currentSong ?: viewModel?.currentSong?.value
        val title = currentSong?.title ?: activeVid
        val artist = currentSong?.artist.orEmpty()
        val durSec = (player.duration / 1000L).takeIf { it > 0 } ?: currentSong?.duration?.takeIf { it > 0 }?.let { it / 1000L }
        val currentFormat = cachedAudioFormat.ifBlank { YouTubeMusic.getResolvedFormatTag(activeVid) }

        if (com.codetrio.spatialflow.service.quality.QualityUpgradeManager.isLosslessFormat(currentFormat)) {
            com.codetrio.spatialflow.ui.SnackbarController.showMessage("Already playing in Lossless ($currentFormat)")
            return
        }

        com.codetrio.spatialflow.service.quality.QualityUpgradeManager.askByHand(
            videoId = activeVid,
            title = title,
            artist = artist,
            durationSec = durSec,
            currentFormatTag = currentFormat,
            currentUrl = currentSourceUri?.toString()
        )
        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.notifyUpgradeStarted()
        lookForBetterCopy(activeVid)
    }

    private fun lookForBetterCopy(mediaId: String) {
        qualityUpgradeJob?.cancel()
        qualityUpgradeJob = serviceScope.launch(Dispatchers.Main) {
            val durSec = (player.duration / 1000L).takeIf { it > 0 }
            val upgraded = withContext(Dispatchers.IO) {
                val candidate = com.codetrio.spatialflow.service.quality.QualityUpgradeManager.lookAgain(
                    videoId = mediaId,
                    playingDurationSec = durSec,
                    context = this@AudioPlaybackService
                ) ?: return@withContext null
                if (!com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.isUpgradeUrlPlayable(candidate.url)) {
                    com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.markUrlFailed(candidate.url)
                    com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(mediaId)
                    com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.notifyUpgradeFailed(
                        "Lossless source unavailable; keeping current audio"
                    )
                    return@withContext null
                }
                candidate
            }
            if (upgraded != null && isActive) {
                swapInUpgradedStream(mediaId, upgraded)
            }
        }
    }

    private fun swapInUpgradedStream(mediaId: String, result: com.codetrio.spatialflow.data.sourcepool.LosslessStreamResult) {
        val activeVid = getCurrentVideoId()
        if (activeVid != mediaId) {
            Log.d(TAG, "Discarding upgraded stream for $mediaId: active track changed to $activeVid")
            return
        }

        if (isCrossfading || transportTransitions.isFading) {
            Log.d(TAG, "Crossfade active; shelving upgraded stream for $mediaId")
            com.codetrio.spatialflow.service.quality.QualityUpgradeManager.shelve(mediaId, result)
            return
        }

        val remainingMs = player.duration - player.currentPosition
        if (player.duration > 0 && remainingMs < com.codetrio.spatialflow.service.quality.QualityUpgradeManager.MIN_REMAINING_DURATION_MS) {
            Log.d(TAG, "Less than 15s remaining; skipping hot-swap for $mediaId")
            return
        }

        Log.i(TAG, "✨ Hot-swapping stream for $mediaId to ${result.formatTag} (${result.providerName})")
        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.notifyUpgradeStarted()

        val previousUri = currentSourceUri
        if (previousUri != null && previousUri.toString() != result.url) {
            preUpgradeFallbackUri = previousUri
            preUpgradeFormatTag = cachedAudioFormat.ifBlank { YouTubeMusic.getResolvedFormatTag(mediaId) }
            preUpgradeProvider = resolvedStreamProvider.ifBlank { YouTubeMusic.getResolvedProvider(mediaId) }
            pendingUpgradeUrl = result.url
            pendingUpgradeVideoId = mediaId
        }

        val currentPosition = player.currentPosition
        val wasPlaying = player.isPlaying
        val targetUri = result.url.toUri()
        currentSourceUri = targetUri
        hasReachedReadyForTrack = false
        cancelScheduledPreload()
        StreamingDiagnostics.onTrackStarted(
            isOnline = true,
            label = "${currentSongName.ifBlank { mediaId }} (${result.providerName})"
        )

        val currentIdx = player.currentMediaItemIndex
        val newMediaItem = buildMediaItem(targetUri)
        if (player.mediaItemCount > 0 && currentIdx in 0 until player.mediaItemCount) {
            player.replaceMediaItem(currentIdx, newMediaItem)
        } else {
            player.setMediaItem(newMediaItem)
        }
        player.seekTo(currentIdx.coerceAtLeast(0), currentPosition)
        player.prepare()
        if (wasPlaying) {
            player.play()
        }

        setResolvedStreamFormat(result.formatTag)
        setResolvedStreamProvider(result.providerName)
        YouTubeMusic.setResolvedFormatTag(mediaId, result.formatTag)
        YouTubeMusic.setResolvedProvider(mediaId, result.providerName)
        invalidateAudioFormatCache()
        viewModel?.updatePlaybackFormat(result.formatTag)
        viewModel?.updatePlaybackProvider(result.providerName)

        probeStreamContentLength(targetUri, player.duration.takeIf { it > 0 } ?: 0L)

        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.notifyUpgradeCompleted(result.formatTag, result.providerName)
        com.codetrio.spatialflow.ui.SnackbarController.showMessage("Upgraded to Lossless (${result.formatTag})")
    }

    /**
     * Tier 2: Detect format from ExoPlayer's actual decoded audio track.
     * Used for local files or as last resort for streaming content.
     */
    private fun detectFormatFromExoPlayer(): String {
        val format = player.audioFormat
        val uriString = currentSourceUri?.toString() ?: ""

        val sample = format?.sampleMimeType ?: ""
        var codecResult = when {
            sample.contains("opus", ignoreCase = true)                              -> "OPUS"
            sample.contains("aac", ignoreCase = true) ||
                    sample.contains("mp4a", ignoreCase = true)                      -> "AAC"
            sample.contains("mpeg", ignoreCase = true) ||
                    sample.contains("mp3", ignoreCase = true)                       -> "MP3"
            sample.contains("flac", ignoreCase = true)                              -> "FLAC"
            sample.contains("wav", ignoreCase = true) ||
                    sample.contains("wave", ignoreCase = true)                      -> "WAV"
            else -> {
                val codecs = format?.codecs ?: ""
                when {
                    codecs.contains("opus", ignoreCase = true)                      -> "OPUS"
                    codecs.contains("mp4a", ignoreCase = true) ||
                            codecs.contains("aac", ignoreCase = true)               -> "AAC"
                    codecs.contains("mp3", ignoreCase = true) ||
                            codecs.contains("mpeg", ignoreCase = true)              -> "MP3"
                    codecs.contains("flac", ignoreCase = true)                      -> "FLAC"
                    else -> {
                        val container = format?.containerMimeType ?: ""
                        when {
                            container.contains("opus", ignoreCase = true)           -> "OPUS"
                            container.contains("ogg", ignoreCase = true)            -> "OGG"
                            container.contains("aac", ignoreCase = true) ||
                                    container.contains("mp4a", ignoreCase = true)   -> "AAC"
                            container.contains("flac", ignoreCase = true)           -> "FLAC"
                            else                                                    -> ""
                        }
                    }
                }
            }
        }

        // Fallback to URI inspection if format was null/empty
        if (codecResult.isEmpty() && uriString.isNotEmpty()) {
            val uriLower = uriString.lowercase()
            codecResult = when {
                uriLower.contains("mime=audio/webm") ||
                        uriLower.contains("mime=audio%2fwebm") ||
                        uriLower.contains(".opus") ||
                        uriLower.contains("codecs=opus") ||
                        uriLower.contains("audio/opus") ||
                        uriLower.contains("webm") ||
                        uriLower.contains("itag=251") ||
                        uriLower.contains("itag=250") ||
                        uriLower.contains("itag=249")                           -> "OPUS"
                uriLower.contains("audio/flac") ||
                        uriLower.contains("mime=audio%2fflac") ||
                        uriLower.contains(".flac")                              -> "FLAC"
                uriLower.contains("mime=audio/mp4") ||
                        uriLower.contains("mime=audio%2fmp4") ||
                        uriLower.contains(".m4a") ||
                        uriLower.contains(".aac") ||
                        uriLower.contains("codecs=mp4a") ||
                        uriLower.contains("itag=140") ||
                        uriLower.contains("itag=139")                           -> "AAC"
                uriLower.contains(".mp3") ||
                        uriLower.contains("audio/mpeg") ||
                        uriLower.contains("audio/mp3")                          -> "MP3"
                uriLower.contains(".wav") ||
                        uriLower.contains("audio/wav")                          -> "WAV"
                else -> ""
            }
        }

        if (codecResult.isEmpty()) return ""

        // Lossless codecs: mark as lossless but still compute bitrate below
        val isLosslessCodec = codecResult == "FLAC" || codecResult == "WAV"

        var kbps = -1

        // 1. Inspect raw bitrate, ignoring 48000/44100 sample rate false positives in ExoPlayer Format for Opus/AAC
        val rawBitrate = if (format != null && format.bitrate > 0) format.bitrate else if (format != null && format.peakBitrate > 0) format.peakBitrate else -1
        if (rawBitrate > 0 && rawBitrate != 48000 && rawBitrate != 44100 && rawBitrate != 96000) {
            kbps = rawBitrate / 1000
        }

        // 2. If kbps is missing or was a sample rate false positive, calculate exact VBR bitrate from file size and duration
        if (kbps <= 0) {
            val durationMs = player.duration
            if (durationMs > 0) {
                if (currentStreamContentLength > 0) {
                    val durationSec = durationMs / 1000.0
                    val bps = (currentStreamContentLength * 8) / durationSec
                    kbps = (bps / 1000).toInt()
                } else {
                    val song = viewModel?.currentSongIndex?.value?.let { idx ->
                        viewModel?.songList?.value?.getOrNull(idx)
                    }
                    if (song != null && !song.path.isNullOrBlank()) {
                        val file = File(song.path)
                        if (file.exists() && file.length() > 0) {
                            val durationSec = durationMs / 1000.0
                            val bps = (file.length() * 8) / durationSec
                            kbps = (bps / 1000).toInt()
                        }
                    }
                }
            }
        }

        if (kbps <= 0 && !isLosslessCodec) {
            if (codecResult == "OPUS") kbps = 160
            else if (codecResult == "AAC") kbps = 128
            else if (codecResult == "MP3") kbps = 320
        }

        val result = when {
            isLosslessCodec && kbps > 0 -> "$codecResult • Lossless • $kbps kbps"
            isLosslessCodec             -> "$codecResult • Lossless"
            kbps > 0                    -> "$codecResult • $kbps kbps"
            else                        -> codecResult
        }
        cachedAudioFormat = result
        return result
    }

    fun setViewModel(vm: PlayerSharedViewModel?) {
        if (vm == null) {
            viewModelObservationJob?.cancel()
            viewModelObservationJob = null
            this.viewModel = null
            Log.d(TAG, "ViewModel detached from AudioPlaybackService (autonomous background playback continues)")
            return
        }
        val oldVm = this.viewModel
        if (oldVm != null && oldVm !== vm) {
            // Memory Leak Extermination: 
            // The old ViewModel instance became a zombie when the Activity was destroyed.
            // Before discarding it, copy its queue and playback state to the new UI ViewModel.
            vm.restoreStateFrom(oldVm)
            oldVm.cleanupBgScope()
        }
        this.viewModel = vm
        vm.hapticManager = hapticManager
        if (::playerManager.isInitialized) {
            playerManager.updateEffectsState(vm.effectsState.value)
            updateBaseVolume()
        }

        // Bidirectional synchronization: sync autonomous service state back to the newly attached ViewModel!
        val playerInitialized = isCastSessionActive || ::playerManager.isInitialized
        val isActivelyPlaying = if (playerInitialized) activeMediaPlayer.isPlaying else false
        val posMs = getActivePlaybackPositionMs().toInt()
        val durMs = if (playerInitialized) getActivePlaybackDurationMs().toInt() else 0
        if (servicePlaylist.isNotEmpty() || currentSong != null) {
            vm.syncFromService(
                songs = servicePlaylist,
                currentIndex = serviceCurrentIndex,
                currentSong = currentSong,
                isPlaying = isActivelyPlaying,
                positionMs = posMs,
                durationMs = durMs,
                isProcessing = this.isProcessing,
                playbackError = this.currentPlaybackError
            )
        } else {
            vm.postIsProcessing(this.isProcessing)
            vm.postPlaybackError(this.currentPlaybackError)
        }

        if (playerInitialized) {
            activeMediaPlayer.shuffleModeEnabled = serviceShuffleEnabled
        }
        vm.setShuffleEnabled(serviceShuffleEnabled)
        vm.setRepeatMode(serviceRepeatMode)
        
        // Single observation tree (Directives #3 & #6)
        viewModelObservationJob?.cancel()
        viewModelObservationJob = serviceScope.launch {
            launch {
                vm.repeatMode.collect { mode ->
                    serviceRepeatMode = mode
                    val exoMode = when (mode) {
                        PlayerSharedViewModel.REPEAT_ONE -> Player.REPEAT_MODE_ONE
                        PlayerSharedViewModel.REPEAT_ALL -> Player.REPEAT_MODE_ALL
                        else -> Player.REPEAT_MODE_OFF
                    }
                    if (player.repeatMode != exoMode) {
                        player.repeatMode = exoMode
                    }
                    remoteCastPlayer?.takeIf { isCastSessionActive }?.let { rPlayer ->
                        if (rPlayer.repeatMode != exoMode) {
                            rPlayer.repeatMode = exoMode
                        }
                    }
                    updateMediaSessionCustomLayout()
                }
            }
            launch {
                vm.isCurrentSongFavorite.collect {
                    updateMediaSessionCustomLayout()
                }
            }
            launch {
                vm.isShuffleEnabled.collect { enabled ->
                    serviceShuffleEnabled = enabled
                    if (player.shuffleModeEnabled != enabled) {
                        player.shuffleModeEnabled = enabled
                    }
                    remoteCastPlayer?.takeIf { isCastSessionActive }?.let { rPlayer ->
                        if (rPlayer.shuffleModeEnabled != enabled) {
                            rPlayer.shuffleModeEnabled = enabled
                        }
                    }
                    nextPredictedShuffleIndex = -1
                    updateMediaSessionCustomLayout()
                }
            }
            launch {
                vm.isAutoplayEnabled.collect { enabled ->
                    serviceAutoplayEnabled = enabled
                }
            }
            launch {
                vm.isSpatialAudioEnabled.collect { enabled ->
                    setSpatialAudioEnabled(enabled)
                }
            }
            launch {
                vm.songList.collect { songs ->
                    if (songs.isNotEmpty() && songs != servicePlaylist) {
                        servicePlaylist = songs
                    }
                }
            }
            launch {
                vm.currentSongIndex.collect { idx ->
                    if (idx in servicePlaylist.indices && idx != serviceCurrentIndex) {
                        serviceCurrentIndex = idx
                    }
                }
            }
        }
    }

    @JvmOverloads
    fun loadAudio(uri: Uri, startPosition: Long = -1) {
        shouldAutoPlay = false
        pendingSeekPos = startPosition
        resolveAndLoad(uri)
    }

    @JvmOverloads
    fun loadAndPlay(uri: Uri, startPosition: Long = -1) {
        shouldAutoPlay = true
        pendingSeekPos = startPosition
        resolveAndLoad(uri)
    }

    /**
     * Centralized execution gate resolving dynamic identifiers OUTSIDE the buffer pipeline
     * prior to injecting raw HTTP/File resource pointers into ExoPlayer.
     */
    private fun resolveAndLoad(uri: Uri) {
        playbackFlowStartMs = System.currentTimeMillis()
        originalSourceUri = uri
        setPlaybackErrorState(null)
        setProcessingState(true)
        if (uri.scheme == "innertube") {
            val videoId = uri.host
            if (videoId.isNullOrBlank()) {
                Log.w(TAG, "[PLAYBACK_STEP] resolveAndLoad aborted: missing host in $uri")
                setProcessingState(false)
                setPlaybackErrorState("Invalid track ID")
                return
            }

            // Check if pre-resolved stream or local downloaded file exists
            val targetSong = servicePlaylist.find { it.videoId == videoId || it.id.toString() == videoId }
                             ?: viewModel?.songList?.value?.find { it.videoId == videoId || it.id.toString() == videoId }
                             ?: this@AudioPlaybackService.currentSong
                             ?: viewModel?.currentSong?.value
            Log.i(TAG, "[PLAYBACK_STEP] resolveAndLoad start videoId=$videoId title=\"${targetSong?.title}\" seekMs=$pendingSeekPos autoPlay=$shouldAutoPlay")
            val preResolvedUri = targetSong?.let { queuePreloader.getResolvedUri(it.id) }
            if (preResolvedUri != null) {
                Log.d(TAG, "[PLAYBACK_STEP] resolveAndLoad pre-resolved cache HIT for $videoId -> ${preResolvedUri.host} (itag=${preResolvedUri.getQueryParameter("itag")})")
                resolveJob?.cancel()
                resolveTargetSongId = null
                loadAudioInternal(preResolvedUri)
                return
            }

            // INSTANT CANCELLATION: Kill any in-flight resolution immediately
            resolveJob?.cancel()
            resolveTargetSongId = videoId

            acquireResolutionWakeLock() // Keep CPU awake only until ExoPlayer.prepare() takes over via setWakeMode
            resolveJob = serviceScope.launch(Dispatchers.IO) {
                try {
                    val localUri = targetSong?.let {
                        SongDownloader.getDownloadedSongUri(this@AudioPlaybackService, it)
                    }
                    ensureActive()
                    if (resolveTargetSongId != videoId) return@launch

                    if (localUri != null) {
                        Log.d(TAG, "[PLAYBACK_STEP] resolveAndLoad offline file HIT for $videoId: $localUri")
                        resolveTargetSongId = null
                        setResolvedStreamProvider("Local Device Storage (Direct File)")
                        withContext(Dispatchers.Main) {
                            loadAudioInternal(localUri)
                        }
                        return@launch
                    }

                    val prefs = getSharedPreferences("AppSettings", MODE_PRIVATE)
                    if (prefs.getBoolean("offline_only_mode", false)) {
                        Log.w(TAG, "[PLAYBACK_STEP] resolveAndLoad blocked: offline_only_mode=true for $videoId")
                        setProcessingState(false)
                        viewModel?.setIsPlaying(false)
                        setPlaybackErrorState("Offline Only Mode is enabled")
                        withContext(Dispatchers.Main) {
                            com.codetrio.spatialflow.ui.SnackbarController.showMessage("Offline Only Mode is enabled")
                        }
                        return@launch
                    }

                    Log.d(TAG, "[PLAYBACK_STEP] resolveAndLoad resolving remote stream for $videoId...")

                    val targetVideoId = if (videoId.length != 11) {
                        val query = targetSong?.let { "${it.artist} ${it.title}".trim() } ?: videoId
                        val searchRes = YouTubeMusic.search(query, com.codetrio.spatialflow.data.innertube.SearchFilter.SONGS).getOrNull()
                        val match = searchRes?.items?.filterIsInstance<com.codetrio.spatialflow.data.innertube.SearchItem.Song>()?.firstOrNull()?.song
                        Log.d(TAG, "[PLAYBACK_STEP] resolveAndLoad mapped query=\"$query\" -> videoId=${match?.videoId}")
                        match?.videoId ?: videoId
                    } else videoId

                    // Fetch stream URL directly on IO (zero Main-thread frame stall before stream request)
                    val attempts = streamRetryAttempts.getOrDefault(videoId, 0)
                    val isRetry = attempts > 0
                    val overrideOpus = if (attempts >= 2) false else null
                    val streamResult = streamRepository.getStreamUrl(
                        videoId = targetVideoId,
                        title = targetSong?.title,
                        artist = targetSong?.artist,
                        overridePreferOpus = overrideOpus,
                        isRetry = isRetry,
                        durationMs = targetSong?.duration?.takeIf { it > 0 }
                    )
                    val streamUrl = (streamResult as? com.codetrio.spatialflow.domain.error.Result.Success)?.data

                    // Guard: If user clicked another song while we were resolving, abort silently
                    ensureActive()
                    if (resolveTargetSongId != videoId) {
                        Log.d(TAG, "Stale resolution for $videoId discarded (target changed to $resolveTargetSongId)")
                        return@launch
                    }

                    if (!streamUrl.isNullOrEmpty()) {
                        if (isRetry) {
                            streamRetryAttempts.remove(videoId)
                        }
                        val resolvedTag = YouTubeMusic.getResolvedFormatTag(targetVideoId)
                            ?: YouTubeMusic.getResolvedFormatTag(videoId)
                        if (!resolvedTag.isNullOrEmpty()) {
                            // Set the authoritative Tier 1 format BEFORE starting ExoPlayer
                            setResolvedStreamFormat(resolvedTag)
                            viewModel?.updatePlaybackFormat(resolvedTag)
                        }
                        val resolvedProvider = YouTubeMusic.getResolvedProvider(targetVideoId)
                            ?: YouTubeMusic.getResolvedProvider(videoId)
                        if (!resolvedProvider.isNullOrEmpty()) {
                            setResolvedStreamProvider(resolvedProvider)
                        }

                        // REALTIME QUALITY UPGRADE: If playback started on lossy fallback, queue for background second look
                        val songTitle = targetSong?.title ?: videoId
                        val songArtist = targetSong?.artist.orEmpty()
                        val durSec = targetSong?.duration?.takeIf { it > 0 }?.let { it / 1000L }
                        val queuedForUpgrade = com.codetrio.spatialflow.service.quality.QualityUpgradeManager.settledForLess(
                            videoId = videoId,
                            title = songTitle,
                            artist = songArtist,
                            durationSec = durSec,
                            currentFormatTag = resolvedTag,
                            currentUrl = streamUrl
                        )

                        withContext(Dispatchers.Main) {
                            ensureActive()
                            loadAudioInternal(streamUrl.toUri(), keepPlayingUntilReady = (pendingSeekPos <= 0 && player.isPlaying))

                            if (queuedForUpgrade) {
                                lookForBetterCopy(videoId)
                            }
                        }

                        // Asynchronously fetch and apply resume position with a 2-second timeout
                        if (pendingSeekPos <= 0 && targetVideoId.length == 11) {
                            launch(Dispatchers.IO) {
                                val position = kotlinx.coroutines.withTimeoutOrNull(2000L.milliseconds) {
                                    val posResult = streamRepository.getPlaybackPosition(targetVideoId)
                                    (posResult as? com.codetrio.spatialflow.domain.error.Result.Success)?.data ?: 0L
                                } ?: return@launch

                                if (position > 2000L) {
                                    withContext(Dispatchers.Main) {
                                        Log.d(TAG, "Synced cross-device playback position: ${position}ms asynchronously")
                                        pendingSeekPos = position
                                        // If player already started playing from 0, seek it now
                                        if (player.playbackState == Player.STATE_READY) {
                                            player.seekTo(position)
                                            pendingSeekPos = -1
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val (httpCode, lastDetail) = YouTubeMusic.getLastStreamError(targetVideoId)
                            ?: YouTubeMusic.getLastStreamError(videoId)
                            ?: (null to ((streamResult as? com.codetrio.spatialflow.domain.error.Result.Error)?.error?.name ?: "Unknown error"))
                        val displayReason = httpCode?.let { "HTTP $it" } ?: lastDetail.take(80)
                        Log.e(TAG, "[PLAYBACK_STEP] resolveAndLoad FAILED for $videoId ($targetVideoId) http=$httpCode reason=$lastDetail elapsed=${System.currentTimeMillis() - playbackFlowStartMs}ms")
                        setProcessingState(false)
                        consecutivePlaybackFailures++
                        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
                        if (songs.size <= 1 || consecutivePlaybackFailures >= 3) {
                            Log.e(TAG, "[PLAYBACK_STEP] Halting playback on failure ($displayReason) failures=$consecutivePlaybackFailures queueSize=${songs.size}")
                            viewModel?.setIsPlaying(false)
                            setPlaybackErrorState("Unable to load ($displayReason). Tap Retry.")
                            withContext(Dispatchers.Main) {
                                com.codetrio.spatialflow.ui.SnackbarController.showMessage("Stream failed: $displayReason")
                            }
                        } else {
                            handler.postDelayed({
                                playNext(force = true)
                            }, 600)
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    if (resolveTargetSongId == videoId) {
                        setProcessingState(false)
                    }
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "[PLAYBACK_STEP] resolveAndLoad EXCEPTION for $videoId: ${t.message}", t)
                    if (resolveTargetSongId == videoId) {
                        setProcessingState(false)
                        viewModel?.setIsPlaying(false)
                        setPlaybackErrorState("Playback error: ${t.message ?: t::class.simpleName}. Tap Retry.")
                    }
                } finally {
                    releaseResolutionWakeLock()
                }
            }
        } else {
            // Local or pre-determined resource, injection is instant
            resolveJob?.cancel()
            resolveTargetSongId = null
            var targetUri = uri
            if (uri.scheme == "content") {
                val canOpen = try {
                    contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                } catch (e: SecurityException) {
                    false
                } catch (e: java.io.IOException) {
                    false
                }
                if (!canOpen) {
                    val currentSong = viewModel?.currentSong?.value
                    val directPath = currentSong?.path
                    if (!directPath.isNullOrBlank()) {
                        val file = File(directPath)
                        if (file.exists() && file.canRead()) {
                            Log.i(TAG, "Content URI unreadable, falling back to direct file: $directPath")
                            targetUri = Uri.fromFile(file)
                        }
                    }
                }
            } else if (uri.scheme == "telegram") {
                val registeredTrack = com.codetrio.spatialflow.telegram.TelegramTrackRegistry.find(uri.toString())
                    ?: this@AudioPlaybackService.currentSong?.let { com.codetrio.spatialflow.telegram.TelegramTrackRegistry.getById(it.id) }
                    ?: viewModel?.currentSong?.value?.let { com.codetrio.spatialflow.telegram.TelegramTrackRegistry.getById(it.id) }
                if (registeredTrack != null) {
                    val formatTag = registeredTrack.toFormatTag()
                    val providerName = if (registeredTrack.isLossless) "Telegram Lossless" else "Telegram"
                    currentStreamContentLength = registeredTrack.sizeBytes
                    setResolvedStreamProvider(providerName)
                    setResolvedStreamFormat(formatTag)
                    viewModel?.updatePlaybackFormat(formatTag)

                    val averageBitrateKbps = if (registeredTrack.durationSeconds > 0 && registeredTrack.sizeBytes > 0) {
                        (registeredTrack.sizeBytes * 8 / registeredTrack.durationSeconds / 1000).toInt()
                    } else 0

                    if (registeredTrack.thumbnailFileId > 0) {
                        serviceScope.launch(Dispatchers.IO) {
                            val hqUrl = com.codetrio.spatialflow.telegram.TelegramClient.downloadThumbnailFile(registeredTrack.thumbnailFileId)
                            if (!hqUrl.isNullOrBlank()) {
                                val song = this@AudioPlaybackService.currentSong
                                if (song != null && (song.data == registeredTrack.mediaId || song.contentUri.toString() == registeredTrack.mediaId)) {
                                    song.thumbnailUrl = hqUrl
                                    withContext(Dispatchers.Main) {
                                        setSongMetadataByUrl(song.title, song.thumbnailUrl, song.id.toString(), song.artist)
                                    }
                                }
                            }
                        }
                    }
                    if (averageBitrateKbps > 0) {
                        com.codetrio.spatialflow.service.dac.UsbDacManager.updateSourceStats(
                            com.codetrio.spatialflow.service.dac.UsbDacManager.liveSourceStats.value.copy(
                                bitrateBps = averageBitrateKbps * 1000,
                                mimeType = registeredTrack.mimeType,
                            )
                        )
                    }
                } else {
                    setResolvedStreamProvider("Telegram")
                }
            }
            loadAudioInternal(targetUri)
        }
    }

    /**
     * The Ultimate Solution: Proactively builds the native ExoPlayer queue by resolving the NEXT track
     * in background and adding it to the pipeline BEFORE the current track completes.
     */
    private fun preloadNextSongIntoQueue() {
        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
        if (songs.isEmpty()) return
        
        // Shuffle-aware next index prediction (idempotent across calls)
        val nextIndex = peekNextSongIndex() 
        if (nextIndex < 0 || nextIndex >= songs.size) {
            return
        }
        
        val nextSong = songs[nextIndex]
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if ((preloadJob?.isActive == true && lastPreloadNextSongId == nextSong.id) ||
            (lastPreloadNextSongId == nextSong.id && nowMs - lastPreloadRequestedAtMs < 1500L)
        ) {
            return
        }
        lastPreloadNextSongId = nextSong.id
        lastPreloadRequestedAtMs = nowMs
        Log.d(TAG, "Initializing proactive queue preloading for native transition: ${nextSong.title}")

        val currentIdx = if (serviceCurrentIndex in songs.indices) serviceCurrentIndex else (viewModel?.currentSongIndex?.value ?: 0)
        val mode = com.codetrio.spatialflow.util.QualityModeSelector.getActiveQualityMode(applicationContext)
        val depth = com.codetrio.spatialflow.util.QualityModeSelector.getPreloadDepth(mode)

        queuePreloader.updatePreloadQueue(songs, currentIdx, depth = 1, explicitNextSong = nextSong)
        artworkPreloader.preloadQueueArtwork(songs, currentIdx, lookaheadDepth = 1)

        preloadJob?.cancel()
        preloadJob = serviceScope.launch {
            var nextUri = nextSong.contentUri

            // 1. Check pre-resolved cache, local download & resolve if online source
            val targetVideoId = nextSong.videoId?.ifBlank { null }
                ?: (if (nextSong.contentUri.scheme == "innertube") nextSong.contentUri.host else null)
            val preResolved = queuePreloader.getResolvedUri(nextSong.id)
            if (preResolved != null) {
                nextUri = preResolved
                Log.d(TAG, "Preloader cache hit for next song stream: $nextUri")
            } else {
                // Resolved lazily and on IO: this touches MediaStore and external storage, and
                // is pointless when the preloader cache already answered above.
                val localUri = withContext(Dispatchers.IO) {
                    SongDownloader.getDownloadedSongUri(this@AudioPlaybackService, nextSong)
                }
                if (localUri != null) {
                    nextUri = localUri
                    Log.d(TAG, "Preloader redirected next song to local offline file: $localUri")
                } else if (!targetVideoId.isNullOrEmpty()) {
                    acquireResolutionWakeLock()
                    val resolvedUrl = try {
                        withContext(Dispatchers.IO) {
                            YouTubeMusic.getStreamUrl(
                                videoId = targetVideoId,
                                title = nextSong.title,
                                artist = nextSong.artist,
                                durationMs = nextSong.duration.takeIf { it > 0 }
                            ).getOrNull()
                        }
                    } finally {
                        releaseResolutionWakeLock()
                    }
                    if (!resolvedUrl.isNullOrEmpty()) {
                        nextUri = resolvedUrl.toUri()
                        queuePreloader.putResolvedUri(nextSong.id, nextUri)
                        Log.d(TAG, "Next track stream URL pre-resolved successfully")
                    }
                }
            }

            // 2. Warm-inject into ExoPlayer Natively with target-song and job active checks
            withContext(Dispatchers.Main) {
                // Safety Verification: confirm job is active & target next song hasn't changed
                ensureActive()
                val activeSongs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
                val currentNextIdx = peekNextSongIndex()
                val currentNextSong = activeSongs.getOrNull(currentNextIdx)
                if (currentNextSong?.id != nextSong.id) {
                    Log.d(TAG, "Preload target song changed from ${nextSong.title} to ${currentNextSong?.title}, aborting stale queue mutation")
                    return@withContext
                }

                val shouldMix = (crossfadeDurationMs > 0 || crossmixMode == CrossmixMode.CROSSMIX)

                if (shouldMix) {
                    if (nextUri.scheme != "innertube") {
                        playerManager.prepareNextPlayer(
                            uri = nextUri,
                            title = nextSong.title,
                            artist = nextSong.artist,
                            mediaId = nextSong.id.toString(),
                            viewModel = viewModel
                        ) { wrapper ->
                            handler.post {
                                playerManager.cancelCrossfade()
                            }
                        }
                    }
                } else {
                    if (player.mediaItemCount < 2 && nextUri.scheme != "innertube") {
                        val nextItem = buildMediaItem(nextUri, nextSong.title, nextSong.artist, nextSong.id.toString(), nextSong.getAlbumArtUri())
                        player.addMediaItem(nextItem)
                        Log.d(TAG, "⚡ SUCCESSFULLY HOT-QUEUED NEXT SONG INTO NATIVE PIPELINE! READY FOR ZERO-GAP TRANSITION.")
                    }
                }
            }
        }
    }

    fun refreshNativeQueue() {
        // Clear out any currently preloaded next song
        if (crossfadeDurationMs > 0) {
            playerManager.cancelCrossfade()
        } else {
            // Keep the currently playing item (index 0) but remove the next ones
            while (player.mediaItemCount > 1) {
                player.removeMediaItem(1)
            }
        }
        // Force a fresh proactive preload with the newly updated queue
        preloadNextSongIntoQueue()
    }

    fun play(useTransition: Boolean = true) {
        if (isCastSessionActive) {
            remoteCastPlayer?.let { rPlayer ->
                if (rPlayer.currentMediaItem == null) {
                    val uri = viewModel?.songUri?.value ?: originalSourceUri
                    if (uri != null) {
                        val pos = viewModel?.currentPosition?.value ?: 0
                        loadAndPlay(uri, pos.toLong())
                        return
                    }
                }
                if (rPlayer.playbackState == Player.STATE_ENDED) {
                    rPlayer.seekTo(0)
                }
                rPlayer.play()
            }
            return
        }
        if (useTransition && transportTransitions.enabled && !isBitPerfectNow() && !isCrossfading && !crossmixDirector.isTransitioning) {
            transportTransitions.play()
            return
        }
        playRaw()
    }

    fun retryCurrentPlayback() {
        val song = this.currentSong ?: viewModel?.currentSong?.value
        val uri = originalSourceUri ?: currentSourceUri ?: song?.contentUri ?: viewModel?.songUri?.value ?: run {
            setProcessingState(false)
            return
        }
        val resumePos = activeMediaPlayer.currentPosition.takeIf { it > 0L }
            ?: (viewModel?.currentPosition?.value?.toLong()?.takeIf { it > 0L } ?: 0L)
        val vid = if (uri.scheme == "innertube") uri.host else song?.videoId
        Log.i(TAG, "[PLAYBACK_STEP] Manual Retry triggered uri=$uri vid=$vid resumePos=${resumePos}ms")
        consecutivePlaybackFailures = 0
        rebufferDetector.reset()
        setPlaybackErrorState(null)
        setProcessingState(true)
        if (!vid.isNullOrBlank()) {
            streamRetryAttempts.remove(vid)
            watchdogRetryAttempts.entries.removeIf { it.key == vid || it.key == uri.toString() }
            YouTubeMusic.invalidateStreamCache(vid)
            com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.invalidate(vid)
        }
        song?.id?.let { queuePreloader.invalidate(it) }
        loadAndPlay(uri, resumePos)
    }

    fun playRaw() {
        if (isCastSessionActive) {
            remoteCastPlayer?.let { rPlayer ->
                rPlayer.play()
            }
            return
        }
        Log.d(TAG, "play: player.currentMediaItem = ${player.currentMediaItem}, isPlaying = ${player.isPlaying}")
        if (currentPlaybackError != null && (player.currentMediaItem == null || player.playbackState == Player.STATE_IDLE)) {
            retryCurrentPlayback()
            return
        }
        if (player.currentMediaItem == null) {
            val uri = viewModel?.songUri?.value
            if (uri != null) {
                val pos = viewModel?.currentPosition?.value ?: 0
                loadAndPlay(uri, pos.toLong())
                return
            } else {
                setProcessingState(false)
            }
        }
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
        } else if (player.playbackState == Player.STATE_IDLE && player.currentMediaItem != null) {
            player.prepare()
        }
        if (!player.isPlaying) {
            wasPausedByFocusLoss = false
            if (requestAudioFocus()) {
                if (player.volume == 0f) {
                    applyCurrentBaseVolume()
                }
                player.play()
                if (isCrossfading) {
                    nextPlayer?.play()
                }
            } else {
                Log.w(TAG, "play: Audio focus request denied.")
            }
        }
    }

    fun pause(useTransition: Boolean = true) {
        if (isCastSessionActive) {
            remoteCastPlayer?.let { rPlayer ->
                rPlayer.pause()
                PlaybackStateManager.savePosition(applicationContext, rPlayer.currentPosition)
            }
            return
        }
        if (useTransition && transportTransitions.enabled && !isBitPerfectNow() && !isCrossfading && !crossmixDirector.isTransitioning && player.isPlaying) {
            transportTransitions.pause()
            return
        }
        pauseRaw()
    }

    fun pauseRaw() {
        if (isCastSessionActive) {
            remoteCastPlayer?.pause()
            return
        }
        Log.d(TAG, "pause: isPlaying = ${player.isPlaying}, isCrossfading = $isCrossfading")
        transportTransitions.cancel()
        player.pause()
        try { hapticManager.resetPlayoutState() } catch (_: Exception) {}
        if (isCrossfading) {
            nextPlayer?.pause()
        }
        if (::playerManager.isInitialized) {
            PlaybackStateManager.savePosition(applicationContext, player.currentPosition)
        }
        if (!wasPausedByFocusLoss) {
            abandonAudioFocus()
        }
    }

    fun setShuffleModeEnabled(enabled: Boolean) {
        if (player.shuffleModeEnabled != enabled) {
            player.shuffleModeEnabled = enabled
        }
        remoteCastPlayer?.takeIf { isCastSessionActive }?.let { rPlayer ->
            if (rPlayer.shuffleModeEnabled != enabled) {
                rPlayer.shuffleModeEnabled = enabled
            }
        }
    }

    fun stop() {
        transportTransitions.cancel()
        if (isCastSessionActive) {
            remoteCastPlayer?.stop()
        }
        player.stop()
        try { hapticManager.resetPlayoutState() } catch (_: Exception) {}
        if (isCrossfading) {
            playerManager.cancelCrossfade()
        }
        abandonAudioFocus()
    }

    fun seekTo(position: Int) {
        if (isCastSessionActive) {
            remoteCastPlayer?.let { rPlayer ->
                pendingSeekPos = -1
                rPlayer.seekTo(position.toLong())
                val dur = rPlayer.duration.takeIf { it > 0 } ?: (currentSong?.duration?.takeIf { it > 0 } ?: -1L)
                viewModel?.setCurrentPosition(position)
                if (dur > 0) viewModel?.setDuration(dur.toInt())
            }
            return
        }
        try { hapticManager.resetPlayoutState() } catch (_: Exception) {}
        transportTransitions.cancel()
        if (isCrossfading) {
            playerManager.cancelCrossfade()
            // Re-trigger preload after seek settles
            handler.postDelayed({ preloadNextSongIntoQueue() }, 1000)
        }
        AutoMixUiState.mixing.value = false
        AutoMixUiState.transitionWindow.value = null
        playerManager.mainTransitionFilter.clear()
        pendingSeekPos = -1
        player.seekTo(position.toLong())

        val dur = player.duration.takeIf { it > 0 } ?: (currentSong?.duration?.takeIf { it > 0 } ?: -1L)
        val pos = position.toLong()
        viewModel?.setCurrentPosition(position)
        if (dur > 0) {
            viewModel?.setDuration(dur.toInt())
        }
        if (crossmixMode == CrossmixMode.CROSSMIX && !isBitPerfectNow()) {
            lastTelemetryUpdateMs = 0L
            crossmixDirector.onUserSeek()
        } else if (crossfadeDurationMs > 0 && !isBitPerfectNow()) {
            if (nextPlayer == null) {
                preloadNextSongIntoQueue()
            }
            lastTelemetryUpdateMs = 0L
            checkPlaybackMilestones(pos, if (dur > 0) dur else player.duration)
        }
    }

    fun playSongAtIndex(index: Int) {
        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
        if (index !in songs.indices) {
            Log.w(TAG, "playSongAtIndex: Invalid index $index for playlist of size ${songs.size}")
            return
        }
        servicePlaylist = songs
        serviceCurrentIndex = index
        nextPredictedShuffleIndex = -1
        val song = songs[index]
        currentSong = song
        currentSongName = song.title
        currentArtist = song.artist
        song.id.let { servicePlayedShuffledIds.add(it) }

        if (song.thumbnailUrl != null) {
            setSongMetadataByUrl(song.title, song.thumbnailUrl, song.id.toString(), song.artist)
        } else {
            setSongMetadataForLocalSong(song)
        }
        if (!song.videoId.isNullOrEmpty()) {
            telemetryManager.onSongChanged(song.videoId!!, song.duration)
        }
        if (::lastFmScrobbleManager.isInitialized) {
            lastFmScrobbleManager.onTrackChanged(song)
        }
        updateDiscordPresence()
        PlaybackStateManager.saveState(applicationContext, song, 0L, songs, index)
        syncLiveTelemetryToDacManager()

        viewModel?.let { vm ->
            vm.updateSongIndexOnly(index)
            vm.setCurrentSong(song)
        }

        var uri = song.contentUri
        if (!song.videoId.isNullOrEmpty() && uri.scheme != "innertube" && uri.scheme != "file" && uri.scheme != "content") {
            uri = "innertube://${song.videoId}".toUri()
        }

        loadAndPlay(uri)
        checkQueueAndFetchMore()
    }

    /**
     * Reinitializes the live playback engine, flushes preloader/extractor caches,
     * clears failure tracking, and cleanly restarts the active track at its current position.
     */
    fun resetPlaybackEngine(restartCurrentTrack: Boolean = true) {
        serviceScope.launch(Dispatchers.Main) {
            resolveJob?.cancel()
            resolveTargetSongId = null
            crossmixDirector.release()
            if (::playerManager.isInitialized) {
                playerManager.cancelCrossfade()
            }

            consecutivePlaybackFailures = 0
            streamRetryAttempts.clear()
            queuePreloader.invalidateAll()
            queuePreloader.clearCache()
            YouTubeMusic.clearCache()

            if (restartCurrentTrack) {
                val song = currentSong
                if (song != null) {
                    val wasPlaying = player.playWhenReady
                    val currentPos = player.currentPosition.coerceAtLeast(0L)
                    player.pause()
                    player.stop()
                    player.clearMediaItems()

                    var uri = song.contentUri
                    if (!song.videoId.isNullOrEmpty() && uri.scheme != "innertube" && uri.scheme != "file" && uri.scheme != "content") {
                        uri = "innertube://${song.videoId}".toUri()
                    }
                    if (wasPlaying) {
                        loadAndPlay(uri, currentPos)
                    } else {
                        loadAudio(uri, currentPos)
                    }
                }
            }
        }
    }

    fun playPrevious(useTransition: Boolean = true) {
        if (isCastSessionActive) {
            playPreviousRaw()
            return
        }
        if (useTransition && transportTransitions.enabled && transportEffect != TransportEffect.OFF && !isBitPerfectNow() && !isCrossfading && !crossmixDirector.isTransitioning && player.isPlaying) {
            transportTransitions.skipPrevious()
            return
        }
        playPreviousRaw()
    }

    fun playPreviousRaw() {
        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
        if (songs.isEmpty()) {
            viewModel?.playPreviousSong()
            return
        }

        val pos = activeMediaPlayer.currentPosition
        if (pos > 3000) {
            activeMediaPlayer.seekTo(0)
            return
        }

        val prevIndex = run {
            val p = serviceCurrentIndex - 1
            if (p < 0) {
                if (serviceRepeatMode == PlayerSharedViewModel.REPEAT_ALL) songs.size - 1 else 0
            } else p
        }

        if (prevIndex in songs.indices) {
            playSongAtIndex(prevIndex)
        }
    }

    fun playNext(force: Boolean = false, useTransition: Boolean = true) {
        if (isCastSessionActive) {
            playNextRaw(force)
            return
        }
        if (!force && useTransition && transportTransitions.enabled && transportEffect != TransportEffect.OFF && !isBitPerfectNow() && !isCrossfading && !crossmixDirector.isTransitioning && player.isPlaying) {
            transportTransitions.skipNext()
            return
        }
        playNextRaw(force)
    }

    fun playNextRaw(force: Boolean = false) {
        if (!force && !isCastSessionActive && crossfadeDurationMs > 0 && nextPlayer != null && !isCrossfading && !isBitPerfectNow()) {
            startCrossfadeOut()
            return
        }

        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
        if (songs.isEmpty()) {
            viewModel?.playNextSong(force)
            return
        }

        viewModel?.let { vm ->
            if (!force) {
                if (vm.sleepTimerMode.value == PlayerSharedViewModel.SleepTimerMode.END_OF_SONG) {
                    pause()
                    vm.setSleepTimerMode(PlayerSharedViewModel.SleepTimerMode.OFF)
                    return
                }
                if (vm.sleepTimerMode.value == PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE && serviceCurrentIndex == songs.size - 1) {
                    pause()
                    vm.setSleepTimerMode(PlayerSharedViewModel.SleepTimerMode.OFF)
                    return
                }
            }
        }

        val nextIndex = peekNextSongIndex(ignoreRepeatOne = force)
        if (nextIndex >= 0 && nextIndex < songs.size) {
            playSongAtIndex(nextIndex)
        } else if (serviceAutoplayEnabled) {
            fetchAutoplayContinuation { success ->
                if (success) {
                    val newNextIndex = peekNextSongIndex(ignoreRepeatOne = true)
                    if (newNextIndex in servicePlaylist.indices) {
                        playSongAtIndex(newNextIndex)
                    } else {
                        pause()
                    }
                } else {
                    pause()
                }
            }
        } else {
            pause()
        }
    }

    private var cachedArtworkBitmap: Bitmap? = null
    private var cachedArtworkBytes: ByteArray? = null

    /** Encodes artwork for the media session. Callers must be off the main thread. */
    private fun compressArtwork(bitmap: Bitmap): ByteArray {
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
        return stream.toByteArray()
    }

    /**
     * Returns already-encoded artwork bytes, or null if they aren't ready yet. This is
     * deliberately non-blocking: encoding happens in [setSongMetadata] off the main thread, and
     * that call also refreshes the media item once the bytes land, so a miss here is transient.
     */
    private fun getCachedArtworkBytes(bitmap: Bitmap?): ByteArray? {
        if (bitmap == null) return null
        return if (bitmap === cachedArtworkBitmap) cachedArtworkBytes else null
    }

    internal fun buildMediaItem(uri: Uri): MediaItem {
        val currentSong = this.currentSong ?: viewModel?.currentSong?.value
        val songId = currentSong?.id?.toString() ?: ""
        if (currentSong != null) {
            currentSongName = currentSong.title
        }
        return buildMediaItem(uri, currentSongName, currentSong?.artist ?: "Unknown Artist", songId, currentSong?.getAlbumArtUri())
    }

    internal fun buildMediaItem(uri: Uri, title: String, artist: String, songId: String = "", artworkUri: Uri? = null): MediaItem {
        val metadataBuilder = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
        
        val effectiveArtworkUri = artworkUri ?: if (title == currentSongName) currentSong?.getAlbumArtUri() else null
        effectiveArtworkUri?.let {
            metadataBuilder.setArtworkUri(it)
        }

        // Use cached compressed cover bytes for active track
        if (title == currentSongName) {
            getCachedArtworkBytes(currentAlbumArt)?.let { bytes ->
                metadataBuilder.setArtworkData(bytes, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }
        }
        
        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(songId) // Stable ID for shuffle-mode resync
            .setMediaMetadata(metadataBuilder.build())

        var detectedMimeType: String? = null
        if (uri.scheme == "content") {
            try {
                val type = contentResolver.getType(uri)
                if (!type.isNullOrEmpty() &&
                    !type.equals("application/octet-stream", ignoreCase = true) &&
                    !type.equals("binary/octet-stream", ignoreCase = true) &&
                    !type.equals("audio/*", ignoreCase = true) &&
                    !type.equals("*/*", ignoreCase = true)
                ) {
                    when {
                        type.contains("flac", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_FLAC
                        type.contains("mpeg", ignoreCase = true) || type.contains("mp3", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_MPEG
                        type.contains("mp4", ignoreCase = true) || type.contains("m4a", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_MP4
                        type.contains("opus", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_OPUS
                        type.contains("ogg", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_OGG
                        type.contains("wav", ignoreCase = true) || type.contains("wave", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_WAV
                        type.contains("webm", ignoreCase = true) -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_WEBM
                        type.startsWith("audio/") -> detectedMimeType = type
                    }
                }
            } catch (_: Exception) {}
        }

        val currentSong = viewModel?.currentSong?.value
        val checkPath = (currentSong?.path ?: uri.path ?: uri.lastPathSegment ?: "").lowercase()
        if (detectedMimeType.isNullOrEmpty() && checkPath.isNotEmpty()) {
            when {
                checkPath.endsWith(".flac") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_FLAC
                checkPath.endsWith(".mp3") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_MPEG
                checkPath.endsWith(".m4a") || checkPath.endsWith(".mp4") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_MP4
                checkPath.endsWith(".opus") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_OPUS
                checkPath.endsWith(".ogg") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_OGG
                checkPath.endsWith(".wav") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_WAV
                checkPath.endsWith(".aac") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_AAC
                checkPath.endsWith(".webm") -> detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_WEBM
            }
        }

        if (detectedMimeType.isNullOrEmpty()) {
            val uriString = uri.toString().lowercase()
            when {
                uri.scheme == "tidal-dash" || uri.scheme == "deezer" ||
                uriString.contains(".flac") || uriString.contains("mime=audio/flac") || uriString.contains("mime=audio%2fflac") || uriString.contains("audio/flac") || uriString.contains("sp-pr-cf.audio") -> {
                    detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_FLAC
                }
                uriString.contains("mime=audio/webm") || uriString.contains("mime=audio%2fwebm") || uriString.contains(".webm") || uriString.contains("itag=251") || uriString.contains("itag=250") || uriString.contains("itag=249") || uriString.contains("codecs=opus") -> {
                    detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_WEBM
                }
                uriString.contains("mime=audio/mp4") || uriString.contains("mime=audio%2fmp4") || uriString.contains(".m4a") || uriString.contains(".mp4") || uriString.contains("itag=140") || uriString.contains("itag=139") || uriString.contains("codecs=mp4a") -> {
                    detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_MP4
                }
                uriString.contains(".opus") || uriString.contains("audio/opus") || uriString.contains("audio/ogg") -> {
                    detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_OPUS
                }
                uriString.contains(".mp3") || uriString.contains("audio/mpeg") || uriString.contains("audio/mp3") -> {
                    detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_MPEG
                }
                uriString.contains(".wav") || uriString.contains("audio/wav") || uriString.contains("audio/x-wav") -> {
                    detectedMimeType = androidx.media3.common.MimeTypes.AUDIO_WAV
                }
            }
        }

        // Only explicitly set MIME type if a valid audio MIME type was resolved.
        // Omission allows ExoPlayer to sniff the file container headers natively.
        if (!detectedMimeType.isNullOrEmpty()) {
            builder.setMimeType(detectedMimeType)
        }

        return builder.build()
    }

    /**
     * Applies now-playing metadata. The artwork crop/scale and PNG encode are genuinely expensive
     * (a 512x512 lossless encode costs tens of milliseconds), so they run on IO and only the
     * cheap player/notification mutation is posted back to Main. Text metadata is applied
     * immediately so the notification and lockscreen update without waiting on artwork.
     */
    @JvmOverloads
    fun setSongMetadata(songName: String?, albumArt: Bitmap?, artistName: String? = null) {
        this.currentSongName = songName ?: "SpatialFlow"
        if (!artistName.isNullOrBlank()) {
            this.currentArtist = artistName
        }

        if (albumArt == null) {
            this.currentAlbumArt = null
            this.notificationAlbumArt = null
            applySongMetadataToPlayer(null)
            return
        }

        // Stale-guard for the async prepare below. This is deliberately a separate counter from
        // artworkRequestToken, which guards Glide's in-flight loads — bumping that one here would
        // cancel the very callback delivering this bitmap.
        artworkPrepareToken++
        val requestToken = artworkPrepareToken

        serviceScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                try {
                    val size = min(albumArt.width, albumArt.height)
                    val square = if (albumArt.width == size && albumArt.height == size) {
                        albumArt
                    } else {
                        Bitmap.createBitmap(
                            albumArt,
                            (albumArt.width - size) / 2,
                            (albumArt.height - size) / 2,
                            size,
                            size
                        )
                    }
                    val scaled = if (square.width > 1024 || square.height > 1024) {
                        square.scale(1024, 1024, true)
                    } else {
                        square
                    }
                    scaled to compressArtwork(scaled)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "Artwork preparation failed: ${e.message}")
                    null
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Artwork preparation failed: ${e.message}")
                    null
                }
            }

            if (requestToken != artworkPrepareToken) {
                Log.d(TAG, "Discarded stale artwork preparation for token $requestToken")
                return@launch
            }

            currentAlbumArt = prepared?.first
            notificationAlbumArt = prepared?.first?.let { bmp ->
                if (bmp.width > 256 || bmp.height > 256) {
                    androidx.core.graphics.BitmapCompat.createScaledBitmap(bmp, 256, 256, null, true)
                } else bmp
            }
            cachedArtworkBitmap = prepared?.first
            cachedArtworkBytes = prepared?.second
            applySongMetadataToPlayer(prepared?.second)
        }
    }

    /** Main-thread-only tail of [setSongMetadata]: cheap builder work, no bitmap processing. */
    private fun applySongMetadataToPlayer(artworkBytes: ByteArray?) {
        val mediaItem = player.currentMediaItem
        val effectiveArtist = currentSong?.artist ?: currentArtist.ifBlank { viewModel?.currentSong?.value?.artist ?: "Unknown Artist" }
        val currentIndex = player.currentMediaItemIndex
        if (mediaItem != null && currentIndex in 0 until player.mediaItemCount) {
            val metadataBuilder = mediaItem.mediaMetadata.buildUpon()
                .setTitle(currentSongName)
                .setArtist(effectiveArtist)
            currentSong?.getAlbumArtUri()?.let {
                metadataBuilder.setArtworkUri(it)
            }
            artworkBytes?.let { bytes ->
                metadataBuilder.setArtworkData(bytes, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            }
            val updatedItem = mediaItem.buildUpon()
                .setMediaMetadata(metadataBuilder.build())
                .build()
            try {
                isUpdatingMetadataOnly = true
                runCatching {
                    player.replaceMediaItem(currentIndex, updatedItem)
                }
            } finally {
                isUpdatingMetadataOnly = false
            }
        }
        updateMediaSessionCustomLayout()
    }

    fun setSongMetadataForLocalSong(song: com.codetrio.spatialflow.model.SongItem) {
        if (!song.artist.isNullOrBlank()) {
            this.currentArtist = song.artist
        }
        serviceScope.launch(Dispatchers.IO) {
            val albumArt = com.codetrio.spatialflow.util.AudioArtworkFetcher.extractArtworkBitmap(
                applicationContext,
                song.getAlbumArtUri() ?: song.contentUri,
                targetWidth = 1024,
                targetHeight = 1024
            )
            withContext(Dispatchers.Main) {
                setSongMetadata(song.title, albumArt, song.artist)
            }
        }
    }

    @JvmOverloads
    fun setSongMetadataById(songName: String?, albumId: Long, artistName: String? = null) {
        if (!artistName.isNullOrBlank()) {
            this.currentArtist = artistName
        }
        serviceScope.launch(Dispatchers.IO) {
            var albumArt: Bitmap? = null
            if (albumId > 0) {
                try {
                    val artUri = "content://media/external/audio/albumart/$albumId".toUri()
                    albumArt = com.codetrio.spatialflow.util.AudioArtworkFetcher.extractArtworkBitmap(
                        applicationContext,
                        artUri,
                        targetWidth = 1024,
                        targetHeight = 1024
                    ) ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        contentResolver.loadThumbnail(artUri, Size(1024, 1024), null)
                    } else {
                        @Suppress("DEPRECATION") MediaStore.Images.Media.getBitmap(contentResolver, artUri)
                    }
                } catch (_: Exception) {}
            }
            withContext(Dispatchers.Main) {
                setSongMetadata(songName, albumArt, artistName)
            }
        }
    }

    private fun invalidateArtworkBytes() {
        cachedArtworkBitmap = null
        cachedArtworkBytes = null
    }

    @JvmOverloads
    fun setSongMetadataByUrl(songName: String?, url: String?, songId: String = "", artistName: String? = null) {
        if (!artistName.isNullOrBlank()) {
            this.currentArtist = artistName
        }
        if (url.isNullOrEmpty()) {
            activeArtworkDisposable?.dispose()
            activeArtworkDisposable = null
            activeArtworkUrl = null
            currentArtworkIdentity = null
            invalidateArtworkBytes()
            setSongMetadata(songName, null, artistName)
            return
        }

        val highResUrl = if (url.startsWith("http://") || url.startsWith("https://")) {
            SongItem.enhanceThumbnailUrl(url)
        } else {
            url
        }

        // 1. Monotonic Token & Request Identity Creation
        artworkRequestToken++
        val requestToken = artworkRequestToken
        currentArtworkIdentity = "$songId|$highResUrl"

        // 2. Cancel Previous Active Artwork Request (Prevent Bitmap Accumulation)
        activeArtworkDisposable?.dispose()
        activeArtworkDisposable = null
        activeArtworkUrl = highResUrl

        // 3. Invalidate Stale Compressed Artwork Bytes
        invalidateArtworkBytes()

        // 4. Enqueue Coil Request with Request Token Verification (hardware=false for MediaSession/Notification Bitmap)
        val request = coil.request.ImageRequest.Builder(applicationContext)
            .data(highResUrl)
            .size(1024, 1024)
            .allowHardware(false)
            .target(
                onSuccess = { result ->
                    if (requestToken != artworkRequestToken) {
                        Log.d(TAG, "Discarded stale artwork callback for token $requestToken (current token is $artworkRequestToken)")
                        return@target
                    }
                    val bitmap = (result as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        ?: result.toBitmap()
                    setSongMetadata(songName, bitmap, artistName)
                },
                onError = {
                    if (requestToken == artworkRequestToken) {
                        setSongMetadata(songName, null, artistName)
                    }
                }
            )
            .build()
        activeArtworkDisposable = coil.Coil.imageLoader(applicationContext).enqueue(request)
    }


    fun set8DEnabled(enabled: Boolean) {
        is8DEnabled = enabled
        playerManager.set8DEnabled(enabled)
        checkAndApplyDacRouting()
    }

    fun set8DSpeed(speed: Float) {
        playerManager.set8DSpeed(speed)
    }

    fun set8DReverb(reverb: Float) {
        playerManager.set8DReverb(reverb)
    }

    fun applyEffects(enable8D: Boolean, speed8D: Float) {
        set8DEnabled(enable8D)
        set8DSpeed(speed8D)
    }

    fun setReverbEnabled(enabled: Boolean) {
        effectsExecutor.execute {
            playerManager.mainReverbProcessor.clearBuffers()
            playerManager.nextReverbProcessor?.clearBuffers()
            playerManager.mainReverbProcessor.enabled = enabled
            playerManager.nextReverbProcessor?.enabled = enabled
            applyEffectsFromViewModelAsync()
        }
    }

    fun setReverbIntensity(intensity: Float) {
        effectsExecutor.execute {
            reverbIntensity = intensity.coerceIn(0f, 1f)
            playerManager.mainReverbProcessor.intensity = reverbIntensity
            playerManager.nextReverbProcessor?.intensity = reverbIntensity
            Log.d(TAG, "Reverb intensity set to: $reverbIntensity")
        }
    }

    fun setReverbPreset(preset: Short) {
        effectsExecutor.execute {
            val p = preset.toInt()
            playerManager.mainReverbProcessor.clearBuffers()
            playerManager.nextReverbProcessor?.clearBuffers()
            playerManager.mainReverbProcessor.preset = p
            playerManager.nextReverbProcessor?.preset = p
        }
    }

    fun updateEffectsState(state: com.codetrio.spatialflow.audio.dsp.EffectsSettingsState) {
        if (!::playerManager.isInitialized) return
        val prev = playerManager.currentEffectsState
        playerManager.updateEffectsState(state)
        val rgChanged = prev.replayGainMode != state.replayGainMode ||
            prev.replayGainPreampDb != state.replayGainPreampDb ||
            prev.replayGainUntaggedPreampDb != state.replayGainUntaggedPreampDb ||
            prev.replayGainPreventClipping != state.replayGainPreventClipping ||
            prev.masterEnabled != state.masterEnabled
        if (rgChanged) {
            updateBaseVolume()
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        playerManager.setEqualizerEnabled(enabled, viewModel)
    }

    fun setEqBandGain(bandIndex: Int, gainDb: Int) {
        playerManager.setEqBandGain(bandIndex, gainDb)
    }

    fun setLoudnessEnabled(enabled: Boolean) {
        playerManager.setLoudnessEnabled(enabled)
    }

    fun setLoudnessGain(gainDb: Int) {
        playerManager.setLoudnessGain(gainDb)
    }

    fun setBalance(balanceValue: Float) {
        playerManager.setBalance(balanceValue)
    }

    fun setPlaybackSpeed(speed: Float, matchPitch: Boolean) {
        playerManager.setPlaybackSpeed(speed, matchPitch)
        if (isCastSessionActive) {
            com.codetrio.spatialflow.service.cast.CastManager.setPlaybackSpeed(speed)
        }
        try { hapticManager.playbackSpeedFactor = speed } catch (_: Exception) {}
    }

    fun isPlaying(): Boolean = activeMediaPlayer.isPlaying
    fun getCurrentSourceUri(): Uri? = originalSourceUri ?: currentSourceUri

    private fun clearUpgradeRollbackState() {
        preUpgradeFallbackUri = null
        preUpgradeFormatTag = null
        preUpgradeProvider = null
        pendingUpgradeUrl = null
        pendingUpgradeVideoId = null
    }

    private fun loadAudioInternal(uri: Uri, keepPlayingUntilReady: Boolean = false) {
        if (uri.toString() != pendingUpgradeUrl) {
            clearUpgradeRollbackState()
        }
        if (isCastSessionActive) {
            val rPlayer = remoteCastPlayer
            if (rPlayer != null) {
                currentSourceUri = uri
                val song = viewModel?.currentSong?.value ?: this.currentSong
                if (song != null) {
                    this.currentSong = song
                    this.currentSongName = song.title
                    this.currentArtist = song.artist
                }
                player.pause()
                player.stop()
                player.clearMediaItems()

                val seekPos = if (pendingSeekPos >= 0) pendingSeekPos else 0L
                pendingSeekPos = -1
                val autoPlay = shouldAutoPlay
                shouldAutoPlay = false
                loadTrackIntoRemoteCast(
                    song = song,
                    fallbackUri = uri,
                    positionMs = seekPos,
                    autoPlay = autoPlay,
                    repeatMode = rPlayer.repeatMode,
                    shuffleEnabled = rPlayer.shuffleModeEnabled
                )
                return
            }
        }
        if (!keepPlayingUntilReady) {
            player.pause()
            player.stop()
            player.clearMediaItems()
            try { hapticManager.resetPlayoutState() } catch (_: Exception) {}
        }

        // Move cache cleanup OFF the critical path
        serviceScope.launch(Dispatchers.IO) { cleanCache() }
        
        if (isCrossfading) {
            playerManager.cancelCrossfade()
        }

        AutoMixUiState.mixing.value = false
        AutoMixUiState.transitionWindow.value = null
        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.reset()

        currentSourceUri = uri
        isNextSongPreCached = false
        
        try {
            val scheme = uri.scheme
            if (scheme == "http" || scheme == "https" || scheme == "innertube") {
                Log.d(TAG, "Loading remote stream: ${uri.toString().take(80)}...")
            } else {
                Log.d(TAG, "Loading local audio source directly: $uri")
            }
            
            val currentSong = viewModel?.currentSong?.value ?: this.currentSong
            if (currentSong != null) {
                this.currentSong = currentSong
                this.currentSongName = currentSong.title
                this.currentArtist = currentSong.artist
            }
            val durMs = currentSong?.duration ?: 0L
            cancelScheduledPreload()
            hasReachedReadyForTrack = false
            rebufferDetector.onTrackChanged(currentSong?.id?.toString() ?: originalSourceUri?.toString() ?: uri.toString())
            StreamingDiagnostics.onTrackStarted(
                isOnline = isOnlineUri(uri),
                label = "${currentSongName.ifBlank { uri.host ?: "unknown" }} (${scheme ?: "local"})"
            )
            probeStreamContentLength(uri, durMs)

            if (currentSong != null && !currentSong.videoId.isNullOrEmpty()) {
                telemetryManager.onSongChanged(currentSong.videoId!!, currentSong.duration)
            }
            if (::lastFmScrobbleManager.isInitialized) {
                lastFmScrobbleManager.onTrackChanged(currentSong)
            }
            updateDiscordPresence()
            
            player.setMediaItem(buildMediaItem(uri))
            Log.i(TAG, "[PLAYBACK_STEP] loadAudioInternal setMediaItem host=${uri.host} itag=${runCatching { uri.getQueryParameter("itag") }.getOrNull()} c=${runCatching { uri.getQueryParameter("c") }.getOrNull()} expire=${runCatching { uri.getQueryParameter("expire") }.getOrNull()} seekMs=$pendingSeekPos autoPlay=$shouldAutoPlay")
            
            if (crossmixMode == CrossmixMode.CROSSMIX && !isBitPerfectNow()) {
                crossmixDirector.onItemChanged()
            }
            
            // Seek BEFORE prepare to avoid double-buffering pass
            if (pendingSeekPos >= 0) {
                player.seekTo(pendingSeekPos)
                pendingSeekPos = -1
            }
            
            updateBaseVolume()
            player.prepare()
            
            if (shouldAutoPlay) {
                play()
                shouldAutoPlay = false
            }
        } catch (e: IllegalStateException) {
            Log.e(TAG, "[PLAYBACK_STEP] IllegalStateException while loading audio: ${e.message}")
            setProcessingState(false)
            viewModel?.setIsPlaying(false)
            setPlaybackErrorState("Player error: ${e.message ?: "Illegal state"}. Tap Retry.")
        } catch (e: SecurityException) {
            Log.e(TAG, "[PLAYBACK_STEP] SecurityException while loading audio: ${e.message}")
            setProcessingState(false)
            viewModel?.setIsPlaying(false)
            setPlaybackErrorState("Permission/security error. Tap Retry.")
        } catch (e: Exception) {
            Log.e(TAG, "[PLAYBACK_STEP] Exception while loading audio: ${e.message}", e)
            setProcessingState(false)
            viewModel?.setIsPlaying(false)
            setPlaybackErrorState("Failed to prepare stream. Tap Retry.")
        }
    }

    private fun initializeAudioEffectsSafe() {
        val shouldBypassDsp = if (::playerManager.isInitialized) playerManager.isDspBypassed else false
        if (!shouldBypassDsp) {
            playerManager.initializeAudioEffectsSafe(viewModel)
        } else {
            playerManager.releaseAllAudioEffects()
        }
        handler.post {
            viewModel?.let { vm ->
                if (vm.hapticManager == null) {
                    vm.hapticManager = hapticManager
                }
            }
            syncVisualizerTap()
        }
    }

    fun applyEffectsFromViewModelAsync() {
        playerManager.applyEffectsFromViewModelAsync(viewModel)
    }

    private fun releaseAudioEffects() {
        playerManager.releaseAllAudioEffects()
    }

    private var lastTelemetryUpdateMs: Long = 0L

    private fun startPersistenceJob() {
        persistenceJob?.cancel()
        persistenceJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(5000L.milliseconds)
                if (!isActive) break
                if (::playerManager.isInitialized) {
                    withContext(Dispatchers.Main) {
                        if (player.isPlaying) {
                            val pos = player.currentPosition
                            if (kotlin.math.abs(pos - lastPersistedMs) >= 5000L) {
                                lastPersistedMs = pos
                                PlaybackStateManager.savePosition(applicationContext, pos)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun triggerPreCacheNextSong() {
        val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
        val nextIndex = peekNextSongIndex().takeIf { it in songs.indices }
            ?: viewModel?.getNextSongIndex() ?: -1
        if (nextIndex in songs.indices) {
            YouTubeMusic.preCacheNextSong(songs[nextIndex])
        }
    }

    private fun checkPlaybackMilestones(pos: Long, dur: Long) {
        if ((!player.isPlaying && !player.playWhenReady) || dur <= 0) return

        // 1. Predictive Pre-Caching at 70% threshold (triggered once per track, giving ample time for lossless stream resolution)
        if (!isNextSongPreCached && (pos.toFloat() / dur.toFloat() >= 0.70f)) {
            isNextSongPreCached = true
            triggerPreCacheNextSong()
        }

        // 2. Smart Crossfade Start Detection (Crossmix is self-scheduled via director)
        if (crossmixMode != CrossmixMode.CROSSMIX && crossfadeDurationMs > 0 && !isBitPerfectNow() && !isCrossfading && pos > 5000 && pos > dur / 2) {
            val tenPercentOfSong = (dur / 10).toInt()
            val targetCrossfadeMs = crossfadeDurationMs.coerceAtMost(tenPercentOfSong).coerceAtLeast(1000)
            if ((dur - pos) <= targetCrossfadeMs) {
                playerManager.crossfadeDurationMs = targetCrossfadeMs
                startCrossfadeOut()
            }
        }
    }

    private fun setupProgressTracking() {
        progressUpdateRunnable = object : Runnable {
            override fun run() {
                val activeP = activeMediaPlayer
                val isPlaying = activeP.isPlaying
                val isMounted = viewModel?.isSliderUiMounted?.value ?: false
                var nearCrossfadeWindow = false

                if (activeP.playbackState != Player.STATE_IDLE && activeP.playbackState != Player.STATE_ENDED) {
                    val pos = if (!isCastSessionActive && isCrossfading && nextPlayer != null) nextPlayer!!.currentPosition else activeP.currentPosition
                    val dur = if (!isCastSessionActive && isCrossfading && nextPlayer != null) nextPlayer!!.duration else activeP.duration
                    viewModel?.setCurrentPosition(pos.toInt())
                    if (dur > 0) viewModel?.setDuration(dur.toInt())

                    if (!isCastSessionActive && crossfadeDurationMs > 0 && dur > 0 && (dur - pos) <= (crossfadeDurationMs * 2).coerceAtLeast(4000)) {
                        nearCrossfadeWindow = true
                    }

                    // Throttle low-frequency milestone checks and telemetry to ~1 second interval,
                    // but execute immediately when near the crossfade/transition window!
                    val now = System.currentTimeMillis()
                    if (nearCrossfadeWindow || now - lastTelemetryUpdateMs >= 1000L) {
                        lastTelemetryUpdateMs = now
                        if (!isCastSessionActive) {
                            (activeP as? ExoPlayer)?.let { StreamingDiagnostics.samplePeriodic(it) }
                        }
                        telemetryManager.updateProgress(pos, dur)
                        if (::lastFmScrobbleManager.isInitialized) {
                            lastFmScrobbleManager.onPlaybackProgress(pos, dur)
                        }
                        if (!isCastSessionActive) {
                            checkPlaybackMilestones(pos, dur)
                        }
                    }
                }
                // Adaptive tick rate: 250ms when FullPlayer slider is visible or approaching crossfade boundary, 1000ms while playing; stop when paused/idle
                val activelyPlaying = isPlaying || (!isCastSessionActive && isCrossfading && nextPlayer?.isPlaying == true)
                val activelyBuffering = activeP.playWhenReady && activeP.playbackState == Player.STATE_BUFFERING
                if (activelyPlaying || activelyBuffering) {
                    val tickDelayMs = if (activelyPlaying && (isMounted || nearCrossfadeWindow)) 250L else 1000L
                    handler.postDelayed(this, tickDelayMs)
                }
            }
        }
    }



    private fun finishProcessing(success: Boolean) {
        isProcessing = false
        viewModel?.postIsProcessing(false)
        viewModel?.setProcessingProgress(if (success) 100 else 0)

    }

    private fun setupMediaSession() {
        createNotificationChannel()
        val intent = Intent(this, com.codetrio.spatialflow.MainActivity::class.java)
        val pendingIntent = android.app.PendingIntent.getActivity(
            this, 0, intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Force standard commands to be available so buttons show in System UI
        val forwardingPlayer = buildForwardingPlayer(activeMediaPlayer)
        val session = MediaSession.Builder(this, forwardingPlayer)
            .setId(TAG)
            .setCallback(mediaSessionCallback)
            .setSessionActivity(pendingIntent)
            .build()
            
        mediaSession = session
        addSession(session)

        val provider = notificationProvider ?: SpatialFlowMediaNotificationProvider(this).also {
            notificationProvider = it
        }
        setMediaNotificationProvider(provider)
        updateMediaSessionCustomLayout()
    }

    private fun buildForwardingPlayer(playerToWrap: Player): ForwardingPlayer {
        return object : ForwardingPlayer(playerToWrap) {
            override fun getWrappedPlayer(): Player {
                return this@AudioPlaybackService.activeMediaPlayer
            }

            override fun getAvailableCommands(): Player.Commands {
                return wrappedPlayer.availableCommands.buildUpon()
                    .add(COMMAND_PLAY_PAUSE)
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    .add(COMMAND_SET_SHUFFLE_MODE)
                    .add(COMMAND_SET_REPEAT_MODE)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    COMMAND_PLAY_PAUSE,
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    COMMAND_SET_SHUFFLE_MODE,
                    COMMAND_SET_REPEAT_MODE -> true
                    else -> wrappedPlayer.isCommandAvailable(command)
                }
            }

            override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
                wrappedPlayer.shuffleModeEnabled = shuffleModeEnabled
                val vm = viewModel
                if (vm != null) {
                    if (vm.isShuffleEnabled.value != shuffleModeEnabled) {
                        vm.setShuffleEnabled(shuffleModeEnabled)
                    }
                } else {
                    applyServiceShuffleOrder(shuffleModeEnabled)
                }
            }

            override fun play() {
                this@AudioPlaybackService.play()
            }

            override fun pause() {
                this@AudioPlaybackService.pause()
            }

            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady) {
                    this@AudioPlaybackService.play()
                } else {
                    this@AudioPlaybackService.pause()
                }
            }

            override fun seekToNext() { handleExternalSkip(next = true) }
            override fun seekToPrevious() { handleExternalSkip(next = false) }
            override fun seekToNextMediaItem() { handleExternalSkip(next = true) }
            override fun seekToPreviousMediaItem() { handleExternalSkip(next = false) }
        }
    }

    private enum class NotificationPlaybackMode {
        SHUFFLE,
        LOOP_ONE,
        LOOP_ALL
    }

    private fun currentNotificationPlaybackMode(vm: PlayerSharedViewModel?): NotificationPlaybackMode {
        val repeatMode = vm?.repeatMode?.value ?: serviceRepeatMode
        val shuffleEnabled = vm?.isShuffleEnabled?.value ?: serviceShuffleEnabled
        return when {
            shuffleEnabled -> NotificationPlaybackMode.SHUFFLE
            repeatMode == PlayerSharedViewModel.REPEAT_ONE -> NotificationPlaybackMode.LOOP_ONE
            repeatMode == PlayerSharedViewModel.REPEAT_ALL -> NotificationPlaybackMode.LOOP_ALL
            else -> NotificationPlaybackMode.SHUFFLE
        }
    }

    private fun notificationPlaybackModeIcon(mode: NotificationPlaybackMode): Int {
        return when (mode) {
            NotificationPlaybackMode.SHUFFLE -> R.drawable.ic_notification_shuffle
            NotificationPlaybackMode.LOOP_ONE -> R.drawable.ic_notification_repeat_one
            NotificationPlaybackMode.LOOP_ALL -> R.drawable.ic_notification_repeat
        }
    }

    private fun cycleNotificationPlaybackMode() {
        val vm = viewModel
        if (vm != null) {
            val repeatMode = vm.repeatMode.value
            val shuffleEnabled = vm.isShuffleEnabled.value
            when {
                !shuffleEnabled && repeatMode == PlayerSharedViewModel.REPEAT_OFF -> {
                    vm.setRepeatMode(PlayerSharedViewModel.REPEAT_OFF)
                    vm.setShuffleEnabled(true)
                }
                shuffleEnabled -> {
                    vm.setShuffleEnabled(false)
                    vm.setRepeatMode(PlayerSharedViewModel.REPEAT_ONE)
                }
                repeatMode == PlayerSharedViewModel.REPEAT_ONE -> {
                    vm.setShuffleEnabled(false)
                    vm.setRepeatMode(PlayerSharedViewModel.REPEAT_ALL)
                }
                else -> {
                    vm.setShuffleEnabled(false)
                    vm.setRepeatMode(PlayerSharedViewModel.REPEAT_OFF)
                }
            }
        } else {
            val repeatMode = serviceRepeatMode
            val shuffleEnabled = serviceShuffleEnabled
            when {
                !shuffleEnabled && repeatMode == PlayerSharedViewModel.REPEAT_OFF -> {
                    serviceRepeatMode = PlayerSharedViewModel.REPEAT_OFF
                    player.repeatMode = Player.REPEAT_MODE_OFF
                    applyServiceShuffleOrder(true)
                }
                shuffleEnabled -> {
                    serviceRepeatMode = PlayerSharedViewModel.REPEAT_ONE
                    player.repeatMode = Player.REPEAT_MODE_ONE
                    applyServiceShuffleOrder(false)
                }
                repeatMode == PlayerSharedViewModel.REPEAT_ONE -> {
                    serviceRepeatMode = PlayerSharedViewModel.REPEAT_ALL
                    player.repeatMode = Player.REPEAT_MODE_ALL
                    applyServiceShuffleOrder(false)
                }
                else -> {
                    serviceRepeatMode = PlayerSharedViewModel.REPEAT_OFF
                    player.repeatMode = Player.REPEAT_MODE_OFF
                    applyServiceShuffleOrder(false)
                }
            }
        }
        updateMediaSessionCustomLayout()
    }

    fun refreshNotification() {
        try {
            val activeP = activeMediaPlayer
            val isPlaying = activeP.isPlaying
            val currentTitle = currentSongName
            val currentArtist = currentSong?.artist ?: currentArtist.ifBlank { viewModel?.currentSong?.value?.artist ?: "Unknown Artist" }
            val currentArtworkId = currentArtworkIdentity
            val currentMode = currentNotificationPlaybackMode(viewModel).ordinal
            val currentShuffle = activeP.shuffleModeEnabled
            val currentFav = if (viewModel != null) {
                viewModel?.isCurrentSongFavorite?.value == true
            } else {
                currentSong?.let { favoritesManager.isFavorite(it.id) } == true
            }

            if (lastNotifTitle == currentTitle &&
                lastNotifArtist == currentArtist &&
                lastNotifArtworkIdentity == currentArtworkId &&
                lastNotifIsPlaying == isPlaying &&
                lastNotifRepeatMode == currentMode &&
                lastNotifShuffleState == currentShuffle &&
                lastNotifIsFav == currentFav
            ) {
                return // Visible scalar notification state has not changed, skip notification rebuilding!
            }

            lastNotifTitle = currentTitle
            lastNotifArtist = currentArtist
            lastNotifArtworkIdentity = currentArtworkId
            lastNotifIsPlaying = isPlaying
            lastNotifRepeatMode = currentMode
            lastNotifShuffleState = currentShuffle
            lastNotifIsFav = currentFav

            updateMediaSessionCustomLayout()
        } catch (_: Exception) {}
    }

    fun updateMediaSessionCustomLayout() {
        val session = mediaSession ?: return
        val vm = viewModel

        val mode = currentNotificationPlaybackMode(vm)
        val modeButton = CommandButton.Builder()
            .setDisplayName("Playback Mode")
            .setSessionCommand(CMD_CYCLE_PLAYBACK_MODE)
            .setIconResId(notificationPlaybackModeIcon(mode))
            .setEnabled(true)
            .build()
            
        val isFav = if (vm != null) {
            vm.isCurrentSongFavorite.value
        } else {
            currentSong?.let { favoritesManager.isFavorite(it.id) } == true
        }
        val favIcon = if (isFav) R.drawable.ic_notification_favorite else R.drawable.ic_notification_favorite_border
        val favButton = CommandButton.Builder()
            .setDisplayName("Favorite")
            .setSessionCommand(CMD_TOGGLE_FAV)
            .setIconResId(favIcon)
            .setEnabled(true)
            .build()
            
        session.setCustomLayout(listOf(modeButton, favButton))
    }

    private val mediaSessionCallback = object : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SET_SHUFFLE_MODE)
                .add(Player.COMMAND_SET_REPEAT_MODE)
                .build()

            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(CMD_TOGGLE_LOOP)
                .add(CMD_CYCLE_PLAYBACK_MODE)
                .add(CMD_TOGGLE_FAV)
                .build()

            return MediaSession.ConnectionResult.accept(sessionCommands, playerCommands)
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_TOGGLE_LOOP -> {
                    viewModel?.toggleLoopMode() ?: cycleNotificationPlaybackMode()
                }
                ACTION_CYCLE_PLAYBACK_MODE -> {
                    cycleNotificationPlaybackMode()
                }
                ACTION_TOGGLE_FAV -> {
                    val vm = viewModel
                    if (vm != null) {
                        vm.toggleFavorite()
                    } else {
                        currentSong?.let { song ->
                            val newState = !favoritesManager.isFavorite(song.id)
                            favoritesManager.setFavorite(song.id, newState)
                            updateMediaSessionCustomLayout()
                        }
                    }
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                "audio_playback_channel", "Audio Playback", android.app.NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows currently playing audio"
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                enableVibration(false)
                setSound(null, null)
            }
            val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.createNotificationChannel(channel)
        }
    }






    private inner class CrossmixHost : CrossmixDirector.Host {
        private var pendingIncomingIndex: Int = C.INDEX_UNSET
        override val currentPlayer: ExoPlayer get() = playerManager.player

        override fun processorFor(player: Player): CrossmixTransitionAudioProcessor? = playerCrossmixProcessors[player]

        override fun mediaItemAt(index: Int): MediaItem? {
            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            val targetSong = songs.getOrNull(index) ?: return null
            val uri = queuePreloader.getResolvedUri(targetSong.id)
                ?: SongDownloader.getDownloadedSongUri(this@AudioPlaybackService, targetSong)
                ?: targetSong.path?.let { Uri.parse(it) }
                ?: if (!targetSong.videoId.isNullOrEmpty()) "innertube://${targetSong.videoId}".toUri() else targetSong.contentUri
            return buildMediaItem(uri, targetSong.title, targetSong.artist, targetSong.id.toString(), targetSong.getAlbumArtUri())
        }

        override fun currentIndex(): Int = serviceCurrentIndex

        override fun createIncoming(index: Int, positionMs: Long, parameters: PlaybackParameters): ExoPlayer {
            pendingIncomingIndex = index
            val filter = com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor()
            val incomingMasterDsp = com.codetrio.spatialflow.audio.dsp.SpatialFlowMasterDspProcessor(publishMeters = false).apply {
                isDspBypassed = if (::playerManager.isInitialized) playerManager.isDspBypassed else false
                if (::playerManager.isInitialized) {
                    updateSettings(playerManager.currentEffectsState)
                    setTrackGainDb(if (isDspBypassed) 0f else playerManager.currentTrackGainDb)
                }
            }
            val incoming = buildExoPlayer(
                processor = StereoBalanceProcessor(),
                masterDsp = incomingMasterDsp,
                reverb = ReverbAudioProcessor(),
                eightD = EightDAudioProcessor(),
                telemetry = com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor(),
                filter = filter,
                spatial = SpatialAudioProcessor(),
                handleAudioFocus = false
            )
            playerCrossmixProcessors[incoming] = filter

            val item = mediaItemAt(index) ?: mediaItemAt(peekNextSongIndex())
            if (item != null) {
                incoming.setMediaItem(item)
            }
            incoming.playbackParameters = parameters
            incoming.volume = 1.0f
            if (positionMs > 0) incoming.seekTo(positionMs)
            incoming.playWhenReady = false

            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            val targetIncomingSong = songs.getOrNull(index) ?: songs.getOrNull(peekNextSongIndex())
            if (targetIncomingSong != null) {
                AutoMixUiState.incomingSong.value = targetIncomingSong
                // Pre-extract pixels & palette ahead of time so FullPlayer never flashes or lags
                serviceScope.launch(Dispatchers.IO) {
                    try {
                        com.codetrio.spatialflow.ui.player.DotMatrixPixelExtractor.extractPixels(this@AudioPlaybackService, currentSong)
                        com.codetrio.spatialflow.ui.player.DotMatrixPixelExtractor.extractPixels(this@AudioPlaybackService, targetIncomingSong)
                    } catch (_: Throwable) {}

                    val rawUri = targetIncomingSong.getAlbumArtUri()
                    val vid = targetIncomingSong.videoId
                    val thumb = targetIncomingSong.thumbnailUrl
                    val url = when {
                        !thumb.isNullOrBlank() -> SongItem.enhanceThumbnailUrl(thumb)
                        rawUri != null && rawUri.toString().isNotBlank() -> rawUri
                        !vid.isNullOrBlank() -> "https://img.youtube.com/vi/$vid/hqdefault.jpg"
                        else -> null
                    }
                    val model = url ?: targetIncomingSong.getEmbeddedPicture(this@AudioPlaybackService)
                    if (model != null) {
                        try {
                            val loader = coil.Coil.imageLoader(this@AudioPlaybackService)
                            val req = coil.request.ImageRequest.Builder(this@AudioPlaybackService)
                                .data(model)
                                .size(80, 80)
                                .allowHardware(false)
                                .build()
                            val drawable = (loader.execute(req) as? coil.request.SuccessResult)?.drawable
                            val bmp: android.graphics.Bitmap? = when (drawable) {
                                is android.graphics.drawable.BitmapDrawable -> drawable.bitmap
                                is android.graphics.drawable.Drawable -> {
                                    val b = android.graphics.Bitmap.createBitmap(80, 80, android.graphics.Bitmap.Config.ARGB_8888)
                                    val c = android.graphics.Canvas(b)
                                    drawable.setBounds(0, 0, 80, 80)
                                    drawable.draw(c)
                                    b
                                }
                                else -> null
                            }
                            if (bmp != null) {
                                val songId = targetIncomingSong.id.toString()
                                val artKey = url?.toString() ?: ""
                                val cacheKey = "art_${songId}_$artKey"
                                com.codetrio.spatialflow.ui.player.PlayerColorExtractor.extractFromBitmap(cacheKey, bmp)
                            }
                        } catch (_: Throwable) {}
                    }
                }
            }

            return incoming
        }

        override fun promote(incoming: ExoPlayer, outgoing: ExoPlayer) {
            outgoing.removeListener(mainPlayerListener)
            outgoing.pauseAtEndOfMediaItems = true

            playerManager.player = incoming
            incoming.addListener(mainPlayerListener)
            incoming.pauseAtEndOfMediaItems = false
            mediaSession?.player = buildForwardingPlayer(incoming)
            _activePlayerFlow.value = activeMediaPlayer

            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            val nextIdx = pendingIncomingIndex.takeIf { it in songs.indices } ?: peekNextSongIndex()
            pendingIncomingIndex = C.INDEX_UNSET
            if (nextIdx in songs.indices) {
                val previousSong = currentSong
                serviceCurrentIndex = nextIdx
                val song = songs[nextIdx]
                currentSong = song
                AutoMixUiState.outgoingSong.value = previousSong
                AutoMixUiState.incomingSong.value = song
                AutoMixUiState.mixProgress.value = 0f
                AutoMixUiState.mixing.value = true
                currentSongName = song.title
                currentArtist = song.artist
                originalSourceUri = song.contentUri
                currentSourceUri = song.contentUri
                if (song.thumbnailUrl != null) {
                    setSongMetadataByUrl(song.title, song.thumbnailUrl, song.id.toString(), song.artist)
                } else {
                    setSongMetadataForLocalSong(song)
                }
                viewModel?.let { vm ->
                    vm.updateSongIndexOnly(nextIdx)
                    vm.setCurrentSong(song)
                    val incomingDur = incoming.duration.takeIf { it > 0 } ?: (song.duration.takeIf { it > 0 })
                    if (incomingDur != null) vm.setDuration(incomingDur.toInt())
                    val incomingPos = incoming.currentPosition.takeIf { it >= 0 } ?: 0L
                    vm.setCurrentPosition(incomingPos.toInt())
                }
                pendingSeekPos = -1

                // Invalidate stale format cache and sync format for the newly promoted song
                clearFormatForSongChange()
                val targetVid = song.videoId ?: ""
                val resolvedTag = if (targetVid.isNotEmpty()) YouTubeMusic.getResolvedFormatTag(targetVid) else null
                if (!resolvedTag.isNullOrEmpty()) {
                    setResolvedStreamFormat(resolvedTag)
                    viewModel?.updatePlaybackFormat(resolvedTag)
                } else {
                    val fmt = getActiveAudioFormat()
                    if (fmt.isNotEmpty()) viewModel?.updatePlaybackFormat(fmt)
                }

                val resolvedProvider = if (targetVid.isNotEmpty()) YouTubeMusic.getResolvedProvider(targetVid) else null
                if (!resolvedProvider.isNullOrEmpty()) {
                    setResolvedStreamProvider(resolvedProvider)
                    viewModel?.updatePlaybackProvider(resolvedProvider)
                }

                if (!song.videoId.isNullOrEmpty()) {
                    telemetryManager.onSongChanged(song.videoId!!, song.duration)
                }
                if (::lastFmScrobbleManager.isInitialized) {
                    lastFmScrobbleManager.onTrackChanged(song)
                }
                updateDiscordPresence()
                PlaybackStateManager.saveState(applicationContext, song, 0L, songs, nextIdx)
                syncLiveTelemetryToDacManager()
            }
            mainPlayerListener.onIsPlayingChanged(incoming.isPlaying)
        }

        override fun release(outgoing: ExoPlayer) {
            runCatching {
                outgoing.stop()
                outgoing.clearMediaItems()
                outgoing.release()
            }
            playerCrossmixProcessors.remove(outgoing)
        }

        override fun discard(incoming: ExoPlayer) {
            runCatching {
                incoming.stop()
                incoming.clearMediaItems()
                incoming.release()
            }
            playerCrossmixProcessors.remove(incoming)
        }

        override fun crossmixBlocker(): String? = when {
            isBitPerfectNow() -> "Bit-Perfect mode active"
            crossmixMode != CrossmixMode.CROSSMIX -> "Crossmix disabled"
            playerManager.isCrossfading -> "Plain crossfade running"
            player.repeatMode == Player.REPEAT_MODE_ONE -> "Repeat one active"
            else -> null
        }

        override fun albumOf(index: Int): String? {
            if (!crossfadeGapless) return null
            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            return songs.getOrNull(index)?.albumName?.takeIf { it.isNotBlank() }
        }

        override fun onStatus(status: String) {
            crossmixStatus.value = status
            Log.d(TAG, "Crossmix status: $status")
        }

        override fun nextIndex(): Int = peekNextSongIndex()

        override suspend fun lyrics(item: MediaItem): String? = withContext(Dispatchers.IO) {
            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            val targetSong = songs.find { it.id.toString() == item.mediaId || it.videoId == item.mediaId }
                ?: (if (item.mediaId == currentSong?.id?.toString() || item.mediaId == currentSong?.videoId) currentSong else null)
                ?: return@withContext null

            // 1. Check local custom/sidecar lyrics
            val custom = com.codetrio.spatialflow.data.lyrics.CustomLyricsStorage.getCustomLyrics(this@AudioPlaybackService, targetSong)
                ?: com.codetrio.spatialflow.data.lyrics.CustomLyricsStorage.findSidecarLyrics(targetSong)
            if (!custom.isNullOrBlank()) return@withContext custom

            // 2. Fetch lyrics with timeout
            try {
                kotlinx.coroutines.withTimeoutOrNull(5000L) {
                    val repository = com.codetrio.spatialflow.data.lyrics.LyricsRepository.getInstance(this@AudioPlaybackService)
                    val latch = kotlinx.coroutines.CompletableDeferred<String?>()
                    repository.fetchLyrics(
                        targetSong.title,
                        targetSong.artist,
                        null,
                        targetSong.duration,
                        targetSong.path,
                        object : com.codetrio.spatialflow.data.lyrics.LyricsRepository.ExtendedLyricsCallback {
                            override fun onLyricsFound(result: com.codetrio.spatialflow.data.lyrics.LyricsResult) {
                                latch.complete(result.syncedLyrics ?: result.plainLyrics)
                            }
                            override fun onLyricsUpgraded(betterResult: com.codetrio.spatialflow.data.lyrics.LyricsResult) {
                                latch.complete(betterResult.syncedLyrics ?: betterResult.plainLyrics)
                            }
                            override fun onLyricsNotFound(reason: String) { latch.complete(null) }
                            override fun onInstrumental() { latch.complete(null) }
                            override fun onSearchStatus(message: String) {}
                        },
                        targetSong.videoId
                    )
                    latch.await()
                }
            } catch (_: Throwable) {
                null
            }
        }

        override fun baseParameters(): PlaybackParameters = player.playbackParameters

        override fun onVisualTransitionStarting(nextIndex: Int) {
            val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
            val prev = currentSong
            val nxt = songs.getOrNull(nextIndex) ?: songs.getOrNull(peekNextSongIndex())
            if (prev != null && nxt != null) {
                AutoMixUiState.outgoingSong.value = prev
                AutoMixUiState.incomingSong.value = nxt
                AutoMixUiState.mixProgress.value = 0f
                AutoMixUiState.mixing.value = true
            }
        }

        override fun onMixingChanged(mixing: Boolean) {
            AutoMixUiState.mixing.value = mixing
            if (!mixing) {
                AutoMixUiState.resetTransition()
                // Re-verify and sync active audio format once the transition finishes and only the new track is playing
                val fmt = getActiveAudioFormat()
                if (fmt.isNotEmpty()) viewModel?.updatePlaybackFormat(fmt)
                syncLiveTelemetryToDacManager()
            }
        }

        override fun settings(): CrossmixSettings = crossmixSettings

        override fun learnedStartLatencyMs(): Double? {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            return if (prefs.contains("crossmix_start_latency")) prefs.getFloat("crossmix_start_latency", 0f).toDouble() else null
        }

        override fun onStartLatencyLearned(ms: Double) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            prefs.edit().putFloat("crossmix_start_latency", ms.toFloat()).apply()
        }
    }

    private inner class TransportHost : TransportTransitions.Host {
        override val player: ExoPlayer get() = playerManager.player
        override fun processorFor(player: ExoPlayer): CrossmixTransitionAudioProcessor? = playerCrossmixProcessors[player]
        override fun targetVolume(): Float = currentBaseVolume
        override fun canFade(): Boolean = !isBitPerfectNow() && !crossmixDirector.isTransitioning && !playerManager.isCrossfading
        override fun beatMsFor(mediaId: String?): Double? =
            mediaId?.let { crossmixAnalysisRepository.cached(it)?.bpm }?.takeIf { it in 40f..240f }?.let { 60_000.0 / it }
        override fun onSkip(previous: Boolean): Boolean {
            if (previous) playPreviousRaw() else playNextRaw()
            return true
        }
        override fun onPlay(): Boolean {
            if (player.currentMediaItem == null) {
                val uri = viewModel?.songUri?.value
                if (uri != null) {
                    val pos = viewModel?.currentPosition?.value ?: 0
                    loadAndPlay(uri, pos.toLong())
                    return false
                }
            }
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
            }
            wasPausedByFocusLoss = false
            if (!requestAudioFocus()) {
                Log.w(TAG, "play: Audio focus request denied.")
                return false
            }
            if (isCrossfading) {
                nextPlayer?.play()
            }
            return true
        }
        override fun onPause() {
            try { hapticManager.resetPlayoutState() } catch (_: Exception) {}
            if (isCrossfading) {
                nextPlayer?.pause()
            }
            if (::playerManager.isInitialized) {
                PlaybackStateManager.savePosition(applicationContext, player.currentPosition)
            }
            if (!wasPausedByFocusLoss) {
                abandonAudioFocus()
            }
        }
    }

    private fun startCrossfadeOut() {
        val durationMs = crossfadeDurationMs
        if (!shouldExecuteCrossfade(durationMs, isBitPerfectProvider) {
            Log.d(TAG, "Crossfade is disabled in Bit-Perfect mode; bypassing startCrossfadeOut.")
        }) {
            return
        }
        playerManager.crossfadeDurationMs = durationMs
        playerManager.startCrossfade(
            viewModel = viewModel,
            onSongTransition = { nextIdx ->
                val songs = if (servicePlaylist.isNotEmpty()) servicePlaylist else (viewModel?.songList?.value ?: emptyList())
                val finalIdx = if (nextIdx >= 0) nextIdx else peekNextSongIndex()
                if (finalIdx in songs.indices) {
                    serviceCurrentIndex = finalIdx
                    nextPredictedShuffleIndex = -1
                    val song = songs[finalIdx]
                    this@AudioPlaybackService.currentSong = song
                    currentSongName = song.title
                    currentArtist = song.artist
                    song.id.let { servicePlayedShuffledIds.add(it) }

                    originalSourceUri = song.contentUri
                    currentSourceUri = song.contentUri
                    consecutivePlaybackFailures = 0
                    isNextSongPreCached = false

                    if (song.thumbnailUrl != null) {
                        setSongMetadataByUrl(song.title, song.thumbnailUrl, song.id.toString(), song.artist)
                    } else {
                        setSongMetadataForLocalSong(song)
                    }
                    if (!song.videoId.isNullOrEmpty()) {
                        telemetryManager.onSongChanged(song.videoId!!, song.duration)
                    }
                    if (::lastFmScrobbleManager.isInitialized) {
                        lastFmScrobbleManager.onTrackChanged(song)
                    }
                    updateDiscordPresence()
                    PlaybackStateManager.saveState(applicationContext, song, 0L, songs, finalIdx)
                    syncLiveTelemetryToDacManager()
                }
                viewModel?.let { vm ->
                    vm.updateSongIndexOnly(finalIdx)
                    songs.getOrNull(finalIdx)?.let { song ->
                        vm.setCurrentSong(song)
                    }
                }
            },
            onComplete = {
                completeCrossfadeHandoff()
            }
        )
    }

    private fun completeCrossfadeHandoff() {
        player.pauseAtEndOfMediaItems = false
        AutoMixUiState.resetTransition()
        com.codetrio.spatialflow.service.quality.QualityUpgradeUiState.reset()

        // Unregister listener from the old player to prevent stop() from triggering a pause callback
        player.removeListener(mainPlayerListener)

        playerManager.completeCrossfadeHandoff(viewModel) { promotedPlayer ->
            // Apply listeners to the new primary player
            promotedPlayer.addListener(mainPlayerListener)
            promotedPlayer.pauseAtEndOfMediaItems = false

            mediaSession?.player = buildForwardingPlayer(promotedPlayer)
            _activePlayerFlow.value = activeMediaPlayer

            // Trigger the listener callback manually to synchronize all UI, Notification, and progress states!
            mainPlayerListener.onIsPlayingChanged(promotedPlayer.isPlaying)

            // Preload the next song into the newly initialized nextPlayer
            handler.postDelayed({ preloadNextSongIntoQueue() }, 300)
            if (crossmixMode == CrossmixMode.CROSSMIX && !isBitPerfectNow()) {
                crossmixDirector.onItemChanged()
            }
        }
    }

    private fun handlePlaybackCompleted() {
        if (isCrossfading || crossfadeNextSongStarted || crossmixDirector.isTransitioning) return
        viewModel?.setCurrentPosition(0)
        handler.post { playNext(force = true) }
    }

    private fun cleanCache() {
        try {
            val eightDDir = File(cacheDir, "8d")
            if (eightDDir.exists()) {
                eightDDir.deleteRecursively()
            }
            cacheDir.listFiles()?.filter { it.name.startsWith("8d") }?.forEach { it.delete() }
        } catch (_: Exception) {}
    }

    internal var isBitPerfectProvider: () -> Boolean = { isBitPerfectNow() }

    internal fun loadAudioPreferences() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val isBitPerfect = isBitPerfectProvider()
        val enabled = prefs.getBoolean(KEY_CROSSFADE_ENABLED, false)
        val mode = prefs.getString("crossfade_mode", "auto") ?: "auto"
        val customDuration = prefs.getFloat(KEY_CROSSFADE_DURATION, 3f)

        crossfadeDurationMs = computeCrossfadeDurationMs(
            crossfadeEnabled = enabled,
            crossfadeMode = mode,
            configuredDurationSec = customDuration,
            isBitPerfect = isBitPerfect
        )

        crossmixMode = try {
            CrossmixMode.valueOf(prefs.getString("crossmix_mode", CrossmixMode.OFF.name) ?: CrossmixMode.OFF.name)
        } catch (_: Exception) {
            if (prefs.getBoolean("automix_enabled", false)) CrossmixMode.CROSSMIX
            else if (enabled) CrossmixMode.AUTO_CROSSFADE
            else CrossmixMode.OFF
        }
        crossmixStyle = prefs.getString("crossmix_style", "auto") ?: "auto"
        crossmixLength = try {
            CrossmixLength.valueOf(prefs.getString("crossmix_length", CrossmixLength.MEDIUM.name) ?: CrossmixLength.MEDIUM.name)
        } catch (_: Exception) { CrossmixLength.MEDIUM }
        crossmixTempoMatch = try {
            CrossmixTempoMatch.valueOf(prefs.getString("crossmix_tempo_match", CrossmixTempoMatch.OFF.name) ?: CrossmixTempoMatch.OFF.name)
        } catch (_: Exception) { CrossmixTempoMatch.OFF }
        crossmixAlwaysMix = prefs.getBoolean("crossmix_always_mix", false)
        crossmixStunts = prefs.getBoolean("crossmix_stunts", false)
        crossfadeGapless = prefs.getBoolean("crossfade_gapless", true)
        transportEffect = try {
            TransportEffect.valueOf(prefs.getString("transport_effect", TransportEffect.OFF.name) ?: TransportEffect.OFF.name)
        } catch (_: Exception) { TransportEffect.OFF }

        transportTransitions.effect = transportEffect
        transportTransitions.enabled = (crossmixMode != CrossmixMode.OFF || transportEffect != TransportEffect.OFF)
        transportTransitions.lengthMs = prefs.getFloat("transport_fade_length", 2.0f) * 1000f

        AutoMixUiState.enabled.value = (crossmixMode == CrossmixMode.CROSSMIX)
        if (crossmixMode == CrossmixMode.CROSSMIX) {
            crossmixDirector.onSettingsChanged()
        }

        audioFocusEnabled = prefs.getBoolean(KEY_AUDIO_FOCUS, true)
        autoplayEnabled = prefs.getBoolean("autoplay_enabled", true)
        hapticPauseInBackground = prefs.getBoolean("haptic_pause_background", true)
        disconnectAction = prefs.getString(KEY_DISCONNECT_ACTION, "pause") ?: "pause"
        resumeOnConnect = prefs.getBoolean(KEY_RESUME_ON_CONNECT, false)
        Log.d(TAG, "loadAudioPreferences: audioFocusEnabled=$audioFocusEnabled, crossfadeDurationMs=$crossfadeDurationMs, crossmixMode=$crossmixMode, autoplayEnabled=$autoplayEnabled, disconnectAction=$disconnectAction, resumeOnConnect=$resumeOnConnect, isBitPerfect=$isBitPerfect")

        if (crossfadeDurationMs == 0 && crossmixMode != CrossmixMode.CROSSMIX) {
            playerManager.cancelCrossfade()
        }
        
        val attrs = buildPlaybackAudioAttributes()
        if (::playerManager.isInitialized) {
            if (player.audioAttributes != attrs) {
                player.setAudioAttributes(attrs, false)
            }
            player.setHandleAudioBecomingNoisy(disconnectAction != "none")
        }
        nextPlayer?.let { next ->
            if (next.audioAttributes != attrs) {
                next.setAudioAttributes(attrs, false)
            }
            next.setHandleAudioBecomingNoisy(disconnectAction != "none")
        }
    }

    private fun setupPreferenceListener() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            Log.d(TAG, "Preference changed: $key")
            if (key == "audio_quality" || key == "data_saver") {
                Log.d(TAG, "Audio quality preference changed ($key), flushing stream caches and updating format...")
                YouTubeMusic.clearCache()
                serviceScope.launch {
                    clearFormatForSongChange()
                    preloadNextSongIntoQueue()
                    val fmt = getActiveAudioFormat()
                    if (fmt.isNotEmpty()) viewModel?.updatePlaybackFormat(fmt)
                }
            }
            if (KEY_CROSSFADE_DURATION == key || KEY_CROSSFADE_ENABLED == key || "crossfade_mode" == key || KEY_AUDIO_FOCUS == key || "autoplay_enabled" == key || KEY_DISCONNECT_ACTION == key || KEY_RESUME_ON_CONNECT == key || KEY_AUTOMIX_ENABLED == key || "crossmix_mode" == key || "crossmix_style" == key || "crossmix_length" == key || "crossmix_tempo_match" == key || "crossmix_always_mix" == key || "crossmix_stunts" == key || "crossfade_gapless" == key || "transport_effect" == key || "transport_fade_length" == key) {
                loadAudioPreferences()
            }
            if ("haptic_pause_background" == key) {
                hapticPauseInBackground = prefs.getBoolean("haptic_pause_background", true)
            }
            if (com.codetrio.spatialflow.ui.SettingsViewModel.KEY_VOLUME_NORMALIZATION_ENABLED == key || 
                com.codetrio.spatialflow.ui.SettingsViewModel.KEY_TARGET_LUFS == key) {
                updateBaseVolume()
            }
            if (key == com.codetrio.spatialflow.util.QualityModeSelector.KEY_USB_EXCLUSIVE_MODE ||
                key == com.codetrio.spatialflow.util.QualityModeSelector.KEY_DAC_DIRECT_MODE ||
                key == com.codetrio.spatialflow.util.QualityModeSelector.KEY_DAC_BIT_PERFECT ||
                key == com.codetrio.spatialflow.util.QualityModeSelector.KEY_DAC_FIXED_VOLUME
            ) {
                Log.d(TAG, "Audiophile preference changed ($key), refreshing DAC & DSP routing...")
                loadAudioPreferences()
                checkAndApplyDacRouting()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    /**
     * BroadcastReceiver for audio peripheral plug/unplug events (headset, bluetooth).
     * NOTE: This receiver handles ONLY playback policy (pause on disconnect, resume on connect).
     * Device routing and DAC configuration is owned exclusively by UsbDacManager's AudioDeviceCallback.
     */
    private fun registerAudioDeviceReceiver() {
        if (audioDeviceReceiver != null) return
        val filter = IntentFilter().apply {
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(ACTION_DUMP_BIT_PERFECT_DIAGNOSTICS)
        }
        audioDeviceReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                Log.d(TAG, "AudioDeviceReceiver action: $action")
                when (action) {
                    ACTION_DUMP_BIT_PERFECT_DIAGNOSTICS -> {
                        logBitPerfectDiagnostics()
                    }
                    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                        val prevState = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1)
                        if (state == BluetoothProfile.STATE_DISCONNECTED && prevState != BluetoothProfile.STATE_DISCONNECTED) {
                            handleAudioDisconnected()
                        } else if (state == BluetoothProfile.STATE_CONNECTED && prevState != BluetoothProfile.STATE_CONNECTED) {
                            handleAudioConnected()
                        }
                    }
                    Intent.ACTION_HEADSET_PLUG -> {
                        val state = intent.getIntExtra("state", -1)
                        if (state == 0) {
                            handleAudioDisconnected()
                        } else if (state == 1) {
                            handleAudioConnected()
                        }
                    }
                }
            }
        }
        try {
            ContextCompat.registerReceiver(
                this,
                audioDeviceReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException registering audioDeviceReceiver", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "IllegalArgumentException registering audioDeviceReceiver", e)
        }
    }

    private fun unregisterAudioDeviceReceiver() {
        audioDeviceReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Receiver already unregistered: ${e.message}")
            }
            audioDeviceReceiver = null
        }
    }

    private fun handleAudioDisconnected() {
        Log.d(TAG, "handleAudioDisconnected: disconnectAction=$disconnectAction")
        wasPausedByFocusLoss = false
        when (disconnectAction) {
            "none" -> {
                // "none" -> do nothing
            }
            else -> {
                // "pause" -> default pause playback
                pause()
            }
        }
    }

    private fun handleAudioConnected() {
        Log.d(TAG, "handleAudioConnected: resumeOnConnect=$resumeOnConnect, isPlaying=${player.isPlaying}")
        if (resumeOnConnect && !player.isPlaying) {
            play()
        }
    }

    fun getPlayerInstance(): Player = activeMediaPlayer

    inner class LocalBinder : Binder() {
        fun getService(): AudioPlaybackService = this@AudioPlaybackService
    }

    /**
     * Kept as a zero-overhead passthrough because native-depth L/R Stereo Balance now executes
     * inside [com.codetrio.spatialflow.audio.dsp.SpatialFlowMasterDspProcessor] without 16-bit downsampling.
     */
    inner class StereoBalanceProcessor : androidx.media3.common.audio.BaseAudioProcessor() {
        @Suppress("UNUSED_PARAMETER")
        fun setBalance(bal: Float) { /* handled natively by SpatialFlowMasterDspProcessor */ }

        @Volatile var enabled = true

        override fun onConfigure(inputAudioFormat: androidx.media3.common.audio.AudioProcessor.AudioFormat): androidx.media3.common.audio.AudioProcessor.AudioFormat {
            return if (com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.isSupportedEncoding(inputAudioFormat.encoding)) {
                inputAudioFormat
            } else {
                androidx.media3.common.audio.AudioProcessor.AudioFormat.NOT_SET
            }
        }

        @OptIn(UnstableApi::class)
        override fun queueInput(inputBuffer: ByteBuffer) {
            if (!inputBuffer.hasRemaining()) return
            val outBuffer = replaceOutputBuffer(inputBuffer.remaining())
            outBuffer.put(inputBuffer)
            outBuffer.flip()
        }
    }

    @OptIn(UnstableApi::class)
    private inner class SpatialFlowMediaNotificationProvider(context: Context) : 
        androidx.media3.session.MediaNotification.Provider {
        
        private val delegate = DefaultMediaNotificationProvider.Builder(context)
            .setChannelId("audio_playback_channel")
            .setChannelName(R.string.app_name)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_applogo)
            }

        override fun createNotification(
            mediaSession: MediaSession,
            mediaButtonPreferences: com.google.common.collect.ImmutableList<CommandButton>,
            actionFactory: androidx.media3.session.MediaNotification.ActionFactory,
            onNotificationChangedCallback: androidx.media3.session.MediaNotification.Provider.Callback
        ): androidx.media3.session.MediaNotification {
            val mediaNotification = delegate.createNotification(
                mediaSession,
                mediaButtonPreferences,
                actionFactory,
                onNotificationChangedCallback
            )

            val originalDeleteIntent = mediaNotification.notification.deleteIntent
            if (originalDeleteIntent != null) {
                mediaNotification.notification.deleteIntent = android.app.PendingIntent.getService(
                    this@AudioPlaybackService,
                    mediaNotification.notificationId,
                    Intent(this@AudioPlaybackService, AudioPlaybackService::class.java).apply {
                        action = ACTION_MEDIA_NOTIFICATION_DISMISSED
                        putExtra(EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT, originalDeleteIntent)
                    },
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
            }

            return mediaNotification
        }

        override fun handleCustomCommand(
            session: MediaSession,
            action: String,
            extras: Bundle
        ): Boolean = delegate.handleCustomCommand(session, action, extras)

        override fun getNotificationChannelInfo(): androidx.media3.session.MediaNotification.Provider.NotificationChannelInfo =
            delegate.notificationChannelInfo
    }

    private fun updateBaseVolume() {
        val prefs = getSharedPreferences(
            com.codetrio.spatialflow.ui.SettingsViewModel.PREFS_NAME,
            MODE_PRIVATE
        )
        val normEnabled = prefs.getBoolean(com.codetrio.spatialflow.ui.SettingsViewModel.KEY_VOLUME_NORMALIZATION_ENABLED, true)
        val fx = if (::playerManager.isInitialized) playerManager.currentEffectsState else com.codetrio.spatialflow.audio.dsp.EffectsSettingsState()
        val rgMode = if (fx.masterEnabled) fx.replayGainMode else com.codetrio.spatialflow.audio.dsp.ReplayGainMode.OFF
        val song = this.currentSong ?: servicePlaylist.getOrNull(serviceCurrentIndex) ?: viewModel?.currentSong?.value

        com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.clearTrackReplayGain()

        if (!normEnabled && rgMode == com.codetrio.spatialflow.audio.dsp.ReplayGainMode.OFF) {
            rawBaseVolume = 1.0f
            if (::playerManager.isInitialized) playerManager.setTrackGainDb(0f)
            applyCurrentBaseVolume()
            return
        }

        if (song == null) {
            if (::playerManager.isInitialized) playerManager.setTrackGainDb(0f)
            return
        }

        val targetLufs = prefs.getFloat(com.codetrio.spatialflow.ui.SettingsViewModel.KEY_TARGET_LUFS, -11f)

        // Read ReplayGain / R128 tags off-main for local files when ReplayGain is enabled
        if (rgMode != com.codetrio.spatialflow.audio.dsp.ReplayGainMode.OFF &&
            song.videoId.isNullOrEmpty() && !song.path.isNullOrEmpty() && !song.path.startsWith("http")
        ) {
            val pathCopy = song.path
            val songIdCopy = song.id
            serviceScope.launch(Dispatchers.IO) {
                val tags = com.codetrio.spatialflow.audio.dsp.ReplayGainTagReader.readFromFile(pathCopy)
                if (tags != null && tags.hasAnyTag) {
                    val rgDb = tags.resolveGainDb(
                        mode = rgMode,
                        preampDb = fx.replayGainPreampDb,
                        untaggedPreampDb = fx.replayGainUntaggedPreampDb,
                        preventClipping = fx.replayGainPreventClipping
                    )
                    com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplayGainDb =
                        if (rgMode == com.codetrio.spatialflow.audio.dsp.ReplayGainMode.ALBUM) tags.albumGainDb ?: tags.trackGainDb else tags.trackGainDb ?: tags.albumGainDb
                    com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplayPeak =
                        if (rgMode == com.codetrio.spatialflow.audio.dsp.ReplayGainMode.ALBUM) tags.albumPeak ?: tags.trackPeak else tags.trackPeak ?: tags.albumPeak
                    com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplaySource = "File Tag (${rgMode.label})"
                    withContext(Dispatchers.Main) {
                        val activeId = (this@AudioPlaybackService.currentSong ?: viewModel?.currentSong?.value)?.id
                        if (activeId == songIdCopy && ::playerManager.isInitialized) {
                            rawBaseVolume = 1.0f
                            playerManager.setTrackGainDb(rgDb)
                            applyCurrentBaseVolume()
                        }
                    }
                    return@launch
                }
                // Fallback to LUFS analyzer when file has no embedded ReplayGain tags
                val lufs = song.lufs ?: com.codetrio.spatialflow.player.LoudnessAnalyzer.analyzeLufsFast(pathCopy)?.also { measured ->
                    song.lufs = measured
                    val db = com.codetrio.spatialflow.data.db.MusicDatabase.getDatabase(applicationContext)
                    db.playlistDao().updateSongLufs(songIdCopy.toString(), measured)
                }
                withContext(Dispatchers.Main) {
                    val activeId = (this@AudioPlaybackService.currentSong ?: viewModel?.currentSong?.value)?.id
                    if (activeId != songIdCopy) return@withContext
                    if (lufs != null) {
                        com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplayGainDb = (targetLufs - lufs)
                        com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplaySource = "LUFS Measured"
                        applyLufsGain(lufs, targetLufs, fx.replayGainPreampDb, fx.replayGainPreventClipping)
                    } else if (::playerManager.isInitialized) {
                        rawBaseVolume = 1.0f
                        playerManager.setTrackGainDb(fx.replayGainUntaggedPreampDb)
                        applyCurrentBaseVolume()
                    }
                }
            }
            return
        }

        if (song.lufs != null) {
            com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplayGainDb = (targetLufs - song.lufs!!)
            com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplaySource = "Cached LUFS"
            applyLufsGain(song.lufs!!, targetLufs, if (rgMode != com.codetrio.spatialflow.audio.dsp.ReplayGainMode.OFF) fx.replayGainPreampDb else 0f, fx.replayGainPreventClipping)
        } else if (song.videoId.isNullOrEmpty() && !song.path.isNullOrEmpty() && !song.path.startsWith("http")) {
            serviceScope.launch(Dispatchers.IO) {
                val measured = com.codetrio.spatialflow.player.LoudnessAnalyzer.analyzeLufsFast(song.path)
                if (measured != null) {
                    song.lufs = measured
                    val db = com.codetrio.spatialflow.data.db.MusicDatabase.getDatabase(applicationContext)
                    db.playlistDao().updateSongLufs(song.id.toString(), measured)
                    withContext(Dispatchers.Main) {
                        com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplayGainDb = (targetLufs - measured)
                        com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplaySource = "LUFS Measured"
                        applyLufsGain(measured, targetLufs, 0f, true)
                    }
                }
            }
        } else if (!song.videoId.isNullOrEmpty()) {
            val videoIdCopy = song.videoId!!
            serviceScope.launch(Dispatchers.IO) {
                val loudnessDb = YouTubeMusic.getLoudnessDb(videoIdCopy).getOrNull()
                val estimatedLufs = if (loudnessDb != null) -14.0f + loudnessDb else -10f
                withContext(Dispatchers.Main) {
                    val activeVid = (this@AudioPlaybackService.currentSong ?: viewModel?.currentSong?.value)?.videoId
                    if (activeVid != videoIdCopy) return@withContext
                    com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplayGainDb = (targetLufs - estimatedLufs)
                    com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters.detectedReplaySource = if (loudnessDb != null) "Stream Loudness" else "Default Target"
                    val extraPreamp = if (rgMode != com.codetrio.spatialflow.audio.dsp.ReplayGainMode.OFF) fx.replayGainPreampDb else 0f
                    applyLufsGain(estimatedLufs, targetLufs, extraPreamp, fx.replayGainPreventClipping)
                }
            }
        } else {
            applyLufsGain(-10f, targetLufs, 0f, true)
        }
    }

    private fun applyLufsGain(lufs: Float, targetLufs: Float, extraPreampDb: Float = 0f, preventClipping: Boolean = true) {
        val rawGainDb = com.codetrio.spatialflow.player.VolumeNormalizer.calculateGain(lufs, targetLufs) + extraPreampDb
        val safeGainDb = if (preventClipping) rawGainDb.coerceIn(-18f, 12f) else rawGainDb.coerceIn(-18f, 18f)

        // Route BOTH positive boosts and negative cuts directly through the 64-bit DSP preamp
        // (backed by its -0.2 dBFS peak limiter), removing ExoPlayer's 1.0f volume ceiling!
        if (!isBitPerfectNow() && ::playerManager.isInitialized) {
            rawBaseVolume = 1.0f
            playerManager.setTrackGainDb(safeGainDb)
            Log.d(TAG, "Applied 64-bit DSP Normalization/RG: lufs=$lufs, target=$targetLufs, gainDb=$safeGainDb")
        } else {
            val linearVolume = com.codetrio.spatialflow.player.VolumeNormalizer.dbToLinear(safeGainDb)
            rawBaseVolume = linearVolume.coerceIn(0.0f, 1.0f)
        }

        applyCurrentBaseVolume()
    }

    private fun applyCurrentBaseVolume() {
        if (!::playerManager.isInitialized) return
        val dacConnected = com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value
        val isBitPerfect = dacConnected && com.codetrio.spatialflow.util.QualityModeSelector.isBitPerfectActive(this)
        if (isBitPerfect) {
            currentBaseVolume = 1.0f
            if (!isCrossfading && !transportTransitions.isFading) {
                player.volume = 1.0f
            }
            return
        }
        val headroom = com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.headroomMultiplier.value
        val targetVolume = (rawBaseVolume * headroom).coerceIn(0.0f, 1.0f)
        currentBaseVolume = targetVolume
        if (!isCrossfading && !transportTransitions.isFading) {
            player.volume = targetVolume
        }
    }

    private data class FilterBank(
        var leftCombs: Array<CombFilter> = emptyArray(),
        var rightCombs: Array<CombFilter> = emptyArray(),
        var leftAllpasses: Array<AllpassFilter> = emptyArray(),
        var rightAllpasses: Array<AllpassFilter> = emptyArray()
    ) {
        fun clearBuffers() {
            leftCombs.forEach { it.clear() }
            rightCombs.forEach { it.clear() }
            leftAllpasses.forEach { it.clear() }
            rightAllpasses.forEach { it.clear() }
        }
    }

    class ReverbAudioProcessor : androidx.media3.common.audio.BaseAudioProcessor() {
        @Volatile var enabled = false
        @Volatile var intensity = 0f
        @Volatile var preset = 0 // 0=None, 1=Room, 2=Hall, 3=Stadium, 4=Plate, 5=Spring

        private var activeSampleRate = 44100
        private var activePreset = -1
        
        @Volatile
        private var filterSwitch = false
        private var filterSetA: FilterBank? = null
        private var filterSetB: FilterBank? = null

        private val baseCombSizes = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        private val baseAllpassSizes = intArrayOf(556, 441, 341, 225)
        private val stereoSpread = 23

        fun clearBuffers() {
            filterSetA?.clearBuffers()
            filterSetB?.clearBuffers()
        }

        private fun updateEngineParameters(sampleRate: Int) {
            if (sampleRate == activeSampleRate && preset == activePreset && (filterSetA != null || filterSetB != null)) {
                return
            }
            activeSampleRate = sampleRate
            activePreset = preset

            val rateScale = (sampleRate.toFloat() / 44100f).coerceIn(0.5f, 2.2f)

            val (sizeScale, feedback, damp) = when (preset) {
                1 -> Triple(0.5f, 0.72f, 0.45f)   // Room: small size, high damp
                2 -> Triple(1.0f, 0.84f, 0.25f)   // Hall: medium size, balanced damp
                3 -> Triple(2.0f, 0.92f, 0.15f)   // Stadium: massive size, low damp
                4 -> Triple(0.85f, 0.80f, 0.08f)  // Plate: bright, very low damp
                5 -> Triple(0.75f, 0.85f, 0.35f)  // Spring: fluttery, warm
                else -> Triple(1.0f, 0.5f, 0.2f)
            }

            val newFilters = FilterBank()

            newFilters.leftCombs = Array(baseCombSizes.size) { i ->
                val size = (baseCombSizes[i] * rateScale * sizeScale).toInt().coerceIn(10, 8192)
                CombFilter(size, feedback, damp)
            }
            newFilters.rightCombs = Array(baseCombSizes.size) { i ->
                val size = ((baseCombSizes[i] + stereoSpread) * rateScale * sizeScale).toInt().coerceIn(10, 8192)
                CombFilter(size, feedback, damp)
            }

            newFilters.leftAllpasses = Array(baseAllpassSizes.size) { i ->
                val size = (baseAllpassSizes[i] * rateScale * sizeScale).toInt().coerceIn(5, 4096)
                AllpassFilter(size, 0.5f)
            }
            newFilters.rightAllpasses = Array(baseAllpassSizes.size) { i ->
                val size = ((baseAllpassSizes[i] + stereoSpread) * rateScale * sizeScale).toInt().coerceIn(5, 4096)
                AllpassFilter(size, 0.5f)
            }
            
            // Atomic swap
            if (filterSwitch) {
                filterSetA = newFilters
            } else {
                filterSetB = newFilters
            }
            filterSwitch = !filterSwitch
        }

        override fun onConfigure(inputAudioFormat: androidx.media3.common.audio.AudioProcessor.AudioFormat): androidx.media3.common.audio.AudioProcessor.AudioFormat {
            // Always accept & preserve native 16/24/32-bit or Float32 encoding (stereo output for 1..2 ch)
            // so toggling Reverb mid-track on 24-bit FLAC never corrupts bytes or mismatches format.
            if (!com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.isSupportedEncoding(inputAudioFormat.encoding) ||
                inputAudioFormat.channelCount !in 1..2
            ) {
                return androidx.media3.common.audio.AudioProcessor.AudioFormat.NOT_SET
            }
            return androidx.media3.common.audio.AudioProcessor.AudioFormat(
                inputAudioFormat.sampleRate,
                2,
                inputAudioFormat.encoding
            )
        }

        @Deprecated("Deprecated in Java")
        override fun onFlush() {
            clearBuffers()
        }

        override fun onReset() {
            filterSetA = null
            filterSetB = null
        }

        private val reusablePair = SamplePair()

        private fun processSample(left: Float, right: Float): SamplePair {
            val activeFilters = if (filterSwitch) filterSetB else filterSetA
            
            if (activeFilters == null || activeFilters.leftCombs.isEmpty()) {
                reusablePair.left = left
                reusablePair.right = right
                return reusablePair
            }
            
            var combOutL = 0f
            var combOutR = 0f
            for (i in activeFilters.leftCombs.indices) {
                combOutL += activeFilters.leftCombs[i].process(left)
                combOutR += activeFilters.rightCombs[i].process(right)
            }

            // Attenuate parallel comb filter sum (1/8) to keep level safe and avoid clipping
            combOutL *= 0.125f
            combOutR *= 0.125f

            var apfOutL = combOutL
            var apfOutR = combOutR
            for (i in activeFilters.leftAllpasses.indices) {
                apfOutL = activeFilters.leftAllpasses[i].process(apfOutL)
                apfOutR = activeFilters.rightAllpasses[i].process(apfOutR)
            }

            // Mix original (dry) and reverberated (wet) signal based on intensity
            val wet = intensity * 0.25f
            val dry = 1.0f - (intensity * 0.15f)
            
            reusablePair.left = softClip(left * dry + apfOutL * wet)
            reusablePair.right = softClip(right * dry + apfOutR * wet)

            return reusablePair
        }

        private fun softClip(x: Float): Float {
            return when {
                x > 0.7f -> {
                    val diff = x - 0.7f
                    0.7f + 0.3f * (diff / (0.3f + diff))
                }
                x < -0.7f -> {
                    val diff = -x - 0.7f
                    -0.7f - 0.3f * (diff / (0.3f + diff))
                }
                else -> x
            }
        }

        private val reverbDither = com.codetrio.spatialflow.audio.dsp.TpdfDither(seed = 0x7E4B_2119)

        override fun queueInput(inputBuffer: ByteBuffer) {
            if (!inputBuffer.hasRemaining()) return

            val inEnc = inputAudioFormat.encoding
            val inCh = inputAudioFormat.channelCount
            val isStereo = inCh == 2
            val bytesPerSample = com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.bytesPerSample(inEnc)
            val inputFrameSize = bytesPerSample * inCh
            if (inputFrameSize <= 0) return
            val frameCount = inputBuffer.remaining() / inputFrameSize
            if (frameCount <= 0) return
            val outBuffer = replaceOutputBuffer(frameCount * 2 * bytesPerSample)
            inputBuffer.order(java.nio.ByteOrder.nativeOrder())
            outBuffer.order(java.nio.ByteOrder.nativeOrder())

            if (!enabled || intensity <= 0.01f || preset == 0) {
                if (isStereo) {
                    outBuffer.put(inputBuffer)
                } else {
                    for (i in 0 until frameCount) {
                        val s = com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.readFloat(inputBuffer, inEnc)
                        com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.writeFloat(outBuffer, inEnc, s)
                        com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.writeFloat(outBuffer, inEnc, s)
                    }
                }
                outBuffer.flip()
                return
            }

            updateEngineParameters(inputAudioFormat.sampleRate)
            val applyDither = inEnc == C.ENCODING_PCM_16BIT

            for (i in 0 until frameCount) {
                val leftIn = com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.readFloat(inputBuffer, inEnc)
                val rightIn = if (isStereo) com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.readFloat(inputBuffer, inEnc) else leftIn
                val outPair = processSample(leftIn, rightIn)
                if (applyDither) {
                    com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.writeFloat(outBuffer, inEnc, outPair.left, reverbDither.nextLsb().toFloat())
                    com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.writeFloat(outBuffer, inEnc, outPair.right, reverbDither.nextLsb().toFloat())
                } else {
                    com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.writeFloat(outBuffer, inEnc, outPair.left)
                    com.codetrio.spatialflow.audio.dsp.PcmSampleCodec.writeFloat(outBuffer, inEnc, outPair.right)
                }
            }
            outBuffer.flip()
        }
    }
}


private class CombFilter(val size: Int, feedbackCoeff: Float, dampingCoeff: Float) {
    private val buffer = FloatArray(size)
    private var index = 0
    private var lastOutput = 0f
    
    // Clamp feedback to prevent instability
    private val feedback = feedbackCoeff.coerceIn(0.0f, 0.95f)
    private val damp = dampingCoeff.coerceIn(0.0f, 0.99f)
    
    // Subnormal number prevention (flush-to-zero)
    private val minAmp = 1e-10f

    fun process(input: Float): Float {
        val output = buffer[index]
        
        // Apply damping filter with state clamping
        lastOutput = lastOutput * (1.0f - damp) + output * damp
        lastOutput = if (kotlin.math.abs(lastOutput) < minAmp) 0f else lastOutput
        
        // Feedback loop with amplitude ceiling to prevent explosion
        val feedbackSample = (lastOutput * feedback).coerceIn(-1.0f, 1.0f)
        
        buffer[index] = (input + feedbackSample).coerceIn(-1.5f, 1.5f)
        
        index++
        if (index >= size) {
            index = 0
        }
        return output
    }
    
    fun clear() {
        buffer.fill(0f)
        lastOutput = 0f
        index = 0
    }
}

private class AllpassFilter(val size: Int, val feedback: Float) {
    private val buffer = FloatArray(size)
    private var index = 0
    private val minAmp = 1e-10f

    fun process(input: Float): Float {
        val bufOut = buffer[index]
        
        val output = -input + bufOut
        
        buffer[index] = (input + (bufOut * feedback)).coerceIn(-1.5f, 1.5f)
        
        index++
        if (index >= size) {
            index = 0
        }
        
        return if (kotlin.math.abs(output) < minAmp) 0f else output
    }
    
    fun clear() {
        buffer.fill(0f)
        index = 0
    }
}

private class SamplePair {
    var left = 0f
    var right = 0f
}



