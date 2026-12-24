@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.codetrio.spatialflow.ui.effects

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.audio.dsp.CompressorPreset
import com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.audio.dsp.EqualizerDefaults
import com.codetrio.spatialflow.audio.dsp.ReplayGainMode
import com.codetrio.spatialflow.audio.dsp.SmartVolumeStrength
import com.codetrio.spatialflow.ui.ExpressiveSwitch
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun DynamicsDetailRoute(
    viewModel: PlayerSharedViewModel,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val state by viewModel.effectsState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isEffectsLockedByBitPerfect.collectAsStateWithLifecycle()

    DynamicsDetailScreen(
        state = state,
        isLockedByBitPerfect = isLocked,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings,
        onCompressorChange = { enabled, thresh, ratio, atk, rel, makeup, knee ->
            viewModel.setCompressor(enabled, thresh, ratio, atk, rel, makeup, knee)
        },
        onApplyCompressorPreset = viewModel::applyCompressorPreset,
        onSmartVolumeChange = viewModel::setSmartVolume,
        onReplayGainChange = viewModel::setReplayGain
    )
}

@Composable
fun DynamicsDetailScreen(
    state: EffectsSettingsState,
    isLockedByBitPerfect: Boolean,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onCompressorChange: (Boolean, Float, Float, Float, Float, Float, Float) -> Unit,
    onApplyCompressorPreset: (CompressorPreset) -> Unit,
    onSmartVolumeChange: (Boolean, SmartVolumeStrength) -> Unit,
    onReplayGainChange: (ReplayGainMode, Float, Float, Boolean) -> Unit
) {
    var rgBadge by remember { mutableStateOf("None") }
    LaunchedEffect(Unit) {
        while (true) {
            val g = EffectsLiveMeters.detectedReplayGainDb
            val src = EffectsLiveMeters.detectedReplaySource
            rgBadge = if (g != null) String.format(Locale.US, "%s • %+.1f dB", src, g) else src
            delay(1000L)
        }
    }

    EffectsBitPerfectLockScaffold(
        title = "Dynamics & Volume",
        subtitle = "Compressor, Smart Volume & ReplayGain",
        isLockedByBitPerfect = isLockedByBitPerfect,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings
    ) { innerPadding, interactionEnabled ->
        val active = interactionEnabled && state.masterEnabled

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = innerPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(EffectsSegmentedGap)
        ) {
            // Dynamic Compressor (0 of 3)
            Surface(shape = effectsSegmentedShape(0, 3), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Dynamic Compressor",
                        subtitle = "Stereo-linked soft-knee leveler with -0.2 dBFS peak limiter",
                        badge = if (state.isCompressorEnabled) String.format(Locale.US, "%.1f:1", state.compressorRatio) else "Off",
                        checked = state.isCompressorEnabled,
                        interactionEnabled = active,
                        onCheckedChange = {
                            onCompressorChange(
                                it, state.compressorThresholdDb, state.compressorRatio,
                                state.compressorAttackMs, state.compressorReleaseMs,
                                state.compressorMakeupDb, state.compressorKneeDb
                            )
                        }
                    )
                    EffectCardBody {
                        CompressorCurveVisualizer(
                            enabled = active && state.isCompressorEnabled,
                            thresholdDb = state.compressorThresholdDb,
                            ratio = state.compressorRatio
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (preset in EqualizerDefaults.CompressorPresets) {
                                FilterChip(
                                    selected = false,
                                    onClick = { onApplyCompressorPreset(preset) },
                                    enabled = active && state.isCompressorEnabled,
                                    label = { Text(preset.name) }
                                )
                            }
                        }
                        EffectLabeledSlider(
                            label = "Threshold",
                            valueText = String.format(Locale.US, "%.0f dB", state.compressorThresholdDb),
                            value = state.compressorThresholdDb,
                            valueRange = -42f..0f,
                            enabled = active && state.isCompressorEnabled,
                            onValueChange = { onCompressorChange(true, it, state.compressorRatio, state.compressorAttackMs, state.compressorReleaseMs, state.compressorMakeupDb, state.compressorKneeDb) }
                        )
                        EffectLabeledSlider(
                            label = "Ratio",
                            valueText = String.format(Locale.US, "%.1f:1", state.compressorRatio),
                            value = state.compressorRatio,
                            valueRange = 1f..16f,
                            enabled = active && state.isCompressorEnabled,
                            onValueChange = { onCompressorChange(true, state.compressorThresholdDb, it, state.compressorAttackMs, state.compressorReleaseMs, state.compressorMakeupDb, state.compressorKneeDb) }
                        )
                        EffectLabeledSlider(
                            label = "Attack",
                            valueText = "${state.compressorAttackMs.toInt()} ms",
                            value = state.compressorAttackMs,
                            valueRange = 1f..120f,
                            enabled = active && state.isCompressorEnabled,
                            onValueChange = { onCompressorChange(true, state.compressorThresholdDb, state.compressorRatio, it, state.compressorReleaseMs, state.compressorMakeupDb, state.compressorKneeDb) }
                        )
                        EffectLabeledSlider(
                            label = "Release",
                            valueText = "${state.compressorReleaseMs.toInt()} ms",
                            value = state.compressorReleaseMs,
                            valueRange = 20f..1000f,
                            enabled = active && state.isCompressorEnabled,
                            onValueChange = { onCompressorChange(true, state.compressorThresholdDb, state.compressorRatio, state.compressorAttackMs, it, state.compressorMakeupDb, state.compressorKneeDb) }
                        )
                        EffectLabeledSlider(
                            label = "Makeup Gain",
                            valueText = String.format(Locale.US, "+%.1f dB", state.compressorMakeupDb),
                            value = state.compressorMakeupDb,
                            valueRange = 0f..18f,
                            enabled = active && state.isCompressorEnabled,
                            onValueChange = { onCompressorChange(true, state.compressorThresholdDb, state.compressorRatio, state.compressorAttackMs, state.compressorReleaseMs, it, state.compressorKneeDb) }
                        )
                    }
                }
            }

            // Smart Volume (AGC) (1 of 3)
            Surface(shape = effectsSegmentedShape(1, 3), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Smart Volume",
                        subtitle = "Silence-gated automatic volume leveling between songs",
                        badge = if (state.isSmartVolumeEnabled) state.smartVolumeStrength.label else "Off",
                        checked = state.isSmartVolumeEnabled,
                        interactionEnabled = active,
                        onCheckedChange = { onSmartVolumeChange(it, state.smartVolumeStrength) }
                    )
                    EffectCardBody {
                        SmartVolumeAgcMeter(enabled = active && state.isSmartVolumeEnabled)
                        val strengths = SmartVolumeStrength.entries
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            strengths.forEachIndexed { idx, strength ->
                                ToggleButton(
                                    checked = state.smartVolumeStrength == strength,
                                    onCheckedChange = { if (it) onSmartVolumeChange(true, strength) },
                                    enabled = active && state.isSmartVolumeEnabled,
                                    shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        strengths.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = ToggleButtonDefaults.toggleButtonColors(
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text(strength.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                                }
                            }
                        }
                    }
                }
            }

            // ReplayGain (2 of 3)
            Surface(shape = effectsSegmentedShape(2, 3), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("ReplayGain", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                                Text("Uses FLAC/ID3v2/Ogg tags or LUFS with full positive boost", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Text(
                                text = "Current track: $rgBadge",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        val rgModes = ReplayGainMode.entries
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            rgModes.forEachIndexed { idx, mode ->
                                ToggleButton(
                                    checked = state.replayGainMode == mode,
                                    onCheckedChange = { if (it) onReplayGainChange(mode, state.replayGainPreampDb, state.replayGainUntaggedPreampDb, state.replayGainPreventClipping) },
                                    enabled = active,
                                    shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        rgModes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = ToggleButtonDefaults.toggleButtonColors(
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text(mode.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                                }
                            }
                        }

                        val rgEnabled = active && state.replayGainMode != ReplayGainMode.OFF
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            EffectLabeledSlider(
                                label = "Tagged Preamp",
                                valueText = String.format(Locale.US, "%+.1f dB", state.replayGainPreampDb),
                                value = state.replayGainPreampDb,
                                valueRange = -12f..12f,
                                enabled = rgEnabled,
                                onValueChange = { onReplayGainChange(state.replayGainMode, it, state.replayGainUntaggedPreampDb, state.replayGainPreventClipping) }
                            )
                            EffectLabeledSlider(
                                label = "Untagged Fallback",
                                valueText = String.format(Locale.US, "%+.1f dB", state.replayGainUntaggedPreampDb),
                                value = state.replayGainUntaggedPreampDb,
                                valueRange = -12f..12f,
                                enabled = rgEnabled,
                                onValueChange = { onReplayGainChange(state.replayGainMode, state.replayGainPreampDb, it, state.replayGainPreventClipping) }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Prevent Clipping", style = MaterialTheme.typography.labelLarge)
                                    Text("Caps gain using track peak metadata", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                ExpressiveSwitch(
                                    checked = state.replayGainPreventClipping,
                                    onCheckedChange = { onReplayGainChange(state.replayGainMode, state.replayGainPreampDb, state.replayGainUntaggedPreampDb, it) },
                                    enabled = rgEnabled
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
