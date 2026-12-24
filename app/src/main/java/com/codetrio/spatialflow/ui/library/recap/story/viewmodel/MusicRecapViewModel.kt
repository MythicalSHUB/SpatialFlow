package com.codetrio.spatialflow.ui.library.recap.story.viewmodel

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.ui.library.recap.story.components.buildRecapArtworkCandidates
import com.codetrio.spatialflow.ui.library.recap.story.data.FakeListeningRepository
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRepository
import com.codetrio.spatialflow.ui.library.recap.story.data.RecapArtwork
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject

@Immutable
data class MusicRecapUiState(
    val isLoading: Boolean = true,
    val data: ListeningRecapData? = null,
    val palette: RecapPalette = RecapPalette.ReferenceDefault,
    val isMuted: Boolean = false,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportLabel: String = "",
    val exportSubtitle: String = "",
    val errorMessage: String? = null
)

sealed interface MusicRecapEffect {
    data class ShowMessage(val message: String) : MusicRecapEffect
    data object Dismiss : MusicRecapEffect
}

/**
 * Unidirectional Data Flow ViewModel for the Music Recap story.
 * Works both with Hilt injection (using [FakeListeningRepository] by default)
 * and via direct [loadFromRepository] so SpatialFlow's live ViewModel adapter
 * can supply on-device Room listening stats cleanly.
 */
