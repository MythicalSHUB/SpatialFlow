@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class
)

package com.codetrio.spatialflow.ui.player

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.media.MediaRouter
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.service.cast.CastConnectionStatus
import com.codetrio.spatialflow.service.cast.CastDeviceRoute
import com.codetrio.spatialflow.service.cast.CastDeviceType
import com.codetrio.spatialflow.service.cast.CastLiveState
import com.codetrio.spatialflow.service.cast.CastManager
import com.codetrio.spatialflow.ui.components.SegmentedGroup
import com.codetrio.spatialflow.ui.components.SegmentedRow
import com.codetrio.spatialflow.ui.settings.BetaPill
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel

/**
 * Compact Material 3 Expressive Google Cast Bottom Sheet exposing essential controls only:
 * Cast playback (Previous / Play-Pause / Next), Shuffle, Repeat, Cast Volume/Mute, and Targets.
 */
@AndroidxOptIn(UnstableApi::class)
@Composable
fun CastBottomSheet(
    currentSong: SongItem?,
    viewModel: PlayerSharedViewModel?,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val castState by CastManager.liveState.collectAsStateWithLifecycle()

    val isPlayingVm by (viewModel?.isPlaying?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) })
    val isShuffleEnabled by (viewModel?.isShuffleEnabled?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) })
    val repeatMode by (viewModel?.repeatMode?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(PlayerSharedViewModel.REPEAT_OFF) })

    // Run active MediaRouter discovery only while this sheet is visible
    DisposableEffect(context) {
        CastManager.startDiscovery(context)
        onDispose {
            CastManager.stopDiscovery(context)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val sizeSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Compact Header
            CompactCastHeader(
                castState = castState,
                currentSong = currentSong,
                onDisconnect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    CastManager.disconnectCast(context, stopReceiverApp = castState.stopReceiverOnDisconnect)
                },
                onRescan = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    CastManager.refreshRoutes()
                }
            )

            // 2. Concise Notice Banner (only when GMS unavailable, Wi-Fi off, or track is uncastable)
            if (!castState.isCastFrameworkAvailable && !castState.castUnavailableReason.isNullOrBlank()) {
                CompactCastNoticeBanner(
                    icon = Icons.Rounded.Info,
                    message = castState.castUnavailableReason!!,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            } else if (!castState.isWifiConnected) {
                CompactCastNoticeBanner(
                    icon = Icons.Rounded.WifiOff,
                    message = "Connect to Wi-Fi to discover Cast devices.",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            } else if (castState.isConnected && (!castState.isCurrentTrackCastable || !castState.castWarningMessage.isNullOrBlank())) {
                CompactCastNoticeBanner(
                    icon = Icons.Rounded.Info,
                    message = castState.castWarningMessage
                        ?: "Offline or encrypted tracks require an HTTPS stream to cast.",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            // 3. Essential Cast Playback, Volume, Shuffle & Repeat Deck (Visible when Casting)
            AnimatedVisibility(
                visible = castState.isConnected,
                enter = fadeIn(effectsSpec) + expandVertically(sizeSpec),
                exit = fadeOut(effectsSpec) + shrinkVertically(sizeSpec)
            ) {
                CompactCastControlsDeck(
                    castState = castState,
                    isPlaying = castState.isPlayingRemote || isPlayingVm,
                    isShuffleEnabled = isShuffleEnabled,
                    repeatMode = repeatMode,
                    onPrevious = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel?.playPreviousSong()
                    },
                    onPlayPause = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (castState.isPlayingRemote || isPlayingVm) {
                            viewModel?.pauseAudio()
                        } else {
                            viewModel?.playAudio()
                        }
                    },
                    onNext = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel?.playNextSong(force = true, fromUser = true)
                    },
                    onToggleShuffle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel?.toggleShuffle()
                    },
                    onToggleRepeat = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel?.toggleLoopMode()
                    },
                    onVolumeChange = { vol -> CastManager.setCastVolume(vol) },
                    onMuteToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        CastManager.setCastMuted(!castState.isMuted)
                    }
                )
            }

            // 4. Compact Targets List
            SegmentedGroup(title = "Targets") {
                item {
                    val isLocalSelected = !castState.isConnected && !castState.isConnecting
                    SegmentedRow(
                        minHeight = 54.dp,
                        contentPadding = 14.dp,
                        title = {
                            Text(
                                text = "This Phone",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = if (castState.isConnected) {
                                    "Tap to switch back to ${castState.localPhoneOutputLabel}"
                                } else {
                                    castState.localPhoneOutputLabel
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                tint = if (isLocalSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        },
                        trailingContent = {
                            if (isLocalSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Active output",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        containerColor = if (isLocalSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        onClick = {
                            if (!isLocalSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CastManager.disconnectCast(context, stopReceiverApp = castState.stopReceiverOnDisconnect)
                            }
                        }
                    )
                }

                castState.routes.forEach { route ->
                    item {
                        CompactCastRouteRow(
                            route = route,
                            onSelect = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CastManager.selectRoute(context, route.routeId)
                            }
                        )
                    }
                }

                if (castState.isCastFrameworkAvailable && castState.routes.isEmpty()) {
                    item {
                        SegmentedRow(
                            minHeight = 52.dp,
                            contentPadding = 14.dp,
                            title = {
                                Text(
                                    text = if (castState.isScanning) {
                                        "Searching for Cast devices..."
                                    } else {
                                        "No Cast devices found"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                if (castState.isScanning) {
                                    LoadingIndicator(modifier = Modifier.size(20.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Cast,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingContent = {
                                if (!castState.isScanning) {
                                    TextButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            CastManager.startDiscovery(context)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                        shapes = ExpressiveButtonTokens.shapes()
                                    ) {
                                        Text("Scan")
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactCastHeader(
    castState: CastLiveState,
    currentSong: SongItem?,
    onDisconnect: () -> Unit,
    onRescan: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (castState.isConnected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (castState.isConnecting || (!castState.isConnected && castState.isScanning && castState.routes.isEmpty())) {
                LoadingIndicator(
                    modifier = Modifier.size(22.dp),
                    color = if (castState.isConnected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = if (castState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                    contentDescription = null,
                    tint = if (castState.isConnected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when (castState.connectionStatus) {
                    CastConnectionStatus.CONNECTED -> castState.connectedDeviceName ?: "Cast Connected"
                    CastConnectionStatus.CONNECTING -> "Connecting to ${castState.connectedDeviceName ?: "Cast"}..."
                    CastConnectionStatus.UNAVAILABLE -> "Cast Unavailable"
                    CastConnectionStatus.DISCONNECTED -> "Google Cast"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val subtitle = when (castState.connectionStatus) {
                CastConnectionStatus.CONNECTED -> {
                    castState.remoteTitle ?: currentSong?.title ?: "Casting audio"
                }
                CastConnectionStatus.CONNECTING -> "Switching audio output..."
                CastConnectionStatus.UNAVAILABLE -> "Local playback active"
                CastConnectionStatus.DISCONNECTED -> {
                    val count = castState.routes.size
                    when {
                        count > 0 -> "$count ${if (count == 1) "target" else "targets"} available"
                        castState.isScanning -> "Searching Wi-Fi..."
                        else -> "Select a target below"
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (castState.isConnected || castState.isConnecting) {
            FilledTonalButton(
                onClick = onDisconnect,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.minimumInteractiveComponentSize(),
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text(
                    text = "Stop",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (castState.isCastFrameworkAvailable) {
            IconButton(
                onClick = onRescan,
                modifier = Modifier.minimumInteractiveComponentSize(),
                shapes = ExpressiveButtonTokens.iconShapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Rescan Cast devices",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CompactCastNoticeBanner(
    icon: ImageVector,
    message: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactCastControlsDeck(
    castState: CastLiveState,
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onVolumeChange: (Double) -> Unit,
    onMuteToggle: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (castState.isBuffering) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Cast Volume + Mute Row
            var isDraggingVolume by remember { mutableStateOf(false) }
            var sliderVolume by remember(castState.volume) {
                mutableFloatStateOf(castState.volume.toFloat())
            }
            val displayVol = if (isDraggingVolume) sliderVolume else castState.volume.toFloat()

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onMuteToggle,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(
                        imageVector = if (castState.isMuted || displayVol <= 0.01f) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = if (castState.isMuted) "Unmute Cast device" else "Mute Cast device",
                        tint = if (castState.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }

                Slider(
                    value = if (castState.isMuted) 0f else displayVol,
                    onValueChange = { v ->
                        isDraggingVolume = true
                        sliderVolume = v
                    },
                    onValueChangeFinished = {
                        isDraggingVolume = false
                        if (castState.isMuted && sliderVolume > 0.01f) {
                            onMuteToggle()
                        }
                        onVolumeChange(sliderVolume.toDouble())
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )

                Text(
                    text = if (castState.isMuted) "Muted" else "${(displayVol * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (castState.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .widthIn(min = 42.dp)
                        .padding(end = 6.dp)
                )
            }

            // Single Essential Transport Row: Shuffle, Previous, Play/Pause, Next, Repeat
            val repeatActive = repeatMode != PlayerSharedViewModel.REPEAT_OFF
            val repeatIcon = if (repeatMode == PlayerSharedViewModel.REPEAT_ONE) {
                Icons.Rounded.RepeatOne
            } else {
                Icons.Rounded.Repeat
            }
            val repeatDescription = when (repeatMode) {
                PlayerSharedViewModel.REPEAT_ONE -> "Repeat one active, tap to turn off"
                PlayerSharedViewModel.REPEAT_ALL -> "Repeat all active, tap for repeat one"
                else -> "Repeat off, tap for repeat all"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onToggleShuffle,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isShuffleEnabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (isShuffleEnabled) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = if (isShuffleEnabled) "Shuffle on, tap to turn off" else "Shuffle off, tap to turn on",
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onPrevious,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous track")
                }

                FilledIconButton(
                    onClick = onPlayPause,
                    modifier = Modifier
                        .size(50.dp)
                        .minimumInteractiveComponentSize(),
                    shapes = ExpressiveButtonTokens.iconShapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause Cast playback" else "Resume Cast playback",
                        modifier = Modifier.size(26.dp)
                    )
                }

                IconButton(
                    onClick = onNext,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
                }

                FilledTonalIconButton(
                    onClick = onToggleRepeat,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (repeatActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (repeatActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ),
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = repeatDescription,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactCastRouteRow(
    route: CastDeviceRoute,
    onSelect: () -> Unit
) {
    val icon = when (route.deviceType) {
        CastDeviceType.TV -> Icons.Rounded.Tv
        CastDeviceType.GROUP -> Icons.Rounded.SpeakerGroup
        CastDeviceType.RECEIVER -> Icons.Rounded.Router
        CastDeviceType.PHONE -> Icons.Rounded.PhoneAndroid
        CastDeviceType.SPEAKER -> Icons.Rounded.Speaker
    }
    val isConnecting = route.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING
    val subtitleText = when {
        route.isSelected -> "Connected"
        isConnecting -> "Connecting..."
        !route.modelName.isNullOrBlank() -> route.modelName
        route.description.isNotBlank() -> route.description
        else -> null
    }

    SegmentedRow(
        minHeight = 54.dp,
        contentPadding = 14.dp,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = route.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (route.isGroup) {
                    BetaPill(
                        text = "GROUP",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        },
        subtitle = subtitleText?.let { text ->
            {
                Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (route.isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        },
        trailingContent = {
            when {
                isConnecting -> LoadingIndicator(modifier = Modifier.size(22.dp))
                route.isSelected -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Connected",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        containerColor = if (route.isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        onClick = onSelect
    )
}
