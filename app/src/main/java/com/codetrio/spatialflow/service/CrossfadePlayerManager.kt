package com.codetrio.spatialflow.service

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.pow

@OptIn(UnstableApi::class)
class CrossfadePlayerManager(
    private val service: AudioPlaybackService,
    private val serviceScope: CoroutineScope,
    private val buildExoPlayer: (
        AudioPlaybackService.StereoBalanceProcessor,
        AudioPlaybackService.ReverbAudioProcessor,
        EightDAudioProcessor,
        com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor,
        com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor,
        SpatialAudioProcessor
    ) -> ExoPlayer
) {
    private val TAG = "CrossfadePlayerManager"

    // --- Active Playback Properties ---
    var mainProcessor: AudioPlaybackService.StereoBalanceProcessor = service.StereoBalanceProcessor()
        private set
    var mainReverbProcessor: AudioPlaybackService.ReverbAudioProcessor = AudioPlaybackService.ReverbAudioProcessor()
        private set
    var mainEightDProcessor: EightDAudioProcessor = EightDAudioProcessor()
        private set
    var mainTelemetryProcessor: com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor = com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor()
        private set
    var mainTransitionFilter: com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor = com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor()
        private set
    var mainSpatialAudioProcessor: SpatialAudioProcessor = SpatialAudioProcessor()
        private set

    var player: ExoPlayer = buildExoPlayer(mainProcessor, mainReverbProcessor, mainEightDProcessor, mainTelemetryProcessor, mainTransitionFilter, mainSpatialAudioProcessor)
        internal set

    @Volatile
    var isDspBypassed: Boolean = false
        set(value) {
            field = value
            mainTelemetryProcessor.isDspBypassed = value
            nextTelemetryProcessor?.isDspBypassed = value
            mainProcessor.enabled = !value
            nextProcessor?.enabled = !value
            mainReverbProcessor.enabled = !value && (service.viewModel?.isReverbEnabled?.value == true)
            nextReverbProcessor?.enabled = !value && (service.viewModel?.isReverbEnabled?.value == true)
            mainEightDProcessor.enabled = !value && (service.viewModel?.is8DEnabled?.value == true)
            nextEightDProcessor?.enabled = !value && (service.viewModel?.is8DEnabled?.value == true)
            mainSpatialAudioProcessor.enabled = !value && (service.viewModel?.isSpatialAudioEnabled?.value == true)
            nextSpatialAudioProcessor?.enabled = !value && (service.viewModel?.isSpatialAudioEnabled?.value == true)
            mainTransitionFilter.isDspBypassed = value
            nextTransitionFilter?.isDspBypassed = value
            if (value) {
                // When DSP is bypassed (Bit-Perfect USB DAC), immediately unbind & release all AudioEffects
                effectsExecutor.execute {
                    releaseAllAudioEffects()
                    mainTransitionFilter.open()
                    nextTransitionFilter?.open()
                }
            }
        }

    var equalizerEffect: Equalizer? = null
    var bassBoostEffect: BassBoost? = null
    var loudnessEnhancer: LoudnessEnhancer? = null
    var lastEffectsSessionId = -1

    // --- Standby Playback Properties ---
    var nextProcessor: AudioPlaybackService.StereoBalanceProcessor? = null
        private set
    var nextReverbProcessor: AudioPlaybackService.ReverbAudioProcessor? = null
        private set
    var nextEightDProcessor: EightDAudioProcessor? = null
        private set
    var nextTelemetryProcessor: com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor? = null
        private set
    var nextTransitionFilter: com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor? = null
        private set
    var nextSpatialAudioProcessor: SpatialAudioProcessor? = null
        private set
    var nextPlayer: ExoPlayer? = null
        internal set

    var nextEqualizerEffect: Equalizer? = null
    var nextBassBoostEffect: BassBoost? = null
    var nextLoudnessEnhancer: LoudnessEnhancer? = null

    // --- Crossfade States ---
    var isCrossfading = false
        internal set(value) {
            field = value
            com.codetrio.spatialflow.service.automix.AutoMixUiState.mixing.value = value
        }
    var crossfadeNextSongStarted = false
        private set
    var crossfadeDurationMs = 0
    var currentBaseVolume = 1.0f

    private var crossfadeJob: Job? = null
    private var nextPlayerListener: Player.Listener? = null
    private val effectsExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    @Volatile
    private var activeAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile
    private var nextAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    private fun getAudioSessionIds(): Pair<Int, Int> {
        val sId = if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            try { player.audioSessionId } catch (_: Exception) { C.AUDIO_SESSION_ID_UNSET }
        } else {
            activeAudioSessionId
        }
        val nextSId = if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            try { nextPlayer?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET } catch (_: Exception) { C.AUDIO_SESSION_ID_UNSET }
        } else {
            nextAudioSessionId
        }
        if (sId != C.AUDIO_SESSION_ID_UNSET) activeAudioSessionId = sId
        if (nextSId != C.AUDIO_SESSION_ID_UNSET) nextAudioSessionId = nextSId
        return Pair(sId, nextSId)
    }

    fun set8DEnabled(enabled: Boolean) {
        if (isDspBypassed) {
            mainEightDProcessor.enabled = false
            nextEightDProcessor?.enabled = false
            return
        }
        mainEightDProcessor.enabled = enabled
        nextEightDProcessor?.enabled = enabled
    }

    fun set8DSpeed(speedHz: Float) {
        if (isDspBypassed) return
        mainEightDProcessor.rotationSpeedHz = speedHz
        nextEightDProcessor?.rotationSpeedHz = speedHz
    }

    fun set8DReverb(reverb: Float) {
        if (isDspBypassed) return
        mainEightDProcessor.roomReverbIntensity = reverb
        nextEightDProcessor?.roomReverbIntensity = reverb
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        if (isDspBypassed) {
            mainSpatialAudioProcessor.enabled = false
            nextSpatialAudioProcessor?.enabled = false
            return
        }
        mainSpatialAudioProcessor.enabled = enabled
        nextSpatialAudioProcessor?.enabled = enabled
    }

    private var currentPreparedMediaId: String? = null

    // --- Standby Preparation & Preload ---
    fun prepareNextPlayer(
        uri: Uri,
        title: String,
        artist: String,
        mediaId: String,
        viewModel: PlayerSharedViewModel?,
        cueTimeMs: Long = 0L,
        onNextPlayerError: (PlaybackExceptionWrapper) -> Unit
    ) {
        if (crossfadeDurationMs <= 0 && !com.codetrio.spatialflow.service.automix.AutoMixUiState.enabled.value) return

        if (nextPlayer != null && currentPreparedMediaId == mediaId) {
            if (cueTimeMs > 0L && nextPlayer?.currentPosition != cueTimeMs) {
                runCatching { nextPlayer?.seekTo(cueTimeMs) }
            }
            return
        }
        currentPreparedMediaId = mediaId

        if (nextPlayer == null) {
            nextProcessor = service.StereoBalanceProcessor()
            nextReverbProcessor = AudioPlaybackService.ReverbAudioProcessor().apply {
                enabled = mainReverbProcessor.enabled
                intensity = mainReverbProcessor.intensity
                preset = mainReverbProcessor.preset
            }
            nextEightDProcessor = EightDAudioProcessor().apply {
                enabled = mainEightDProcessor.enabled
                rotationSpeedHz = mainEightDProcessor.rotationSpeedHz
                roomReverbIntensity = mainEightDProcessor.roomReverbIntensity
            }
            nextSpatialAudioProcessor = SpatialAudioProcessor().apply {
                enabled = mainSpatialAudioProcessor.enabled
            }
            nextTelemetryProcessor = com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor().apply {
                isDspBypassed = mainTelemetryProcessor.isDspBypassed
                activeDspList = mainTelemetryProcessor.activeDspList
            }
            nextTransitionFilter = com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor().apply {
                isDspBypassed = mainTransitionFilter.isDspBypassed
            }
            nextPlayer = buildExoPlayer(nextProcessor!!, nextReverbProcessor!!, nextEightDProcessor!!, nextTelemetryProcessor!!, nextTransitionFilter!!, nextSpatialAudioProcessor!!)
        }

        // Apply safety listener to standby player
        nextPlayerListener?.let {
            nextPlayer?.removeListener(it)
        }
        val listener = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e(TAG, "Crossfade player error: ${error.message}", error)
                onNextPlayerError(PlaybackExceptionWrapper(error))
            }
        }
        nextPlayerListener = listener
        nextPlayer?.addListener(listener)

        val item = service.buildMediaItem(uri, title, artist, mediaId)

        nextPlayer?.setMediaItem(item)
        if (cueTimeMs > 0L) {
            nextPlayer?.seekTo(cueTimeMs)
        }
        nextPlayer?.prepare()
        nextPlayer?.playWhenReady = false
        nextPlayer?.volume = 0f

        // Re-attach active hardware audio settings to standby player
        initializeNextAudioEffectsSafe(viewModel)
        
        // Match current speed/pitch settings
        viewModel?.let { vm ->
            val speed = vm.playbackSpeed.value
            val matchPitch = vm.isPitchMatched.value
            val params = PlaybackParameters(speed, if (matchPitch) 1.0f else speed)
            nextPlayer?.playbackParameters = params
        }

        Log.d(TAG, "⚡ SUCCESSFULLY PREPARED STANDBY PLAYER FOR OVERLAP TRANSITION")
    }

    // --- Synchronized Effect Handlers ---
    fun setEqualizerEnabled(enabled: Boolean, viewModel: PlayerSharedViewModel?) {
        val (sId, nextSId) = getAudioSessionIds()
        effectsExecutor.execute {
            if (isDspBypassed) {
                try { equalizerEffect?.enabled = false; equalizerEffect?.release() } catch (_: Exception) {}
                equalizerEffect = null
                try { nextEqualizerEffect?.enabled = false; nextEqualizerEffect?.release() } catch (_: Exception) {}
                nextEqualizerEffect = null
                releaseAllAudioEffects()
                return@execute
            }
            if (enabled) {
                if (equalizerEffect == null && sId != C.AUDIO_SESSION_ID_UNSET) {
                    try { equalizerEffect = Equalizer(0, sId) } catch (_: Exception) {}
                }
                if (nextEqualizerEffect == null && nextSId != C.AUDIO_SESSION_ID_UNSET) {
                    try { nextEqualizerEffect = Equalizer(0, nextSId) } catch (_: Exception) {}
                }
                try { equalizerEffect?.enabled = true } catch (_: Exception) {}
                try { nextEqualizerEffect?.enabled = true } catch (_: Exception) {}
            } else {
                try { equalizerEffect?.enabled = false; equalizerEffect?.release() } catch (_: Exception) {}
                equalizerEffect = null
                try { nextEqualizerEffect?.enabled = false; nextEqualizerEffect?.release() } catch (_: Exception) {}
                nextEqualizerEffect = null
            }
            applyEffectsFromViewModelAsync(viewModel)
        }
    }

    fun setEqBandGain(bandIndex: Int, gainDb: Int) {
        if (isDspBypassed) return
        effectsExecutor.execute {
            try {
                equalizerEffect?.setBandLevel(bandIndex.toShort(), (gainDb * 100).toShort())
            } catch (_: Exception) {}
            try {
                nextEqualizerEffect?.setBandLevel(bandIndex.toShort(), (gainDb * 100).toShort())
            } catch (_: Exception) {}
            syncTransientHapticMultipliers()
        }
    }

    fun setLoudnessEnabled(enabled: Boolean) {
        val (sId, nextSId) = getAudioSessionIds()
        effectsExecutor.execute {
            if (isDspBypassed) {
                try { loudnessEnhancer?.enabled = false; loudnessEnhancer?.release() } catch (_: Exception) {}
                loudnessEnhancer = null
                try { nextLoudnessEnhancer?.enabled = false; nextLoudnessEnhancer?.release() } catch (_: Exception) {}
                nextLoudnessEnhancer = null
                syncTransientHapticMultipliers()
                return@execute
            }
            if (enabled) {
                if (loudnessEnhancer == null && sId != C.AUDIO_SESSION_ID_UNSET) {
                    try { loudnessEnhancer = LoudnessEnhancer(sId) } catch (_: Exception) {}
                }
                if (nextLoudnessEnhancer == null && nextSId != C.AUDIO_SESSION_ID_UNSET) {
                    try { nextLoudnessEnhancer = LoudnessEnhancer(nextSId) } catch (_: Exception) {}
                }
                try { loudnessEnhancer?.enabled = true } catch (_: Exception) {}
                try { nextLoudnessEnhancer?.enabled = true } catch (_: Exception) {}
            } else {
                try { loudnessEnhancer?.enabled = false; loudnessEnhancer?.release() } catch (_: Exception) {}
                loudnessEnhancer = null
                try { nextLoudnessEnhancer?.enabled = false; nextLoudnessEnhancer?.release() } catch (_: Exception) {}
                nextLoudnessEnhancer = null
            }
            syncTransientHapticMultipliers()
        }
    }

    fun setLoudnessGain(gainDb: Int) {
        if (isDspBypassed) return
        effectsExecutor.execute {
            val gainMb = gainDb.coerceIn(0, 12) * 100
            try { loudnessEnhancer?.setTargetGain(gainMb) } catch (_: Exception) {}
            try { nextLoudnessEnhancer?.setTargetGain(gainMb) } catch (_: Exception) {}
            syncTransientHapticMultipliers()
        }
    }

    fun setPlaybackSpeed(speed: Float, matchPitch: Boolean) {
        val params = PlaybackParameters(speed, if (matchPitch) 1.0f else speed)
        player.playbackParameters = params
        nextPlayer?.playbackParameters = params
    }

    fun setBalance(balanceValue: Float) {
        val balance = balanceValue / 50.0f
        mainProcessor.setBalance(balance)
        nextProcessor?.setBalance(balance)
    }

    // --- Hardware Effects Lifecycle Management ---
    fun initializeAudioEffectsSafe(viewModel: PlayerSharedViewModel?) {
        if (isDspBypassed) {
            effectsExecutor.execute {
                releaseAudioEffectsOnly()
            }
            return
        }
        val sessionId = try { player.audioSessionId } catch (_: Exception) { C.AUDIO_SESSION_ID_UNSET }
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        activeAudioSessionId = sessionId

        effectsExecutor.execute {
            try {
                if (isDspBypassed) {
                    releaseAudioEffectsOnly()
                    return@execute
                }
                if (sessionId == lastEffectsSessionId && (equalizerEffect != null || loudnessEnhancer != null)) {
                    applyEffectsFromViewModelAsync(viewModel)
                    return@execute
                }
                releaseAudioEffectsOnly()
                lastEffectsSessionId = sessionId

                val vm = viewModel
                if (vm != null) {
                    if (vm.isEqualizerEnabled.value) {
                        try { equalizerEffect = Equalizer(0, sessionId) } catch (_: Exception) {}
                    }
                    if (vm.isLoudnessEnabled.value) {
                        try { loudnessEnhancer = LoudnessEnhancer(sessionId) } catch (_: Exception) {}
                    }
                }

                applyEffectsFromViewModelAsync(viewModel)
            } catch (ex: Exception) {
                Log.e(TAG, "Failed to init active audio effects: ${ex.message}")
            }
        }
    }

    private fun initializeNextAudioEffectsSafe(viewModel: PlayerSharedViewModel?) {
        if (isDspBypassed) {
            effectsExecutor.execute {
                releaseNextAudioEffectsOnly()
            }
            return
        }
        val nextP = nextPlayer ?: return
        val sessionId = try { nextP.audioSessionId } catch (_: Exception) { C.AUDIO_SESSION_ID_UNSET }
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        nextAudioSessionId = sessionId

        effectsExecutor.execute {
            try {
                if (isDspBypassed) {
                    releaseNextAudioEffectsOnly()
                    return@execute
                }
                releaseNextAudioEffectsOnly()

                val vm = viewModel
                if (vm != null) {
                    if (vm.isEqualizerEnabled.value) {
                        try { nextEqualizerEffect = Equalizer(0, sessionId) } catch (_: Exception) {}
                    }
                    if (vm.isLoudnessEnabled.value) {
                        try { nextLoudnessEnhancer = LoudnessEnhancer(sessionId) } catch (_: Exception) {}
                    }
                }

                applyEffectsFromViewModelAsync(viewModel)
            } catch (ex: Exception) {
                Log.e(TAG, "Failed to init next audio effects: ${ex.message}")
            }
        }
    }

    fun applyEffectsFromViewModelAsync(viewModel: PlayerSharedViewModel?) {
        val (sId, nextSId) = getAudioSessionIds()
        effectsExecutor.execute {
            if (isDspBypassed) {
                releaseAllAudioEffects()
                syncTransientHapticMultipliers()
                return@execute
            }
            val vm = viewModel ?: return@execute
            // Apply Equalizer
            try {
                if (vm.isEqualizerEnabled.value) {
                    if (equalizerEffect == null && sId != C.AUDIO_SESSION_ID_UNSET) {
                        try { equalizerEffect = Equalizer(0, sId) } catch (_: Exception) {}
                    }
                    if (nextEqualizerEffect == null && nextSId != C.AUDIO_SESSION_ID_UNSET) {
                        try { nextEqualizerEffect = Equalizer(0, nextSId) } catch (_: Exception) {}
                    }
                    equalizerEffect?.enabled = true
                    nextEqualizerEffect?.enabled = true
                    setEqBandGain(0, vm.eqBand1.value)
                    setEqBandGain(1, vm.eqBand2.value)
                    setEqBandGain(2, vm.eqBand3.value)
                    setEqBandGain(3, vm.eqBand4.value)
                    setEqBandGain(4, vm.eqBand5.value)
                } else {
                    try { equalizerEffect?.enabled = false; equalizerEffect?.release() } catch (_: Exception) {}
                    equalizerEffect = null
                    try { nextEqualizerEffect?.enabled = false; nextEqualizerEffect?.release() } catch (_: Exception) {}
                    nextEqualizerEffect = null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply Equalizer state: ${e.message}")
            }

            // Apply Reverb
            try {
                val isEnabled = vm.isReverbEnabled.value
                val intensity = vm.reverbLevel.value.coerceIn(0f, 1f)
                val preset = vm.reverbPreset.value

                mainReverbProcessor.enabled = isEnabled
                mainReverbProcessor.intensity = intensity
                mainReverbProcessor.preset = preset.toInt()

                nextReverbProcessor?.let {
                    it.enabled = isEnabled
                    it.intensity = intensity
                    it.preset = preset.toInt()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply Reverb state: ${e.message}")
            }

            // Apply 8D Audio
            try {
                val is8D = vm.is8DEnabled.value
                val speed = vm.speed8D.value
                val reverb = vm.reverb8D.value

                mainEightDProcessor.enabled = is8D
                mainEightDProcessor.rotationSpeedHz = speed
                mainEightDProcessor.roomReverbIntensity = reverb

                nextEightDProcessor?.let {
                    it.enabled = is8D
                    it.rotationSpeedHz = speed
                    it.roomReverbIntensity = reverb
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply 8D state: ${e.message}")
            }

            // Apply Loudness Enhancer
            try {
                if (vm.isLoudnessEnabled.value) {
                    if (loudnessEnhancer == null && sId != C.AUDIO_SESSION_ID_UNSET) {
                        try { loudnessEnhancer = LoudnessEnhancer(sId) } catch (_: Exception) {}
                    }
                    if (nextLoudnessEnhancer == null && nextSId != C.AUDIO_SESSION_ID_UNSET) {
                        try { nextLoudnessEnhancer = LoudnessEnhancer(nextSId) } catch (_: Exception) {}
                    }
                    loudnessEnhancer?.enabled = true
                    nextLoudnessEnhancer?.enabled = true
                    setLoudnessGain(vm.loudnessGain.value)
                } else {
                    try { loudnessEnhancer?.enabled = false; loudnessEnhancer?.release() } catch (_: Exception) {}
                    loudnessEnhancer = null
                    try { nextLoudnessEnhancer?.enabled = false; nextLoudnessEnhancer?.release() } catch (_: Exception) {}
                    nextLoudnessEnhancer = null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to apply Loudness state: ${e.message}")
            }
            syncTransientHapticMultipliers()
        }
    }

    private fun syncTransientHapticMultipliers() {
        val hm = try {
            service.hapticManager
        } catch (_: Exception) {
            return
        }
        val vm = service.viewModel
        if (isDspBypassed || vm == null) {
            hm.eqBassTransientMultiplier = 1.0f
            hm.eqMidTransientMultiplier = 1.0f
            hm.loudnessTransientMultiplier = 1.0f
            return
        }
        hm.eqBassTransientMultiplier = if (vm.isEqualizerEnabled.value) {
            val avgLowDb = (vm.eqBand1.value + vm.eqBand2.value) * 0.5f
            10f.pow(avgLowDb.coerceIn(-6f, 12f) / 24f).coerceIn(0.85f, 1.45f)
        } else {
            1.0f
        }
        hm.eqMidTransientMultiplier = if (vm.isEqualizerEnabled.value) {
            val avgMidDb = (vm.eqBand3.value + vm.eqBand4.value) * 0.5f
            10f.pow(avgMidDb.coerceIn(-6f, 12f) / 28f).coerceIn(0.85f, 1.35f)
        } else {
            1.0f
        }
        hm.loudnessTransientMultiplier = if (vm.isLoudnessEnabled.value) {
            10f.pow(vm.loudnessGain.value.coerceIn(0, 12) / 36f).coerceIn(1.0f, 1.35f)
        } else {
            1.0f
        }
    }

    private fun releaseAudioEffectsOnly() {
        try { equalizerEffect?.enabled = false; equalizerEffect?.release() } catch (_: Exception) {}
        equalizerEffect = null
        try { bassBoostEffect?.enabled = false; bassBoostEffect?.release() } catch (_: Exception) {}
        bassBoostEffect = null
        try {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.setTargetGain(0)
            loudnessEnhancer?.release()
        } catch (_: Exception) {}
        loudnessEnhancer = null
        mainReverbProcessor.clearBuffers()
    }

    private fun releaseNextAudioEffectsOnly() {
        try { nextEqualizerEffect?.enabled = false; nextEqualizerEffect?.release() } catch (_: Exception) {}
        nextEqualizerEffect = null
        try { nextBassBoostEffect?.enabled = false; nextBassBoostEffect?.release() } catch (_: Exception) {}
        nextBassBoostEffect = null
        try {
            nextLoudnessEnhancer?.enabled = false
            nextLoudnessEnhancer?.setTargetGain(0)
            nextLoudnessEnhancer?.release()
        } catch (_: Exception) {}
        nextLoudnessEnhancer = null
        nextReverbProcessor?.clearBuffers()
    }

    /**
     * Completely strips and destroys all audio effects, boosters, and DSP processors
     * when a USB DAC is connected, ensuring 100% pure bit-exact music playout.
     */
    fun stripAllEffectsForDac() {
        isDspBypassed = true
        effectsExecutor.execute {
            releaseAudioEffectsOnly()
            releaseNextAudioEffectsOnly()
            mainReverbProcessor.enabled = false
            nextReverbProcessor?.enabled = false
            mainEightDProcessor.enabled = false
            nextEightDProcessor?.enabled = false
            mainSpatialAudioProcessor.enabled = false
            nextSpatialAudioProcessor?.enabled = false
            mainProcessor.enabled = false
            nextProcessor?.enabled = false
            syncTransientHapticMultipliers()
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (!isCrossfading) {
                try { player.volume = 1.0f } catch (_: Exception) {}
                try { nextPlayer?.volume = 1.0f } catch (_: Exception) {}
            }
        }
    }

    fun releaseAllAudioEffects() {
        releaseAudioEffectsOnly()
        releaseNextAudioEffectsOnly()
    }

    // --- Coroutine Equal-Power Crossfader Transition ---
    fun startCrossfade(
        viewModel: PlayerSharedViewModel?,
        onSongTransition: (Int) -> Unit,
        onComplete: () -> Unit
    ) {
        if (isCrossfading || nextPlayer == null) return
        isCrossfading = true
        crossfadeNextSongStarted = true

        val incomingPlayer = nextPlayer!!
        incomingPlayer.volume = 0f
        incomingPlayer.playbackParameters = player.playbackParameters
        com.codetrio.spatialflow.service.automix.AutoMixUiState.mixing.value = true

        // In Bit-Perfect mode (USB DAC only), software volume must not touch PCM samples.
        // For wireless (Bluetooth) devices, crossfade operates normally.
        if (com.codetrio.spatialflow.util.QualityModeSelector.isBitPerfectActive(service)) {
            com.codetrio.spatialflow.service.automix.AutoMixUiState.mixing.value = false
            incomingPlayer.volume = 1.0f
            player.volume = 1.0f
            val nextIdx = viewModel?.getNextSongIndex() ?: -1
            onSongTransition(nextIdx)
            onComplete()
            return
        }

        // Launch coroutine crossfade loop
        crossfadeJob?.cancel()
        crossfadeJob = serviceScope.launch(Dispatchers.Main) {
            var fadeMs = crossfadeDurationMs.toLong().coerceAtLeast(1000L)

            // Re-clamp fadeMs if outgoing track has less duration remaining
            val outgoingDuration = player.duration
            if (outgoingDuration != C.TIME_UNSET && outgoingDuration > 0L) {
                val leftMs = outgoingDuration - player.currentPosition - 150L
                if (leftMs < fadeMs) {
                    fadeMs = leftMs.coerceAtLeast(500L)
                }
            }

            // Buffer readiness check (6000ms timeout, 2500ms smooth buffer requirement)
            val requiredBufferedMs = 2500L.coerceAtMost(fadeMs)
            if (!awaitCrossfadePlayerReady(incomingPlayer, 6000L, requiredBufferedMs)) {
                Log.w(TAG, "Standby player not ready in time; aborting crossfade")
                cancelCrossfade()
                return@launch
            }

            incomingPlayer.playWhenReady = true
            incomingPlayer.play()

            // Await incoming audio advancement to prevent silent dips or unbuffered pops
            val advanced = awaitAudioPositionAdvancement(incomingPlayer, 2000L)
            if (!advanced) {
                Log.w(TAG, "Standby player failed to advance audio; aborting crossfade")
                cancelCrossfade()
                return@launch
            }

            // Incoming audio is actively rolling: now safely tell outgoing player to stop at its end
            player.pauseAtEndOfMediaItems = true

            var elapsedMs = 0L
            var lastTickMs = android.os.SystemClock.elapsedRealtime()

            while (isActive && elapsedMs < fadeMs) {
                val outDur = player.duration
                val outgoingPausedAtEnd = player.playbackState == Player.STATE_ENDED ||
                    (!player.playWhenReady &&
                     player.playbackState == Player.STATE_READY &&
                     outDur != C.TIME_UNSET &&
                     player.currentPosition >= outDur - 250L)

                if (outgoingPausedAtEnd) {
                    player.volume = 0f
                    incomingPlayer.volume = currentBaseVolume
                    break
                }

                // If both players are paused, suspend crossfade progress and wait
                if (!player.isPlaying && !incomingPlayer.isPlaying) {
                    delay(50L)
                    lastTickMs = android.os.SystemClock.elapsedRealtime()
                    continue
                }

                val nowMs = android.os.SystemClock.elapsedRealtime()
                elapsedMs = (elapsedMs + (nowMs - lastTickMs)).coerceAtMost(fadeMs)
                lastTickMs = nowMs

                val progress = (elapsedMs.toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)

                // Gain curves: equal-power quarter-sine curves
                val halfPi = (Math.PI / 2.0).toFloat()
                player.volume = (kotlin.math.cos(progress * halfPi) * currentBaseVolume).coerceIn(0f, 1f)
                incomingPlayer.volume = (kotlin.math.sin(progress * halfPi) * currentBaseVolume).coerceIn(0f, 1f)

                delay(32L)
            }

            // Shift viewModel song pointer index and notification at promotion/handoff
            val nextIdx = viewModel?.getNextSongIndex() ?: -1
            onSongTransition(nextIdx)

            onComplete()
        }
    }

    private fun hasBufferedForSmoothStart(
        targetPlayer: ExoPlayer,
        minimumBufferedMs: Long,
    ): Boolean {
        if (minimumBufferedMs <= 0L) return true
        val duration = targetPlayer.duration
        val currentPosition = targetPlayer.currentPosition.coerceAtLeast(0L)
        val remainingDuration =
            if (duration != C.TIME_UNSET && duration > currentPosition) {
                duration - currentPosition
            } else {
                Long.MAX_VALUE
            }
        val requiredBufferedMs = minimumBufferedMs.coerceAtMost(remainingDuration)
        if (requiredBufferedMs <= 0L) return true

        val bufferedDuration = targetPlayer.totalBufferedDuration.coerceAtLeast(0L)
        if (bufferedDuration >= requiredBufferedMs) return true

        return duration != C.TIME_UNSET &&
            targetPlayer.bufferedPosition >= duration - 150L
    }

    private suspend fun awaitCrossfadePlayerReady(
        crossfadePlayer: ExoPlayer,
        timeoutMs: Long,
        minimumBufferedMs: Long,
    ): Boolean {
        val deadlineMs = android.os.SystemClock.elapsedRealtime() + timeoutMs
        while (serviceScope.isActive && android.os.SystemClock.elapsedRealtime() < deadlineMs) {
            val isReady = crossfadePlayer.playbackState == Player.STATE_READY
            val isEnded = crossfadePlayer.playbackState == Player.STATE_ENDED
            val hasError = crossfadePlayer.playerError != null
            val bufferedEnough = hasBufferedForSmoothStart(crossfadePlayer, minimumBufferedMs)
            if (hasError || isEnded) return false
            if (isReady && bufferedEnough) return true
            if (crossfadePlayer.playbackState == Player.STATE_IDLE) {
                crossfadePlayer.prepare()
            }
            delay(50L)
        }
        return crossfadePlayer.playbackState == Player.STATE_READY &&
            crossfadePlayer.playerError == null &&
            hasBufferedForSmoothStart(crossfadePlayer, minimumBufferedMs)
    }

    private suspend fun awaitAudioPositionAdvancement(
        targetPlayer: ExoPlayer,
        timeoutMs: Long = 2000L
    ): Boolean {
        val deadlineMs = android.os.SystemClock.elapsedRealtime() + timeoutMs
        var lastPositionMs = targetPlayer.currentPosition
        while (serviceScope.isActive && android.os.SystemClock.elapsedRealtime() < deadlineMs) {
            if (targetPlayer.playerError != null) return false
            delay(80L)
            val positionMs = targetPlayer.currentPosition
            if (targetPlayer.playbackState == Player.STATE_READY && (targetPlayer.isPlaying || positionMs > lastPositionMs)) {
                return true
            }
            lastPositionMs = positionMs
        }
        return false
    }

    fun completeCrossfadeHandoff(
        viewModel: PlayerSharedViewModel?,
        onPromotionComplete: (ExoPlayer) -> Unit
    ) {
        crossfadeJob = null
        val oldPlayer = player
        val newPlayer = nextPlayer ?: return

        player = newPlayer
        
        // Swap processors
        mainProcessor = nextProcessor ?: service.StereoBalanceProcessor()
        mainReverbProcessor = nextReverbProcessor ?: AudioPlaybackService.ReverbAudioProcessor()
        mainEightDProcessor = nextEightDProcessor ?: EightDAudioProcessor()
        mainSpatialAudioProcessor = nextSpatialAudioProcessor ?: SpatialAudioProcessor()
        nextTelemetryProcessor?.let { mainTelemetryProcessor = it }
        mainTransitionFilter = nextTransitionFilter ?: com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor()
        mainTransitionFilter.open()

        // Remove safety listener from promoted player
        nextPlayerListener?.let {
            newPlayer.removeListener(it)
        }
        nextPlayerListener = null

        // Stop and release old player
        oldPlayer.stop()
        oldPlayer.release()

        activeAudioSessionId = nextAudioSessionId
        nextAudioSessionId = C.AUDIO_SESSION_ID_UNSET

        // Re-initialize standby player container
        nextProcessor = service.StereoBalanceProcessor()
        nextReverbProcessor = AudioPlaybackService.ReverbAudioProcessor()
        nextEightDProcessor = EightDAudioProcessor().apply {
            enabled = mainEightDProcessor.enabled
            rotationSpeedHz = mainEightDProcessor.rotationSpeedHz
            roomReverbIntensity = mainEightDProcessor.roomReverbIntensity
        }
        nextSpatialAudioProcessor = SpatialAudioProcessor().apply {
            enabled = mainSpatialAudioProcessor.enabled
        }
        nextTelemetryProcessor = com.codetrio.spatialflow.service.dac.AudioTelemetryProcessor().apply {
            isDspBypassed = mainTelemetryProcessor.isDspBypassed
            activeDspList = mainTelemetryProcessor.activeDspList
        }
        nextTransitionFilter = com.codetrio.spatialflow.crossmix.audio.CrossmixTransitionAudioProcessor().apply {
            isDspBypassed = mainTransitionFilter.isDspBypassed
        }
        nextPlayer = buildExoPlayer(nextProcessor!!, nextReverbProcessor!!, nextEightDProcessor!!, nextTelemetryProcessor!!, nextTransitionFilter!!, nextSpatialAudioProcessor!!)

        // Reset speed to user setting without unnecessary Sonic filter resets
        viewModel?.let { vm ->
            val speed = vm.playbackSpeed.value
            val matchPitch = vm.isPitchMatched.value
            val targetPitch = if (matchPitch) 1.0f else speed
            val currentParams = player.playbackParameters
            if (currentParams.speed != speed || currentParams.pitch != targetPitch) {
                player.playbackParameters = PlaybackParameters(speed, targetPitch)
            }
        }

        // Apply hardware audio configurations to new active player session ID
        initializeAudioEffectsSafe(viewModel)

        isCrossfading = false
        crossfadeNextSongStarted = false
        currentPreparedMediaId = null
        com.codetrio.spatialflow.service.automix.AutoMixUiState.mixing.value = false
        com.codetrio.spatialflow.service.automix.AutoMixUiState.transitionWindow.value = null

        onPromotionComplete(newPlayer)
    }

    fun cancelCrossfade() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        
        nextPlayerListener?.let {
            nextPlayer?.removeListener(it)
        }
        nextPlayerListener = null

        nextPlayer?.stop()
        nextPlayer?.release()
        nextPlayer = null
        currentPreparedMediaId = null
        nextTelemetryProcessor = null
        nextProcessor = null
        nextReverbProcessor = null
        nextEightDProcessor = null
        nextSpatialAudioProcessor = null
        nextTransitionFilter?.open()
        nextTransitionFilter = null
        mainTransitionFilter.open()
        releaseNextAudioEffectsOnly()

        isCrossfading = false
        crossfadeNextSongStarted = false
        player.pauseAtEndOfMediaItems = false
        player.volume = currentBaseVolume
        com.codetrio.spatialflow.service.automix.AutoMixUiState.mixing.value = false
        com.codetrio.spatialflow.service.automix.AutoMixUiState.transitionWindow.value = null
    }

    fun release() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        
        player.release()
        
        nextPlayerListener?.let {
            nextPlayer?.removeListener(it)
        }
        nextPlayerListener = null
        nextPlayer?.release()
        
        releaseAllAudioEffects()
        effectsExecutor.shutdownNow()
    }
}

// Custom wrapper to bridge Media3 exception to manager callback
class PlaybackExceptionWrapper(val exception: androidx.media3.common.PlaybackException)