@HiltViewModel
class MusicRecapViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(MusicRecapUiState())
    val uiState: StateFlow<MusicRecapUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<MusicRecapEffect>(extraBufferCapacity = 4)
    val effects: SharedFlow<MusicRecapEffect> = _effects.asSharedFlow()

    fun seedInitialData(data: ListeningRecapData, palette: RecapPalette? = null) {
        _uiState.update { current ->
            if (current.data != null && !current.isLoading) current
            else current.copy(
                isLoading = false,
                data = data,
                palette = palette ?: current.palette,
                errorMessage = null
            )
        }
    }

    fun loadFromRepository(
        repository: ListeningRepository = FakeListeningRepository(),
        context: Context? = null,
        year: Int = Calendar.getInstance().get(Calendar.YEAR),
        useReferenceColorsWhenSample: Boolean = true,
        skipLoadingSpinner: Boolean = false
    ) {
        viewModelScope.launch {
            if (!skipLoadingSpinner && _uiState.value.data == null) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }
            try {
                val data = withContext(Dispatchers.IO) { repository.getRecap(year) }
                val palette = if (data.isSampleData && useReferenceColorsWhenSample) {
                    RecapPalette.ReferenceDefault
                } else {
                    resolveDynamicPalette(context, data)
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        data = data,
                        palette = palette,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                val fallback = FakeListeningRepository.sampleRecap(year)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        data = fallback,
                        palette = RecapPalette.ReferenceDefault,
                        errorMessage = e.message
                    )
                }
            }
        }
    }

    fun toggleMute() {
        _uiState.update { it.copy(isMuted = !it.isMuted) }
    }

    fun updateExportState(
        exporting: Boolean,
        progress: Float = 0f,
        label: String = "",
        subtitle: String = ""
    ) {
        _uiState.update {
            it.copy(
                isExporting = exporting,
                exportProgress = progress.coerceIn(0f, 1f),
                exportLabel = label,
                exportSubtitle = subtitle
            )
        }
    }

    fun notifyMessage(message: String) {
        _effects.tryEmit(MusicRecapEffect.ShowMessage(message))
    }

    fun requestDismiss() {
        _effects.tryEmit(MusicRecapEffect.Dismiss)
    }

    private suspend fun resolveDynamicPalette(
        context: Context?,
        data: ListeningRecapData
    ): RecapPalette = withContext(Dispatchers.IO) {
        val default = RecapPalette.ReferenceDefault
        if (context == null) {
            return@withContext RecapPalette.fromArtworkSwatches(
                topTrackPair = Color(data.topTrack.artwork.primaryColorArgb) to Color(data.topTrack.artwork.accentColorArgb),
                track2Pair = (data.topTracks.getOrNull(1)?.artwork ?: data.topTrack.artwork).let {
                    Color(it.primaryColorArgb) to Color(it.accentColorArgb)
                },
                track3Pair = (data.topTracks.getOrNull(2)?.artwork ?: data.topTrack.artwork).let {
                    Color(it.primaryColorArgb) to Color(it.accentColorArgb)
                },
                albumPair = (data.topAlbums.firstOrNull()?.artwork ?: data.topTrack.artwork).let {
                    Color(it.primaryColorArgb) to Color(it.secondaryColorArgb)
                },
                secondArtistPair = Color(data.secondArtist.artwork.primaryColorArgb) to Color(data.secondArtist.artwork.secondaryColorArgb),
                topArtistPair = Color(data.topArtist.artwork.primaryColorArgb) to Color(data.topArtist.artwork.secondaryColorArgb),
                clusterPair = (data.topAlbums.getOrNull(1)?.artwork ?: data.topTrack.artwork).let {
                    Color(it.primaryColorArgb) to Color(it.accentColorArgb)
                }
            )
        }

        val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Color, Color>>()
        coroutineScope {
            val topTrackDef = async {
                extractSwatchPairFromArtwork(context, data.topTrack.artwork, cache)
            }
            val track2Def = async {
                val art = data.topTracks.getOrNull(1)?.artwork ?: data.topTrack.artwork
                extractSwatchPairFromArtwork(context, art, cache)
            }
            val track3Def = async {
                val art = data.topTracks.getOrNull(2)?.artwork ?: data.topTrack.artwork
                extractSwatchPairFromArtwork(context, art, cache)
            }
            val albumDef = async {
                val art = data.topAlbums.firstOrNull()?.artwork ?: data.topTrack.artwork
                extractSwatchPairFromArtwork(context, art, cache)
            }
            val secondArtistDef = async {
                extractSwatchPairFromArtwork(context, data.secondArtist.artwork, cache)
            }
            val topArtistDef = async {
                extractSwatchPairFromArtwork(context, data.topArtist.artwork, cache)
            }
            val clusterDef = async {
                val art = data.topAlbums.getOrNull(1)?.artwork ?: data.topTrack.artwork
                extractSwatchPairFromArtwork(context, art, cache)
            }

            val topTrackPair = topTrackDef.await() ?: (default.tracks.accent to default.tracks.bottomBg)
            val track2Pair = track2Def.await() ?: topTrackPair
            val track3Pair = track3Def.await() ?: (default.finalScene.bottomBg to default.finalScene.midBg)
            val albumPair = albumDef.await() ?: topTrackPair
            val secondArtistPair = secondArtistDef.await() ?: (default.crew.accent to default.crew.bottomBg)
            val topArtistPair = topArtistDef.await() ?: topTrackPair
            val clusterPair = clusterDef.await() ?: (default.cluster.accent to default.cluster.bottomBg)

            RecapPalette.fromArtworkSwatches(
                topTrackPair = topTrackPair,
                track2Pair = track2Pair,
                track3Pair = track3Pair,
                albumPair = albumPair,
                secondArtistPair = secondArtistPair,
                topArtistPair = topArtistPair,
                clusterPair = clusterPair
            )
        }
    }

    private suspend fun extractSwatchPairFromArtwork(
        context: Context,
        artwork: RecapArtwork,
        cache: java.util.concurrent.ConcurrentHashMap<String, Pair<Color, Color>>
    ): Pair<Color, Color>? {
        val candidates = buildRecapArtworkCandidates(artwork)
        for (url in candidates) {
            cache[url]?.let { return it }
        }
        for (url in candidates) {
            val extracted = runCatching {
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .size(128, 128)
                    .allowHardware(false)
                    .build()
                val drawable = context.imageLoader.execute(req).drawable ?: return@runCatching null
                val bmp = (drawable as? BitmapDrawable)?.bitmap ?: drawable.toBitmap()
                RecapPalette.extractSwatchPair(bmp, Color(0xFF8A8A94), Color(0xFF3E3E46))
            }.getOrNull()
            if (extracted != null) {
                candidates.forEach { cache.putIfAbsent(it, extracted) }
                return extracted
            }
        }
        return null
    }
}
