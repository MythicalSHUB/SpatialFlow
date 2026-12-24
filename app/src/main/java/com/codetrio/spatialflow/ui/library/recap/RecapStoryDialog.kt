@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.library.recap

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.WindowManager
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.library.recap.story.MusicRecapScreen
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapExitAnchors
import com.codetrio.spatialflow.ui.library.recap.story.data.SpatialFlowListeningRepository
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Calendar
import java.util.Locale

/**
 * Full-screen edge-to-edge dialog hosting the 13-scene [MusicRecapScreen].
 * Uses `windowAnimations = 0` and `fitInsetsTypes = 0` for instant zero-fade open & close
 * and true edge-to-edge rendering across Xiaomi/HyperOS and Android 14–16.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun RecapStoryDialog(
    recap: PlayerSharedViewModel.ListeningRecap,
    timeRangeLabel: String,
    viewModel: PlayerSharedViewModel,
    exitAnchors: RecapExitAnchors? = null,
    onCovered: () -> Unit = {},
    onReturned: () -> Unit = {},
    onDismissRequest: () -> Unit
) {
    val audioService by viewModel.audioServiceState.collectAsStateWithLifecycle()

    // Pause the main player while the recap plays its own snippets, and hand playback back on close
    DisposableEffect(Unit) {
        val service = viewModel.audioService
        val wasPlaying = service?.isPlaying() == true
        if (wasPlaying) {
            service.pause(useTransition = false)
        }
        onDispose {
            if (wasPlaying) {
                service.play(useTransition = false)
            }
        }
    }

    val year = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val audioUriResolver = remember(viewModel) {
        { songId: String ->
            resolveRecapAudioUri(
                songId = songId,
                localSongs = viewModel.localSongs.value,
                queueSongs = viewModel.songList.value
            )
        }
    }
    val initialData = remember(recap, year, viewModel) {
        SpatialFlowListeningRepository.buildRecapSync(
            year = year,
            raw = recap,
            artistImageProvider = { artistName -> viewModel.getArtistProfileImage(artistName) },
            audioUriProvider = audioUriResolver,
            userHandleProvider = { "SPATIALFLOW" }
        )
    }
    val repository = remember(recap, timeRangeLabel, viewModel) {
        SpatialFlowListeningRepository(
            recapProvider = { recap },
            artistImageProvider = { artistName -> viewModel.getArtistProfileImage(artistName) },
            suspendArtistImageProvider = { artistName -> viewModel.fetchArtistProfileImage(artistName) },
            audioUriProvider = audioUriResolver,
            userHandleProvider = { "SPATIALFLOW" }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.run {
                setWindowAnimations(0)
                setDimAmount(0f)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                @Suppress("DEPRECATION")
                clearFlags(
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                        WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                )
                addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                @Suppress("DEPRECATION")
                statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= 28) {
                    attributes = attributes.also {
                        it.layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    isNavigationBarContrastEnforced = false
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    attributes = attributes.also { it.fitInsetsTypes = 0 }
                } else {
                    addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                }
                WindowCompat.setDecorFitsSystemWindows(this, false)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        MusicRecapScreen(
            repository = repository,
            year = year,
            initialData = initialData,
            playbackDataSourceFactory = audioService?.playbackDataSourceFactory,
            exitAnchors = exitAnchors,
            onCovered = onCovered,
            onReturned = onReturned,
            onCreatePlaylist = {
                val title = "Your $year Recap"
                viewModel.createRecapPlaylist(title, recap.topSongs) { ok ->
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage(
                        if (ok) "Saved \"$title\" playlist" else "Could not save playlist"
                    )
                }
            },
            onDismiss = onDismissRequest
        )
    }
}

private fun resolveRecapAudioUri(
    songId: String,
    localSongs: List<SongItem>,
    queueSongs: List<SongItem>
): String? {
    val trimmed = songId.trim()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase(Locale.ROOT)
    if (lower.startsWith("content://") ||
        lower.startsWith("file://") ||
        lower.startsWith("http://") ||
        lower.startsWith("https://") ||
        lower.startsWith("innertube://") ||
        lower.startsWith("deezer://") ||
        lower.startsWith("tidal-dash://") ||
        lower.startsWith("telegram://")
    ) {
        return trimmed
    }
    val localMatch = localSongs.firstOrNull { it.id.toString() == trimmed || it.videoId == trimmed }
    if (localMatch != null) {
        return if (!localMatch.videoId.isNullOrBlank() && localMatch.id <= 0L) {
            "innertube://${localMatch.videoId}"
        } else {
            localMatch.contentUri.toString()
        }
    }
    val queueMatch = queueSongs.firstOrNull { it.id.toString() == trimmed || it.videoId == trimmed }
    if (queueMatch != null) {
        return if (!queueMatch.videoId.isNullOrBlank()) {
            "innertube://${queueMatch.videoId}"
        } else {
            queueMatch.contentUri.toString()
        }
    }
    val numericId = trimmed.toLongOrNull()
    return if (numericId != null && numericId > 0L) {
        "content://media/external/audio/media/$numericId"
    } else {
        "innertube://$trimmed"
    }
}
