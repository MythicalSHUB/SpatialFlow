@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.codetrio.spatialflow.ui.effects

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.audio.dsp.EqualizerDefaults
import com.codetrio.spatialflow.service.dac.HardwareDacStats
import com.codetrio.spatialflow.service.dac.UsbDacManager
import com.codetrio.spatialflow.ui.theme.SpatialFlowTheme
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Locale

/**
 * SpatialFlow Material 3 Expressive Effects Hub (`"effects"`).
 * Uses the same collapsing LargeTopAppBar as Settings and Segmented Connected Lists
 * with native Material 3 icons.
 */
@Composable
fun EffectsHubRoute(
    viewModel: PlayerSharedViewModel,
    onNavigateToRoute: (String) -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val state by viewModel.effectsState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isEffectsLockedByBitPerfect.collectAsStateWithLifecycle()
    val dacStats by UsbDacManager.liveDacStats.collectAsStateWithLifecycle()

    // Ensure master DSP cannot remain stuck off after removing the Hub master switch
    LaunchedEffect(state.masterEnabled) {
        if (!state.masterEnabled) {
            viewModel.setMasterEffectsEnabled(true)
        }
    }

    EffectsHubScreen(
        state = state,
        isLockedByBitPerfect = isLocked,
        dacStats = dacStats,
        onNavigateToRoute = onNavigateToRoute,
        onOpenAudioSettings = onOpenAudioSettings
    )
}

