@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.SettingsRoute
import com.codetrio.spatialflow.ui.SettingsViewModel
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.player.SleepTimerBottomSheet
import com.codetrio.spatialflow.util.QualityModeSelector
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.launch
import com.codetrio.spatialflow.crossmix.CrossmixLength
import com.codetrio.spatialflow.crossmix.CrossmixMode
import com.codetrio.spatialflow.crossmix.CrossmixTempoMatch
import com.codetrio.spatialflow.crossmix.TransportEffect
import kotlin.math.roundToInt

@Composable
fun PlaybackScreen(
    navController: NavController,
    viewModel: SettingsViewModel,
    playerSharedViewModel: PlayerSharedViewModel
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            QualityModeSelector.init(context)
        }
    }

    SettingsScaffold(
        title = "Playback",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "header_quality", contentType = "header") {
                SettingsHeader("Audio Quality & Processing")
            }
            item(key = "group_quality", contentType = "group_quality") {
                SettingsGroupCard(listOf(
                    {
                        val losslessStreamPool by viewModel.losslessStreamPool.collectAsStateWithLifecycle()
                        LosslessSettingsRow(
                            losslessStreamPool = losslessStreamPool,
                            onClick = { navController.navigate(SettingsRoute.LosslessSettings.route) }
                        )
                    },
                    {
                        val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle()
                        AudioQualityRow(audioQuality) { viewModel.setAudioQuality(it) }
                    },
                    {
                        val forceOpus by viewModel.forceOpus.collectAsStateWithLifecycle()
                        ForceOpusRow(forceOpus) { viewModel.setForceOpus(it) }
                    },
                    {
                        val volumeNormalizationEnabled by viewModel.volumeNormalizationEnabled.collectAsStateWithLifecycle()
                        val targetLufs by viewModel.targetLufs.collectAsStateWithLifecycle()
                        VolumeNormalizationRow(
                            enabled = volumeNormalizationEnabled,
                            onToggle = { viewModel.setVolumeNormalizationEnabled(it) },
                            targetLufs = targetLufs,
                            onTargetLufsChange = { viewModel.setTargetLufs(it) }
                        )
                    }
                ))
            }

            item(key = "header_spatial", contentType = "header") {
                SettingsHeader("Spatial Audio & ${stringResource(R.string.transition_title)}")
            }
            item(key = "group_spatial", contentType = "group_spatial") {
                SettingsGroupCard(listOf(
                    { DolbyAtmosStatusRow() },
                    { DolbyAtmosToggleRow() },
                    {
                        val spatialAudioEnabled by playerSharedViewModel.isSpatialAudioEnabled.collectAsStateWithLifecycle()
                        val isDacConnected by com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.collectAsStateWithLifecycle()
                        val dacBitPerfect by viewModel.dacBitPerfect.collectAsStateWithLifecycle()
                        val dacDirectMode by viewModel.dacDirectMode.collectAsStateWithLifecycle()
                        val selectorBitPerfect by QualityModeSelector.dacBitPerfectFlow.collectAsStateWithLifecycle()
                        val isBitPerfect = isDacConnected && ((dacBitPerfect && dacDirectMode) || selectorBitPerfect)
                        SpatialAudioToggleRow(
                            enabled = spatialAudioEnabled,
                            onToggle = { playerSharedViewModel.setSpatialAudioEnabled(it) },
                            isBitPerfect = isBitPerfect
                        )
                    },
                    {
                        val transitionMode by viewModel.transitionMode.collectAsStateWithLifecycle()
                        val crossfadeDuration by viewModel.crossfadeDuration.collectAsStateWithLifecycle()
                        val crossmixStyle by viewModel.crossmixStyle.collectAsStateWithLifecycle()
                        val isDacConnected by com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.collectAsStateWithLifecycle()
                        val dacBitPerfect by viewModel.dacBitPerfect.collectAsStateWithLifecycle()
                        val dacDirectMode by viewModel.dacDirectMode.collectAsStateWithLifecycle()
                        val selectorBitPerfect by QualityModeSelector.dacBitPerfectFlow.collectAsStateWithLifecycle()
                        val isBitPerfect = isDacConnected && ((dacBitPerfect && dacDirectMode) || selectorBitPerfect)
                        TransitionSettingsRow(
                            transitionMode = transitionMode,
                            crossfadeDuration = crossfadeDuration,
                            crossmixStyle = crossmixStyle,
                            isBitPerfect = isBitPerfect,
                            onClick = { navController.navigate(SettingsRoute.CrossmixSettings.route) }
                        )
                    }
                ))
            }

            item(key = "header_behavior", contentType = "header") {
                SettingsHeader("Playback Behavior & Devices")
            }
            item(key = "group_behavior", contentType = "group_behavior") {
                SettingsGroupCard(listOf(
                    {
                        val autoplayEnabled by viewModel.autoplayEnabled.collectAsStateWithLifecycle()
                        AutoplayRow(autoplayEnabled) { viewModel.setAutoplayEnabled(it) }
                    },
                    {
                        val audioFocus by viewModel.audioFocus.collectAsStateWithLifecycle()
                        AudioFocusRow(audioFocus) { viewModel.setAudioFocus(it) }
                    },
                    {
                        val disconnectAction by viewModel.disconnectAction.collectAsStateWithLifecycle()
                        DisconnectActionRow(disconnectAction) { viewModel.setDisconnectAction(it) }
                    },
                    {
                        val resumeOnConnect by viewModel.resumeOnConnect.collectAsStateWithLifecycle()
                        ResumeOnConnectRow(resumeOnConnect) { viewModel.setResumeOnConnect(it) }
                    },
                    {
                        val sleepTimerEndTime by playerSharedViewModel.sleepTimerEndTime.collectAsStateWithLifecycle()
                        val sleepTimerMode by playerSharedViewModel.sleepTimerMode.collectAsStateWithLifecycle()
                        SleepTimerSection(
                            endTime = sleepTimerEndTime,
                            mode = sleepTimerMode,
                            onStart = { playerSharedViewModel.startCustomSleepTimer(it) },
                            onCancel = { playerSharedViewModel.cancelSleepTimer() },
                            onSetEndOfSong = { enable ->
                                if (enable) playerSharedViewModel.setSleepTimerMode(PlayerSharedViewModel.SleepTimerMode.END_OF_SONG)
                                else playerSharedViewModel.cancelSleepTimer()
                            },
                            onSetSleepTimerMode = { playerSharedViewModel.setSleepTimerMode(it) }
                        )
                    }
                ))
            }

            item(key = "header_lyrics", contentType = "header") {
                SettingsHeader("Lyrics")
            }
            item(key = "group_lyrics", contentType = "group_lyrics") {
                SettingsGroupCard(listOf(
                    { CollapsibleLyricsRomanizationRow() }
                ))
            }

            item(key = "header_network", contentType = "header") {
                SettingsHeader("Network & Connection")
            }
            item(key = "group_network", contentType = "group_network") {
                NetworkSectionGroup(navController = navController)
            }

            item(key = "header_reset", contentType = "header") {
                SettingsHeader("Reset & Maintenance")
            }
            item(key = "group_reset", contentType = "group_reset") {
                PlaybackResetGroup(
                    onResetAllPlaybackSettings = {
                        viewModel.resetAllPlaybackSettings()
                        SnackbarController.showMessage("Playback settings reset to defaults")
                    }
                )
            }
        }
    }
}

