package com.codetrio.spatialflow.viewmodel.lyrics

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.data.lyrics.LrcParser
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricsRepository
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.LyricsRomanizationPreferences
import com.codetrio.spatialflow.data.lyrics.LyricsRomanizer
import com.codetrio.spatialflow.data.lyrics.LyricsState
import com.codetrio.spatialflow.model.SongItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Handles lyrics state, fetch, and retry flows for player view models.
 * Kotlin + StateFlow implementation for modern reactive architecture.
 */
class PlayerLyricsStateController(private val logTag: String) {
    private var activeLyricsTrackKey: String? = null
    private var applicationContext: Context? = null

    private val _syncedLyrics = MutableStateFlow<List<LyricLine>?>(null)
    val syncedLyrics: StateFlow<List<LyricLine>?> = _syncedLyrics.asStateFlow()

    private val _plainLyrics = MutableStateFlow<String?>(null)
    val plainLyrics: StateFlow<String?> = _plainLyrics.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<Throwable?>(null)
    val error: StateFlow<Throwable?> = _error.asStateFlow()

    private val _isLyricsModeEnabled = MutableStateFlow(false)
    val isLyricsModeEnabled: StateFlow<Boolean> = _isLyricsModeEnabled.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsState.IDLE)
    val lyricsState: StateFlow<LyricsState> = _lyricsState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)

    private val _providerResults = MutableStateFlow<Map<String, LyricsResult>>(emptyMap())
    val providerResults: StateFlow<Map<String, LyricsResult>> = _providerResults.asStateFlow()

    private val _selectedProvider = MutableStateFlow<String?>(null)
    val selectedProvider: StateFlow<String?> = _selectedProvider.asStateFlow()

    val shouldShowLyrics: Boolean get() = _isLyricsModeEnabled.value

    private fun romanizeIfEnabled(lines: List<LyricLine>): List<LyricLine> {
        val context = applicationContext ?: return lines
        val prefs = LyricsRomanizationPreferences.fromContext(context)
        return LyricsRomanizer.romanizeLines(lines, prefs)
    }

    private fun romanizePlainIfEnabled(text: String): String {
        val context = applicationContext ?: return text
        val prefs = LyricsRomanizationPreferences.fromContext(context)
        return if (prefs.isEnabled) {
            LyricsRomanizer.romanizePlainLyrics(text, prefs)
        } else {
            text
        }
    }

    fun refreshRomanization(context: Context? = null) {
        context?.let { applicationContext = it.applicationContext }
        val currentLines = _syncedLyrics.value
        if (!currentLines.isNullOrEmpty()) {
            _syncedLyrics.value = romanizeIfEnabled(currentLines)
        }
        val currentPlain = _plainLyrics.value
        if (!currentPlain.isNullOrBlank()) {
            _plainLyrics.value = romanizePlainIfEnabled(currentPlain)
        }
    }

    private fun getTrackKey(song: SongItem?): String? {
        if (song == null) return null
        return song.videoId ?: song.path ?: song.id.toString()
    }

    fun setLyricsModeEnabled(enabled: Boolean, context: Context? = null, song: SongItem? = null) {
        _isLyricsModeEnabled.value = enabled
        context?.let { applicationContext = it.applicationContext }
        if (enabled && context != null && song != null) {
            if (_syncedLyrics.value.isNullOrEmpty() && _plainLyrics.value.isNullOrBlank() && _lyricsState.value != LyricsState.FETCHING) {
                fetchLyrics(context, song)
            }
        }
    }

    fun clearForSongChange(song: SongItem? = null) {
        activeLyricsTrackKey = getTrackKey(song)
        _syncedLyrics.value = null
        _plainLyrics.value = null
        _error.value = null
        _isLoading.value = false
        _lyricsState.value = LyricsState.IDLE
        _statusMessage.value = null
        _providerResults.value = emptyMap()
        _selectedProvider.value = null
    }

    fun updateCustomLyrics(lyricsText: String, context: Context? = null) {
        context?.let { applicationContext = it.applicationContext }
        val parsedLines = LrcParser.parse(lyricsText)
        if (parsedLines.isNotEmpty()) {
            _syncedLyrics.value = romanizeIfEnabled(parsedLines)
            _plainLyrics.value = null
        } else {
            _syncedLyrics.value = null
            val rawPlain = sanitizePlainLyrics(lyricsText).ifBlank { null }
            _plainLyrics.value = rawPlain?.let { romanizePlainIfEnabled(it) }
        }
        _lyricsState.value = LyricsState.SUCCESS
        _error.value = null
    }

    fun fetchLyrics(context: Context, song: SongItem?) {
        if (song == null) return
        applicationContext = context.applicationContext

        val repository = LyricsRepository.getInstance(context)
        val trackKey = getTrackKey(song)
        activeLyricsTrackKey = trackKey
        repository.cancelCurrent()

        // Check local custom/edited lyrics storage or sidecar file first
        val customLyrics = com.codetrio.spatialflow.data.lyrics.CustomLyricsStorage.getCustomLyrics(context, song)
            ?: com.codetrio.spatialflow.data.lyrics.CustomLyricsStorage.findSidecarLyrics(song)
        if (!customLyrics.isNullOrBlank()) {
            updateCustomLyrics(customLyrics)
            return
        }

        // Reset state
        _lyricsState.value = LyricsState.IDLE
        _syncedLyrics.value = null
        _plainLyrics.value = null
        _error.value = null
        _providerResults.value = emptyMap()
        _selectedProvider.value = null

        setLyricsState(LyricsState.FETCHING)
        _statusMessage.value = "Searching for lyrics..."

        repository.fetchLyrics(
            song.title,
            song.artist,
            null,
            song.duration,
            song.path,
            createCallback(
                requestTrackKey = trackKey,
                keepExistingLyricsOnNotFound = true,
                instrumentalMessage = "Instrumental track - no vocals",
                logUpgrades = true
            ),
            song.videoId
        )
    }

    fun retryLyrics(context: Context, song: SongItem?) {
        if (song == null) return
        applicationContext = context.applicationContext

        val trackKey = getTrackKey(song)
        activeLyricsTrackKey = trackKey

        // Reset state
        _syncedLyrics.value = null
        _plainLyrics.value = null
        _error.value = null
        _lyricsState.value = LyricsState.IDLE
        _providerResults.value = emptyMap()
        _selectedProvider.value = null

        setLyricsState(LyricsState.FETCHING)
        _statusMessage.value = "Retrying all sources..."

        LyricsRepository.getInstance(context).retryLyrics(
            song.title,
            song.artist,
            null,
            song.duration,
            song.path,
            createCallback(
                requestTrackKey = trackKey,
                keepExistingLyricsOnNotFound = false,
                instrumentalMessage = "Instrumental track",
                logUpgrades = false
            ),
            song.videoId
        )
    }

    fun selectProvider(providerName: String, context: Context? = null, song: SongItem? = null) {
        context?.let { applicationContext = it.applicationContext }
        _selectedProvider.value = providerName
        val result = _providerResults.value[providerName]
        if (result != null && result.hasLyrics()) {
            applyLyricsResult(result)
            _lyricsState.value = LyricsState.SUCCESS
            _error.value = null
        }
    }

    fun determineBestResult(results: Map<String, LyricsResult>): LyricsResult? {
        val candidates = results.values

        // Ensure isWordByWord flag is accurately populated from content heuristics
        candidates.forEach { candidate ->
            candidate.isWordByWord = com.codetrio.spatialflow.data.lyrics.LyricsNormalizer.checkIsWordByWord(candidate.syncedLyrics)
        }

        // First priority: Karaoke (word-by-word)
        val karaokeCandidates = candidates.filter { it.isWordByWord && it.hasLyrics() }
        if (karaokeCandidates.isNotEmpty()) {
            return karaokeCandidates.maxByOrNull { it.confidence }
        }

        // Second priority: Synced
        val syncedCandidates = candidates.filter { it.isSynced && it.hasLyrics() }
        if (syncedCandidates.isNotEmpty()) {
            return syncedCandidates.maxByOrNull { it.confidence }
        }

        // Third priority: Plain lyrics
        val plainCandidates = candidates.filter { !it.isSynced && !it.isWordByWord && !it.isInstrumental && it.hasLyrics() }
        if (plainCandidates.isNotEmpty()) {
            return plainCandidates.maxByOrNull { it.confidence }
        }

        // Fourth priority: Instrumental
        return candidates.firstOrNull { it.isInstrumental }
    }

    private fun createCallback(
        requestTrackKey: String?,
        keepExistingLyricsOnNotFound: Boolean,
        instrumentalMessage: String,
        logUpgrades: Boolean
    ): LyricsRepository.ExtendedLyricsCallback {
        return object : LyricsRepository.ExtendedLyricsCallback {
            override fun onLyricsFound(result: LyricsResult) {
                if (!isActiveLyricsRequest(requestTrackKey)) return

                if (_selectedProvider.value == null || _selectedProvider.value == result.providerName) {
                    applyLyricsResult(result)
                    _lyricsState.value = LyricsState.SUCCESS
                    _isLoading.value = false
                    _error.value = null
                    _statusMessage.value = "Lyrics from ${result.providerName}"
                }
            }

            override fun onLyricsUpgraded(betterResult: LyricsResult) {
                if (!isActiveLyricsRequest(requestTrackKey)) return

                val upgradedSynced = betterResult.syncedLyrics
                if (_selectedProvider.value == null && !upgradedSynced.isNullOrEmpty()) {
                    val lines = LrcParser.parse(upgradedSynced)
                    _syncedLyrics.value = romanizeIfEnabled(lines)
                    _plainLyrics.value = null
                    _lyricsState.value = LyricsState.SUCCESS
                    if (logUpgrades) {
                        _statusMessage.value = "Upgraded to synced lyrics from ${betterResult.providerName}"
                        Log.d(logTag, "Lyrics upgraded to synced from ${betterResult.providerName}")
                    }
                }
            }

            override fun onLyricsNotFound(reason: String) {
                if (!isActiveLyricsRequest(requestTrackKey)) return

                if (keepExistingLyricsOnNotFound && hasLyricsData()) return

                if (_syncedLyrics.value.isNullOrEmpty() && _plainLyrics.value.isNullOrEmpty()) {
                    _lyricsState.value = LyricsState.FAILED
                    _isLoading.value = false
                    _error.value = Exception(reason)
                    _statusMessage.value = null
                }
            }

            override fun onInstrumental() {
                if (!isActiveLyricsRequest(requestTrackKey)) return

                if (_syncedLyrics.value.isNullOrEmpty() && _plainLyrics.value.isNullOrEmpty()) {
                    _lyricsState.value = LyricsState.FAILED
                    _isLoading.value = false
                    _error.value = Exception(instrumentalMessage)
                    _statusMessage.value = null
                }
            }

            override fun onSearchStatus(message: String) {
                if (!isActiveLyricsRequest(requestTrackKey)) return

                _statusMessage.value = message
            }

            override fun onProviderResult(providerName: String, result: LyricsResult?) {
                if (!isActiveLyricsRequest(requestTrackKey)) return

                val currentMap = _providerResults.value.toMutableMap()
                if (result != null) {
                    currentMap[providerName] = result
                } else {
                    currentMap[providerName] = LyricsResult(providerName = providerName, confidence = -1f)
                }
                _providerResults.value = currentMap

                if (_selectedProvider.value == providerName) {
                    if (result != null && result.hasLyrics()) {
                        applyLyricsResult(result)
                        _lyricsState.value = LyricsState.SUCCESS
                        _error.value = null
                    }
                } else if (_selectedProvider.value == null) {
                    val best = determineBestResult(currentMap)
                    if (best != null && best.hasLyrics()) {
                        applyLyricsResult(best)
                        _lyricsState.value = LyricsState.SUCCESS
                        _error.value = null
                    } else if (best != null && best.isInstrumental) {
                        _syncedLyrics.value = null
                        _plainLyrics.value = null
                        _lyricsState.value = LyricsState.FAILED
                        _error.value = Exception(instrumentalMessage)
                    }
                }
            }
        }
    }

    private fun isActiveLyricsRequest(requestTrackKey: String?): Boolean {
        return activeLyricsTrackKey != null && activeLyricsTrackKey == requestTrackKey
    }

    private fun applyLyricsResult(result: LyricsResult) {
        val synced = result.syncedLyrics
        val plain = result.plainLyrics
        if (!synced.isNullOrEmpty()) {
            val lines = LrcParser.parse(synced)
            if (lines.isNotEmpty()) {
                _syncedLyrics.value = romanizeIfEnabled(lines)
                _plainLyrics.value = null
                return
            }
        }
        
        if (!plain.isNullOrEmpty()) {
            _syncedLyrics.value = null
            val cleanPlain = sanitizePlainLyrics(plain)
            _plainLyrics.value = if (cleanPlain.isNotBlank()) romanizePlainIfEnabled(cleanPlain) else null
        } else {
            _syncedLyrics.value = null
            _plainLyrics.value = null
        }
    }

    private fun sanitizePlainLyrics(plain: String): String {
        var s = plain.trim()
        if (s.startsWith("{") && s.endsWith("}")) {
            try {
                val json = com.google.gson.JsonParser.parseString(s).asJsonObject
                for (key in listOf("lyrics", "plainLyrics", "content", "data", "text")) {
                    if (json.has(key) && json.get(key).isJsonPrimitive) {
                        s = json.get(key).asString.trim()
                        break
                    }
                }
            } catch (_: Exception) {}
        }
        if (s.contains("<tt", ignoreCase = true) || s.contains("<?xml", ignoreCase = true) || s.contains("<p", ignoreCase = true)) {
            val pMatches = Regex("""<p\b[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).findAll(s)
            val extracted = pMatches.map { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            if (extracted.isNotBlank()) {
                return extracted
            }
            return s.replace(Regex("<[^>]+>"), "").trim()
        }
        return s.replace(Regex("<[^>]+>"), "").trim()
    }

    private fun hasLyricsData(): Boolean {
        val synced = _syncedLyrics.value
        val plain = _plainLyrics.value
        return !synced.isNullOrEmpty() || !plain.isNullOrEmpty()
    }

    private fun setLyricsState(newState: LyricsState) {
        val current = _lyricsState.value
        if (!current.canTransitionTo(newState)) {
            Log.w(logTag, "Invalid lyrics state transition: $current -> $newState. Blocked.")
            return
        }
        _lyricsState.value = newState
        _isLoading.value = newState.isLoading
    }
}