@Composable
fun EffectsHubScreen(
    state: EffectsSettingsState,
    isLockedByBitPerfect: Boolean,
    dacStats: HardwareDacStats = HardwareDacStats(),
    onNavigateToRoute: (String) -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val eqActive = state.isEqualizerEnabled || state.isAutoEqEnabled
    val eqSubtitle = when {
        isLockedByBitPerfect -> "Locked"
        !eqActive -> "Off"
        state.isAutoEqEnabled && state.autoEqProfileName.isNotBlank() ->
            "${state.eqMode.label} • AutoEQ"
        else -> "${state.eqMode.label} • ${presetLabel(state)}"
    }

    val enhancerLabels = buildList {
        if (state.isDeepBassEnabled) add("Deep Bass")
        if (state.isWarmEnabled) add("Warm")
        if (state.isBrightEnabled) add("Bright")
        if (state.isClearAudioEnabled) add("Clear")
        if (state.isLoudnessEnabled) add("Loudness")
    }
    val fxActive = enhancerLabels.isNotEmpty()
    val fxSubtitle = when {
        isLockedByBitPerfect -> "Locked"
        !fxActive -> "Off"
        enhancerLabels.size == 1 -> enhancerLabels.first()
        else -> "${enhancerLabels.size} on • ${enhancerLabels.first()}"
    }

    val spatialLabels = buildList {
        if (state.isSpatialAudioEnabled) add("3D")
        if (state.isCrossfeedEnabled) add("Crossfeed")
        if (state.is8DEnabled) add("8D")
        if (state.isReverbEnabled) add("Reverb")
    }
    val spatialSummary = if (spatialLabels.isNotEmpty()) spatialLabels.joinToString(" • ") else "Off"

    val dynamicsLabels = buildList {
        if (state.isCompressorEnabled) add("Compressor")
        if (state.isSmartVolumeEnabled) add("Smart Volume")
        if (state.replayGainMode.name != "OFF") add("ReplayGain ${state.replayGainMode.label}")
    }
    val dynamicsSummary = if (dynamicsLabels.isNotEmpty()) dynamicsLabels.joinToString(" • ") else "Off"

    val playbackLabels = buildList {
        if (state.isBalanceEnabled) add(if (state.balancePosition < 0f) "L ${(-state.balancePosition).toInt()}" else "R ${state.balancePosition.toInt()}")
        if (state.isSpeedEnabled) add(String.format(Locale.US, "%.2f×", state.playbackSpeed))
    }
    val playbackSummary = if (playbackLabels.isNotEmpty()) playbackLabels.joinToString(" • ") else "Off"

    val audioPassIcon = when {
        dacStats.isUsbDac -> Icons.Rounded.Usb
        dacStats.isBluetooth -> Icons.Rounded.BluetoothAudio
        else -> Icons.Rounded.Speaker
    }
    val audioPassSummary = when {
        dacStats.isUsbDac -> {
            val rate = dacStats.activeSampleRate ?: "USB"
            if (isLockedByBitPerfect) "USB DAC • $rate • Bit-Perfect" else "USB DAC • $rate"
        }
        dacStats.isBluetooth -> {
            val codec = dacStats.bluetoothCodec?.uppercase(Locale.US)
            if (!codec.isNullOrBlank()) "Bluetooth • $codec" else "Bluetooth"
        }
        else -> dacStats.deviceName
    }

    EffectsBitPerfectLockScaffold(
        title = "Effects",
        isLockedByBitPerfect = isLockedByBitPerfect,
        onOpenAudioSettings = onOpenAudioSettings
    ) { innerPadding, interactionEnabled ->
        val scrollState = rememberScrollState()

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 600.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = innerPadding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Primary Segmented Connected Hero Pair: Equalizer + Sound Enhancers
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(EffectsSegmentedGap)
                    ) {
                        EffectsHeroCard(
                            icon = Icons.Rounded.Equalizer,
                            title = "Equalizer",
                            subtitle = eqSubtitle,
                            active = eqActive && !isLockedByBitPerfect,
                            enabled = interactionEnabled,
                            shape = effectsHorizontalSegmentedShape(0, 2),
                            onClick = { onNavigateToRoute(EffectsRoutes.EQUALIZER) },
                            modifier = Modifier.weight(1f)
                        )
                        EffectsHeroCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Sound Enhancers",
                            subtitle = fxSubtitle,
                            active = fxActive && !isLockedByBitPerfect,
                            enabled = interactionEnabled,
                            shape = effectsHorizontalSegmentedShape(1, 2),
                            onClick = { onNavigateToRoute(EffectsRoutes.ENHANCERS) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(EffectsSegmentedGap)
                    ) {
                        EffectsHeroCard(
                            icon = Icons.Rounded.Equalizer,
                            title = "Equalizer",
                            subtitle = eqSubtitle,
                            active = eqActive && !isLockedByBitPerfect,
                            enabled = interactionEnabled,
                            shape = effectsSegmentedShape(0, 2),
                            onClick = { onNavigateToRoute(EffectsRoutes.EQUALIZER) }
                        )
                        EffectsHeroCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Sound Enhancers",
                            subtitle = fxSubtitle,
                            active = fxActive && !isLockedByBitPerfect,
                            enabled = interactionEnabled,
                            shape = effectsSegmentedShape(1, 2),
                            onClick = { onNavigateToRoute(EffectsRoutes.ENHANCERS) }
                        )
                    }
                }

                // Connected Segmented List: Spatial, Dynamics, Balance & Speed, Audio Output
                val rowCount = 4
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(EffectsSegmentedGap)
                ) {
                    EffectsConnectedListItem(
                        icon = Icons.Rounded.Headphones,
                        title = "Spatial & Headphones",
                        subtitle = spatialSummary,
                        active = spatialLabels.isNotEmpty() && !isLockedByBitPerfect,
                        enabled = interactionEnabled,
                        shape = effectsSegmentedShape(0, rowCount),
                        onClick = { onNavigateToRoute(EffectsRoutes.SPATIAL) }
                    )
                    EffectsConnectedListItem(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Dynamics & Volume",
                        subtitle = dynamicsSummary,
                        active = dynamicsLabels.isNotEmpty() && !isLockedByBitPerfect,
                        enabled = interactionEnabled,
                        shape = effectsSegmentedShape(1, rowCount),
                        onClick = { onNavigateToRoute(EffectsRoutes.DYNAMICS) }
                    )
                    EffectsConnectedListItem(
                        icon = Icons.Rounded.Tune,
                        title = "Balance & Speed",
                        subtitle = playbackSummary,
                        active = playbackLabels.isNotEmpty() && !isLockedByBitPerfect,
                        enabled = interactionEnabled,
                        shape = effectsSegmentedShape(2, rowCount),
                        onClick = { onNavigateToRoute(EffectsRoutes.PLAYBACK) }
                    )
                    EffectsConnectedListItem(
                        icon = audioPassIcon,
                        title = "Audio Output",
                        subtitle = audioPassSummary,
                        active = dacStats.isUsbDac || dacStats.isBluetooth,
                        enabled = interactionEnabled,
                        shape = effectsSegmentedShape(3, rowCount),
                        onClick = onOpenAudioSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun EffectsHeroCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    enabled: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (active) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val dotColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val iconTint = if (active) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(126.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "$title, $subtitle. Tap to open."
                stateDescription = if (active) "Active" else "Off"
            },
        shape = shape,
        color = containerColor
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Material 3 icon anchored cleanly on the right side
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = 14.dp)
                    .size(104.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 22.dp, end = 88.dp, top = 18.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EffectsConnectedListItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    enabled: Boolean,
    shape: Shape,
    onClick: () -> Unit
) {
    val containerColor = if (active) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val iconTint = if (active) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "$title, $subtitle. Tap to open."
                stateDescription = if (active) "Active" else "Off"
            },
        shape = shape,
        color = containerColor
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Matching oversized Material 3 icon anchored on the right edge
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = 12.dp)
                    .size(72.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.CenterStart)
                    .padding(start = 22.dp, end = 76.dp, top = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

private fun presetLabel(s: EffectsSettingsState): String {
    if (s.activePresetId == "custom") return "Custom"
    EqualizerDefaults.BuiltInPresets.firstOrNull { it.id == s.activePresetId }?.let { return it.name }
    s.customPresets.firstOrNull { it.id == s.activePresetId }?.let { return it.name }
    return "Flat"
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Effects Hub Phone")
@Composable
private fun EffectsHubPhonePreview() {
    SpatialFlowTheme(darkTheme = true) {
        EffectsHubScreen(
            state = EffectsSettingsState(isEqualizerEnabled = true, activePresetId = "balanced", isDeepBassEnabled = true),
            isLockedByBitPerfect = false,
            dacStats = HardwareDacStats(deviceName = "Bluetooth", isBluetooth = true, bluetoothCodec = "LDAC"),
            onNavigateToRoute = {}, onOpenAudioSettings = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 840, heightDp = 900, name = "Effects Hub Tablet Locked")
@Composable
private fun EffectsHubTabletLockedPreview() {
    SpatialFlowTheme(darkTheme = true) {
        EffectsHubScreen(
            state = EffectsSettingsState(isEqualizerEnabled = true, isSpatialAudioEnabled = true),
            isLockedByBitPerfect = true,
            dacStats = HardwareDacStats(deviceName = "FiiO KA13", isUsbDac = true, activeHardwareSampleRateHz = 96000, activeHardwareEncoding = "24-bit PCM"),
            onNavigateToRoute = {}, onOpenAudioSettings = {}
        )
    }
}