@Composable
private fun PlaybackResetGroup(
    onResetAllPlaybackSettings: () -> Unit
) {
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Reset Playback Settings?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This will restore all playback options (crossfade, auto-mix, audio quality, volume normalization, DAC flags, lossless priority pipeline) to default settings, clear all pinned song providers, flush stream caches, and reinitialize the audio engine.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirmDialog = false
                        onResetAllPlaybackSettings()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Reset Everything", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirmDialog = false },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Cancel")
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp)
        )
    }

    SettingsGroupCard(listOf(
        {
            ListItem(
                headlineContent = {
                    Text(
                        text = "Reset Playback Settings",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                },
                supportingContent = {
                    Text(
                        text = "Restore all streaming, audio focus, DAC, crossfade, and provider overrides to defaults and reset the playback engine.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showResetConfirmDialog = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    ))
}

@Composable
fun PlaybackScreen(
    navController: NavController,
    transitionMode: CrossmixMode = CrossmixMode.OFF,
    onTransitionModeChange: (CrossmixMode) -> Unit = {},
    crossfadeDuration: Float,
    onCrossfadeDurationChange: (Float) -> Unit,
    crossmixStyle: String = "auto",
    onCrossmixStyleChange: (String) -> Unit = {},
    crossmixLength: CrossmixLength = CrossmixLength.MEDIUM,
    onCrossmixLengthChange: (CrossmixLength) -> Unit = {},
    crossmixTempoMatch: CrossmixTempoMatch = CrossmixTempoMatch.OFF,
    onCrossmixTempoMatchChange: (CrossmixTempoMatch) -> Unit = {},
    crossmixAlwaysMix: Boolean = false,
    onCrossmixAlwaysMixChange: (Boolean) -> Unit = {},
    crossmixStunts: Boolean = false,
    onCrossmixStuntsChange: (Boolean) -> Unit = {},
    crossfadeGapless: Boolean = true,
    onCrossfadeGaplessChange: (Boolean) -> Unit = {},
    transportEffect: TransportEffect = TransportEffect.OFF,
    onTransportEffectChange: (TransportEffect) -> Unit = {},
    crossfadeEnabled: Boolean = false,
    onCrossfadeToggle: (Boolean) -> Unit = {},
    crossfadeMode: String = "auto",
    onCrossfadeModeChange: (String) -> Unit = {},
    autoMixEnabled: Boolean = false,
    onAutoMixToggle: (Boolean) -> Unit = {},
    audioFocus: Boolean,
    onAudioFocusToggle: (Boolean) -> Unit,
    disconnectAction: String,
    onDisconnectActionChange: (String) -> Unit,
    resumeOnConnect: Boolean,
    onResumeOnConnectChange: (Boolean) -> Unit,
    autoplayEnabled: Boolean,
    onAutoplayToggle: (Boolean) -> Unit,
    sleepTimerEndTime: Long,
    sleepTimerMode: PlayerSharedViewModel.SleepTimerMode,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onSetEndOfSong: (Boolean) -> Unit,
    onSetSleepTimerMode: ((PlayerSharedViewModel.SleepTimerMode) -> Unit)? = null,
    audioQuality: String,
    onAudioQualityChange: (String) -> Unit,
    forceOpus: Boolean,
    onForceOpusChange: (Boolean) -> Unit,
    losslessStreamPool: Boolean = true,
    onLosslessStreamPoolChange: (Boolean) -> Unit = {},
    losslessPriorityOrder: List<com.codetrio.spatialflow.data.sourcepool.LosslessProvider> = com.codetrio.spatialflow.data.sourcepool.LosslessProvider.DEFAULT_PRIORITY_ORDER,
    disabledLosslessProviders: Set<String> = emptySet(),
    onLosslessPriorityOrderChange: (List<com.codetrio.spatialflow.data.sourcepool.LosslessProvider>) -> Unit = {},
    onToggleLosslessProvider: (com.codetrio.spatialflow.data.sourcepool.LosslessProvider, Boolean) -> Unit = { _, _ -> },
    onResetLosslessPriorityOrder: () -> Unit = {},
    dacDirectMode: Boolean = true,
    onDacDirectModeChange: (Boolean) -> Unit = {},
    dacBitPerfect: Boolean = true,
    onDacBitPerfectChange: (Boolean) -> Unit = {},
    nativeSampleRate: Boolean = true,
    onNativeSampleRateChange: (Boolean) -> Unit = {},
    dacFixedVolume: Boolean = false,
    onDacFixedVolumeChange: (Boolean) -> Unit = {},
    dacBannerEnabled: Boolean = true,
    onDacBannerChange: (Boolean) -> Unit = {},
    volumeNormalizationEnabled: Boolean,
    onVolumeNormalizationChange: (Boolean) -> Unit,
    targetLufs: Float,
    onTargetLufsChange: (Float) -> Unit,
    spatialAudioEnabled: Boolean = false,
    onSpatialAudioToggle: (Boolean) -> Unit = {},
    onResetAllPlaybackSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            QualityModeSelector.init(context)
        }
    }
    val isDacConnected by com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.collectAsStateWithLifecycle()
    val selectorBitPerfect by QualityModeSelector.dacBitPerfectFlow.collectAsStateWithLifecycle()
    val isBitPerfect = isDacConnected && ((dacBitPerfect && dacDirectMode) || selectorBitPerfect)

    SettingsScaffold(
        title = "Playback",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "header_quality", contentType = "header") {
                SettingsHeader("Audio Quality & Processing")
            }
            item(key = "group_quality", contentType = "group_quality") {
                SettingsGroupCard(listOf(
                    {
                        LosslessSettingsRow(
                            losslessStreamPool = losslessStreamPool,
                            onClick = { navController.navigate(SettingsRoute.LosslessSettings.route) }
                        )
                    },
                    { AudioQualityRow(audioQuality, onAudioQualityChange) },
                    { ForceOpusRow(forceOpus, onForceOpusChange) },
                    { VolumeNormalizationRow(volumeNormalizationEnabled, onVolumeNormalizationChange, targetLufs, onTargetLufsChange) }
                ))
            }

            item(key = "header_spatial", contentType = "header") {
                SettingsHeader("Spatial Audio & ${stringResource(R.string.transition_title)}")
            }
            item(key = "group_spatial", contentType = "group_spatial") {
                SettingsGroupCard(listOf(
                    { DolbyAtmosStatusRow() },
                    { DolbyAtmosToggleRow() },
                    { SpatialAudioToggleRow(spatialAudioEnabled, onSpatialAudioToggle, isBitPerfect) },
                    {
                        TransitionSettingsRow(
                            transitionMode = transitionMode,
                            crossfadeDuration = crossfadeDuration,
                            crossmixStyle = crossmixStyle,
                            isBitPerfect = isBitPerfect,
                            onClick = { navController.navigate(SettingsRoute.CrossmixSettings.route) }
                        )
                    }
                ))
            }

            item(key = "header_behavior", contentType = "header") {
                SettingsHeader("Playback Behavior & Devices")
            }
            item(key = "group_behavior", contentType = "group_behavior") {
                SettingsGroupCard(listOf(
                    { AutoplayRow(autoplayEnabled, onAutoplayToggle) },
                    { AudioFocusRow(audioFocus, onAudioFocusToggle) },
                    { DisconnectActionRow(disconnectAction, onDisconnectActionChange) },
                    { ResumeOnConnectRow(resumeOnConnect, onResumeOnConnectChange) },
                    { SleepTimerSection(sleepTimerEndTime, sleepTimerMode, onStartSleepTimer, onCancelSleepTimer, onSetEndOfSong, onSetSleepTimerMode) }
                ))
            }

            item(key = "header_lyrics", contentType = "header") {
                SettingsHeader("Lyrics")
            }
            item(key = "group_lyrics", contentType = "group_lyrics") {
                SettingsGroupCard(listOf(
                    { CollapsibleLyricsRomanizationRow() }
                ))
            }

            item(key = "header_network", contentType = "header") {
                SettingsHeader("Network & Connection")
            }
            item(key = "group_network", contentType = "group_network") {
                NetworkSectionGroup(navController = navController)
            }

            item(key = "header_reset", contentType = "header") {
                SettingsHeader("Reset & Maintenance")
            }
            item(key = "group_reset", contentType = "group_reset") {
                PlaybackResetGroup(onResetAllPlaybackSettings = onResetAllPlaybackSettings)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AudioQualityRow(
    currentQuality: String,
    onQualityChange: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    data class QualityOption(
        val id: String,
        val title: String,
        val bitrate: String,
        val icon: androidx.compose.ui.graphics.vector.ImageVector
    )

    val options = remember {
        listOf(
            QualityOption("High", "High", "256 kbps", Icons.Rounded.HighQuality),
            QualityOption("Normal", "Normal", "160 kbps", Icons.Rounded.GraphicEq),
            QualityOption("Data Saver", "Data Saver", "64 kbps", Icons.Rounded.DataSaverOn)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = "Streaming Quality",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Select preferred streaming bitrate and audio fidelity",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(14.dp))

        val selectedOption = options.firstOrNull { it.id.equals(currentQuality, ignoreCase = true) } ?: options[0]

        ExpressiveConnectedButtonGroup(
            items = options,
            selectedItem = selectedOption,
            onItemSelected = { onQualityChange(it.id) },
            buttonHeight = 62.dp,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
        ) { option, checked ->
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = option.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = option.bitrate,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (checked) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VolumeNormalizationRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    targetLufs: Float,
    onTargetLufsChange: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val options = listOf(
        Triple("Quiet", -19f, "–19 LUFS"),
        Triple("Normal", -14f, "–14 LUFS"),
        Triple("Loud", -11f, "–11 LUFS")
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = {
                Text(
                    text = "Volume Normalization",
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            supportingContent = {
                Text(
                    text = "Automatically adjust playback volume so all songs sound equally loud.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingContent = {
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        AnimatedVisibility(visible = enabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "Target Loudness",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                val selectedOption = options.firstOrNull { it.second == targetLufs } ?: options[1]

                ExpressiveConnectedButtonGroup(
                    items = options,
                    selectedItem = selectedOption,
                    onItemSelected = { onTargetLufsChange(it.second) },
                    buttonHeight = 54.dp,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) { (label, _, subtitle), checked ->
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (checked) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            }
                        )
                    }
                }
            }
        }
    }
}



@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransitionAndAutoMixSection(
    transitionMode: CrossmixMode,
    onTransitionModeChange: (CrossmixMode) -> Unit,
    manualDuration: Float,
    onManualDurationChange: (Float) -> Unit,
    crossmixStyle: String,
    onCrossmixStyleChange: (String) -> Unit,
    crossmixLength: CrossmixLength,
    onCrossmixLengthChange: (CrossmixLength) -> Unit,
    crossmixTempoMatch: CrossmixTempoMatch,
    onCrossmixTempoMatchChange: (CrossmixTempoMatch) -> Unit,
    crossmixAlwaysMix: Boolean,
    onCrossmixAlwaysMixChange: (Boolean) -> Unit,
    crossmixStunts: Boolean,
    onCrossmixStuntsChange: (Boolean) -> Unit,
    crossfadeGapless: Boolean,
    onCrossfadeGaplessChange: (Boolean) -> Unit,
    transportEffect: TransportEffect,
    onTransportEffectChange: (TransportEffect) -> Unit,
    isBitPerfect: Boolean = false
) {
    // Replaced by CrossmixSettingsScreen; retained for binary compatibility
}

// Backwards-compatible adapter composables
@Composable
fun CrossfadeRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    duration: Float,
    onDurationChange: (Float) -> Unit,
    mode: String,
    onModeChange: (String) -> Unit,
    isBitPerfect: Boolean = false,
    autoMixEnabled: Boolean = false
) {
    // Retained for binary API compatibility
}

@Composable
fun AutoMixRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    performanceMode: String = "BALANCED",
    onPerformanceModeChange: (String) -> Unit = {},
    isBitPerfect: Boolean = false
) {
    // Retained for binary API compatibility
}

@Composable
fun SpatialAudioToggleRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    isBitPerfect: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val isAtmosActive by com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.isAtmosActive.collectAsStateWithLifecycle()

    ListItem(
        headlineContent = {
            Text(
                text = stringResource(R.string.spatial_audio_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            val subtitle = when {
                isBitPerfect -> "Unavailable in Bit-Perfect mode"
                isAtmosActive -> "Bypassed for multichannel Dolby Atmos"
                enabled -> "Active · 3D binaural soundstage & crossfeed"
                else -> stringResource(R.string.spatial_audio_subtitle)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isBitPerfect) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = "Spatial Audio",
                tint = if (enabled && !isBitPerfect && !isAtmosActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Switch(
                checked = enabled && !isBitPerfect,
                enabled = !isBitPerfect,
                onCheckedChange = { checked ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle(checked)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun AudioFocusRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    ListItem(
        onClick = { onToggle(!enabled) },
        content = {
            Column {
                Text(
                    text = stringResource(R.string.setting_audio_focus),
                    style = MaterialTheme.typography.bodyLarge
                )
                val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                AnimatedContent(
                    targetState = enabled,
                    transitionSpec = {
                        fadeIn(animationSpec = effectsSpec) togetherWith fadeOut(animationSpec = effectsSpec)
                    },
                    label = "audioFocusDesc"
                ) { isEnabled ->
                    Text(
                        text = if (isEnabled) {
                            "Stop or pause playback when another app plays audio"
                        } else {
                            "Do not stop or pause playback when another app plays audio"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        leadingContent = {
            Icon(
                painter = painterResource(R.drawable.ic_audio_focus),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = { Switch(checked = enabled, onCheckedChange = onToggle) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun AutoplayRow(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    ListItem(
        onClick = { onToggle(!enabled) },
        content = {
            Column {
                Text(
                    text = "Autoplay",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Similar songs will play next",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        leadingContent = {
            Icon(
                painter = painterResource(R.drawable.ic_queue_music),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = { Switch(checked = enabled, onCheckedChange = onToggle) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun SleepTimerSection(
    endTime: Long, 
    mode: PlayerSharedViewModel.SleepTimerMode,
    onStart: (Int) -> Unit, 
    onCancel: () -> Unit,
    onSetEndOfSong: (Boolean) -> Unit,
    onSetSleepTimerMode: ((PlayerSharedViewModel.SleepTimerMode) -> Unit)? = null
) {
    var showBottomSheet by remember { mutableStateOf(false) }

    Column {
        ListItem(
            onClick = { showBottomSheet = true },
            content = {
                Text(
                    text = stringResource(R.string.setting_sleep_timer),
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            supportingContent = {
                SleepTimerStatusText(endTime = endTime, mode = mode)
            },
            leadingContent = {
                Icon(
                    painter = painterResource(R.drawable.ic_timer),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            },
            trailingContent = {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        if (showBottomSheet) {
            SleepTimerBottomSheet(
                onDismissRequest = { showBottomSheet = false },
                sleepTimerEndTime = endTime,
                sleepTimerMode = mode,
                onStartTimer = { mins ->
                    onStart(mins)
                },
                onCancelTimer = {
                    onCancel()
                },
                onSetEndOfSong = { enable ->
                    onSetEndOfSong(enable)
                },
                onSetSleepTimerMode = onSetSleepTimerMode
            )
        }
    }
}



@Composable
private fun SleepTimerStatusText(
    endTime: Long,
    mode: PlayerSharedViewModel.SleepTimerMode
) {
    val text = when (mode) {
        PlayerSharedViewModel.SleepTimerMode.OFF -> stringResource(R.string.setting_sleep_timer_off)
        PlayerSharedViewModel.SleepTimerMode.END_OF_SONG -> "Stop at end of current song"
        PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE -> "Stop at end of queue"
        PlayerSharedViewModel.SleepTimerMode.CUSTOM -> {
            val remaining by produceState(
                initialValue = (endTime - System.currentTimeMillis()).coerceAtLeast(0L),
                key1 = endTime
            ) {
                value = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)
                while (value > 0L) {
                    delay(1000L)
                    value = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)
                }
            }
            if (remaining > 0) "${remaining / 60000} min remaining"
            else stringResource(R.string.setting_sleep_timer_off)
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
fun ForceOpusRow(
    forceOpus: Boolean,
    onForceOpusChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Force OPUS Stream",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BetaPill(
                    text = "Beta",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        },
        supportingContent = {
            Text(
                text = "Prioritize Opus for higher fidelity streaming",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.HighQuality,
                contentDescription = null,
                tint = if (forceOpus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Switch(
                checked = forceOpus,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onForceOpusChange(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun LosslessStreamRow(
    losslessStreamPool: Boolean,
    onLosslessStreamPoolChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Lossless Audio Streaming",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BetaPill(
                    text = "FLAC",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        },
        supportingContent = {
            Text(
                text = "Stream studio-quality Lossless FLAC via Source Pool with automatic YouTube fallback",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = if (losslessStreamPool) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Switch(
                checked = losslessStreamPool,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onLosslessStreamPoolChange(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun LosslessPriorityRow(
    priorityOrder: List<com.codetrio.spatialflow.data.sourcepool.LosslessProvider>,
    disabledProviders: Set<String>,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val activeList = priorityOrder.filter { !disabledProviders.contains(it.id) }
    val summaryText = if (activeList.isNotEmpty()) {
        activeList.joinToString(" ➔ ") { it.displayName }
    } else {
        "All disabled (fallback to YouTube native)"
    }

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        },
        headlineContent = {
            Text(
                text = "Lossless Provider Priority",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Configure priority order",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun SourcePoolStatusRow(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Text(
                text = "Source Pool",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Live sources, Qobuz, Tidal, Apple Music & Gateway",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                painter = painterResource(id = R.drawable.ic_archivetune),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DeezerAccountRow(onClick: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var accountState by remember { mutableStateOf(false to (null as String?)) }

    suspend fun reloadDeezerState() {
        val loaded = withContext(Dispatchers.IO) {
            QualityModeSelector.isDeezerLoggedIn(context) to QualityModeSelector.getDeezerAccountName(context)
        }
        accountState = loaded
    }

    LaunchedEffect(Unit) {
        reloadDeezerState()
    }

    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == QualityModeSelector.KEY_DEEZER_ARL || key == QualityModeSelector.KEY_DEEZER_ACCOUNT_NAME) {
                val loggedIn = !prefs.getString(QualityModeSelector.KEY_DEEZER_ARL, null).isNullOrBlank()
                val name = prefs.getString(QualityModeSelector.KEY_DEEZER_ACCOUNT_NAME, null)
                accountState = loggedIn to name
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val isLoggedIn = accountState.first
    val accountName = accountState.second

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Text(
                text = "Deezer FLAC",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            val displayName = accountName?.ifBlank { "User" } ?: "User"
            Text(
                text = if (isLoggedIn) "Connected as $displayName • HiFi FLAC" else "Sign in or enter ARL for lossless streaming",
                style = MaterialTheme.typography.bodyMedium,
                color = if (isLoggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = Color(0xFFA238FF).copy(alpha = 0.12f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_deezer),
                        contentDescription = "Deezer",
                        tint = Color(0xFFA238FF),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        trailingContent = {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun MuzoAccountRow(onClick: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        com.codetrio.spatialflow.data.muzo.MuzoAccountManager.ensureInitialized(context)
    }
    val isConfigured by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.isConfigured.collectAsStateWithLifecycle()
    val quotaLimit by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.quotaLimit.collectAsStateWithLifecycle()
    val quotaUsed by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.quotaUsed.collectAsStateWithLifecycle()
    val userAccount by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.userAccount.collectAsStateWithLifecycle()

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Text(
                text = "Muzo Data API",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            val username = userAccount?.username
            val supportingText = when {
                isConfigured && !username.isNullOrBlank() -> "Connected as $username • $quotaUsed/$quotaLimit req used • Lossless FLAC"
                isConfigured -> "Active Key • $quotaUsed/$quotaLimit req used • Lossless FLAC & Canvas"
                else -> "Get free key (100 req/day) or connect at data.kouzu.in"
            }
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_muzo),
                        contentDescription = "Muzo Data",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        trailingContent = {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun TidalAccountRow(onClick: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var accountState by remember { mutableStateOf(false to false) }

    LaunchedEffect(Unit) {
        accountState = withContext(Dispatchers.IO) {
            QualityModeSelector.isTidalLoggedIn(context) to QualityModeSelector.isTidalPremium(context)
        }
    }

    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == QualityModeSelector.KEY_TIDAL_ACCESS_TOKEN || key == QualityModeSelector.KEY_TIDAL_SUBSCRIPTION) {
                val loggedIn = !prefs.getString(QualityModeSelector.KEY_TIDAL_ACCESS_TOKEN, null).isNullOrBlank()
                val sub = prefs.getString(QualityModeSelector.KEY_TIDAL_SUBSCRIPTION, null)?.uppercase()
                val premium = sub == null || sub.contains("PREMIUM") || sub.contains("HIFI") || sub.contains("PLUS") || sub.contains("LOSSLESS")
                accountState = loggedIn to premium
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val isLoggedIn = accountState.first
    val isPremium = accountState.second

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Text(
                text = "Tidal Hi-Fi",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = if (isLoggedIn) "Connected • ${if (isPremium) "Hi-Res / HiFi" else "Standard"}" else "Sign in for direct user account streaming",
                style = MaterialTheme.typography.bodyMedium,
                color = if (isLoggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = Color(0xFF00E5FF).copy(alpha = 0.12f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_tidal),
                        contentDescription = "Tidal",
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        trailingContent = {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DacStatusRow(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val dacStats by com.codetrio.spatialflow.service.dac.UsbDacManager.liveDacStats.collectAsStateWithLifecycle()
    val runtimeState by com.codetrio.spatialflow.service.dac.UsbDacManager.runtimeState.collectAsStateWithLifecycle()

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dacStats.deviceName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (runtimeState.verifiedBitPerfect) {
                    BetaPill(
                        text = "BIT-PERFECT",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (dacStats.isUsbDac) {
                    BetaPill(
                        text = "USB DAC",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        },
        supportingContent = {
            Text(
                text = if (dacStats.isUsbDac) {
                    runtimeState.liveStatusDisplay
                } else {
                    "No USB DAC connected. Tap to inspect audio routing."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (runtimeState.verifiedBitPerfect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingContent = {
            Icon(
                imageVector = if (dacStats.isUsbDac) Icons.Rounded.Usb else Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = if (dacStats.isUsbDac) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DacDirectModeRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        headlineContent = {
            Text(
                text = "Direct USB DAC Routing",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Explicitly binds audio playback to connected USB DAC hardware",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DacBitPerfectRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Bit-Perfect Output",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BetaPill(
                    text = "USB DAC Only",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        supportingContent = {
            Text(
                text = "Bypasses Android AudioFlinger mixer, resampler, and software DSP for USB DACs. Automatically disabled on wireless (Bluetooth) devices.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DacNativeSampleRateRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        modifier = Modifier.padding(start = 16.dp),
        headlineContent = {
            Text(
                text = "Native Sample Rate",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Matches DAC hardware clock directly to track resolution (44.1k, 48k, 96k, 192k) with zero framework resampling.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DacFixedVolumeRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    var showConfirmDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = {
                Text(
                    text = "Fixed Line-Out",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Fixed Line-Out sets system media volume to maximum while a USB DAC is connected. Connect this only to a headphone amplifier or powered speakers with volume control. Continue?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }, shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        onToggle(true)
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Enable")
                }
            }
        )
    }

    ListItem(
        headlineContent = {
            Text(
                text = "Hardware Volume Lock (0 dBFS)",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Locks digital stream at 100% to preserve full 24-bit dynamic range without software attenuation",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = { isChecked ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isChecked) {
                        showConfirmDialog = true
                    } else {
                        onToggle(false)
                    }
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DacBannerRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    ListItem(
        headlineContent = {
            Text(
                text = "DAC Connection Banner",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Displays an expressive floating spring-animated status pill when an external DAC is connected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun RomanizeJapaneseRow() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("lyrics_romanize_japanese", true)) }
    val packState by com.codetrio.spatialflow.data.lyrics.JapaneseLanguagePackManager.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    ListItem(
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        headlineContent = {
            Text(
                text = "Romanize Japanese",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Show Romaji pronunciation subtitles for Japanese Kana and Kanji",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                when (val st = packState) {
                    is com.codetrio.spatialflow.data.lyrics.JapaneseLanguagePackState.Downloading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.LinearWavyProgressIndicator(
                                progress = { st.progressPercent / 100f },
                                modifier = Modifier.weight(1f).height(6.dp)
                            )
                            Text(
                                text = "${st.progressPercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    is com.codetrio.spatialflow.data.lyrics.JapaneseLanguagePackState.Failed -> {
                        Text(
                            text = "Dictionary error: ${st.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> Unit
                }
            }
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = { isChecked ->
                    enabled = isChecked
                    prefs.edit().putBoolean("lyrics_romanize_japanese", isChecked).apply()
                    if (isChecked && packState is com.codetrio.spatialflow.data.lyrics.JapaneseLanguagePackState.NotInstalled) {
                        scope.launch {
                            com.codetrio.spatialflow.data.lyrics.JapaneseLanguagePackManager.install()
                        }
                    }
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun RomanizeKoreanRow() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("lyrics_romanize_korean", true)) }

    ListItem(
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        headlineContent = {
            Text(
                text = "Romanize Korean",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Show Revised Romanization (Romaja) subtitles for Korean Hangul",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean("lyrics_romanize_korean", it).apply()
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun RomanizeChineseRow() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("lyrics_romanize_chinese", true)) }

    ListItem(
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        headlineContent = {
            Text(
                text = "Romanize Chinese",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Show Pinyin phonetic subtitles for Chinese Hanzi characters",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean("lyrics_romanize_chinese", it).apply()
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun RomanizeHindiRow() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("lyrics_romanize_hindi", true)) }

    ListItem(
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        headlineContent = {
            Text(
                text = "Romanize Hindi",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Show Latin phonetic subtitles for Hindi Devanagari text",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean("lyrics_romanize_hindi", it).apply()
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun RomanizeOtherLanguagesRow() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("lyrics_romanize_other", true)) }

    ListItem(
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        headlineContent = {
            Text(
                text = "Romanize Other Languages",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = "Show Latin subtitles for Cyrillic, Greek, Arabic, Thai, Hebrew, and other scripts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean("lyrics_romanize_other", it).apply()
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DolbyAtmosToggleRow() {
    val haptic = LocalHapticFeedback.current
    val isEnabled by com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.isAtmosEnabledByUser.collectAsStateWithLifecycle()
    val diag by com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.liveDiagnostics.collectAsStateWithLifecycle()

    ListItem(
        headlineContent = {
            Text(
                text = "Dolby Atmos Playback",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = if (isEnabled) {
                    if (diag.capability == com.codetrio.spatialflow.audio.dolby.DolbyAtmosCapability.FULLY_SUPPORTED) {
                        "Active"
                    } else {
                        "Enabled"
                    }
                } else {
                    "Disabled"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                painter = painterResource(id = R.drawable.ic_dolby),
                contentDescription = "Dolby Atmos",
                tint = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Switch(
                checked = isEnabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.setAtmosEnabled(it)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun DolbyAtmosStatusRow() {
    val diag by com.codetrio.spatialflow.audio.dolby.DolbyAtmosManager.liveDiagnostics.collectAsStateWithLifecycle()
    var isExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                isExpanded = !isExpanded
            }
            .padding(vertical = 4.dp)
    ) {
        ListItem(
            headlineContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Spatializer & Decoders",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    when (diag.capability) {
                        com.codetrio.spatialflow.audio.dolby.DolbyAtmosCapability.FULLY_SUPPORTED -> {
                            BetaPill(
                                text = "READY",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        com.codetrio.spatialflow.audio.dolby.DolbyAtmosCapability.DECODER_SUPPORTED -> {
                            BetaPill(
                                text = "DECODER ONLY",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        com.codetrio.spatialflow.audio.dolby.DolbyAtmosCapability.SPATIALIZER_SUPPORTED -> {
                            BetaPill(
                                text = "ROUTE LIMITED",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        com.codetrio.spatialflow.audio.dolby.DolbyAtmosCapability.DISABLED -> {
                            BetaPill(
                                text = "DISABLED",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        com.codetrio.spatialflow.audio.dolby.DolbyAtmosCapability.UNSUPPORTED -> {
                            BetaPill(
                                text = "UNSUPPORTED",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            },
            supportingContent = {
                Text(
                    text = "Route: ${diag.displayRouteSummary}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingContent = {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            },
            trailingContent = {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse" else "Expand details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RealtimeTelemetryItem("Output Device", diag.activeOutputDeviceName)
                RealtimeTelemetryItem("Route Sink Type", diag.activeOutputDeviceType)
                RealtimeTelemetryItem("E-AC-3 JOC Decoder", if (diag.hasEac3JocDecoder) "Supported (Hardware/OEM)" else "Unavailable")
                RealtimeTelemetryItem("AC-4 Decoder", if (diag.hasAc4Decoder) "Supported" else "Unavailable")
                RealtimeTelemetryItem("Android Spatializer API", if (diag.isSpatializerAvailable) "Available (Android 12L+)" else "Unavailable")
                RealtimeTelemetryItem("Spatializer Enabled", if (diag.isSpatializerEnabled) "Yes" else "No")
                RealtimeTelemetryItem("Route Spatialization", if (diag.canCurrentRouteSpatialize) "Supported & Verified" else "Incompatible / Stereo Only")
            }
        }
    }
}

@Composable
private fun RealtimeTelemetryItem(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CollapsibleLyricsRomanizationRow() {
    var expanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = {
                Text(
                    text = "Lyrics Romanization",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            supportingContent = {
                Text(
                    text = "Transliterate Japanese, Korean, Chinese, Hindi & more",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingContent = {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingContent = {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expanded = !expanded
                },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                RomanizeJapaneseRow()
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                RomanizeKoreanRow()
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                RomanizeChineseRow()
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                RomanizeHindiRow()
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                RomanizeOtherLanguagesRow()
            }
        }
    }
}

@Composable
private fun NetworkSectionGroup(navController: NavController) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var fastFallbackEnabled by remember { mutableStateOf(true) }
    var preWarmEnabled by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var stats by remember { mutableStateOf(Triple(0, 0, 0L)) }

    LaunchedEffect(Unit) {
        val (ff, pw) = withContext(Dispatchers.IO) {
            com.codetrio.spatialflow.data.network.NetworkHub.isFastFallbackDnsEnabled(context) to
                com.codetrio.spatialflow.data.network.NetworkHub.isPreWarmEnabled(context)
        }
        fastFallbackEnabled = ff
        preWarmEnabled = pw
    }

    LaunchedEffect(lifecycleOwner, refreshTick) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val next = withContext(Dispatchers.IO) {
                    val poolConns = com.codetrio.spatialflow.data.network.NetworkHub.activeConnectionCount()
                    val dnsEntries = com.codetrio.spatialflow.data.network.FastFallbackDns.cachedEntryCount()
                    val cacheBytes = com.codetrio.spatialflow.data.network.NetworkHub.getHttpCacheSizeBytes()
                    Triple(poolConns, dnsEntries, cacheBytes)
                }
                if (next != stats) {
                    stats = next
                }
                delay(10_000L)
            }
        }
    }

    val cacheMbText = remember(stats.third) {
        val kb = stats.third / 1024.0
        if (kb < 1024.0) "${kb.roundToInt()} KB"
        else String.format(java.util.Locale.US, "%.1f MB", kb / 1024.0)
    }

    SettingsGroupCard(listOf(
        {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Unified Network Engine",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "HTTP/2 + Happy Eyeballs • ${stats.first} pooled sockets • ${stats.second} cached DNS hosts • $cacheMbText API cache",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        {
            ListItem(
                headlineContent = {
                    Text(
                        text = "FastFallback DNS & DoH",
                        style = MaterialTheme.typography.bodyLarge
                    )
                },
                supportingContent = {
                    Text(
                        text = "IPv4-first resolution, stale-while-revalidate cache, and Cloudflare/Google DoH fallback.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Switch(
                        checked = fastFallbackEnabled,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fastFallbackEnabled = enabled
                            com.codetrio.spatialflow.data.network.NetworkHub.setFastFallbackDnsEnabled(context, enabled)
                            refreshTick++
                        }
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        },
        {
            ListItem(
                headlineContent = {
                    Text(
                        text = "Startup Connection Pre-Warming",
                        style = MaterialTheme.typography.bodyLarge
                    )
                },
                supportingContent = {
                    Text(
                        text = "Pre-resolve hot hosts, warm HTTP/2 sockets, and prime InnerTubeX in background.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Switch(
                        checked = preWarmEnabled,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            preWarmEnabled = enabled
                            com.codetrio.spatialflow.data.network.NetworkHub.setPreWarmEnabled(context, enabled)
                        }
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        },
        {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        com.codetrio.spatialflow.data.network.NetworkHub.preWarmHotHosts(force = true)
                        com.codetrio.spatialflow.data.innertube.InnerTubeBase.warm(0L)
                        statusMessage = "Warming sockets & InnerTubeX..."
                        scope.launch {
                            delay(1500L)
                            refreshTick++
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Warm Now", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        com.codetrio.spatialflow.data.network.FastFallbackDns.clearCache()
                        com.codetrio.spatialflow.data.network.NetworkHub.clearHttpCache()
                        statusMessage = "Cleared DNS & HTTP cache"
                        refreshTick++
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear Cache", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        {
            ListItem(
                headlineContent = {
                    Text(
                        text = "Check Provider Status",
                        style = MaterialTheme.typography.bodyLarge
                    )
                },
                supportingContent = {
                    Text(
                        text = "Test live reachability and latency across streaming & lossless backends.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        navController.navigate(SettingsRoute.CheckProviders.route)
                    },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    ))
}



