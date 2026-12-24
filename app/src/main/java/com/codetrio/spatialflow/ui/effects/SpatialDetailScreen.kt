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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.audio.dsp.CrossfeedPreset
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.ui.components.ReverbRoomVisualizer
import com.codetrio.spatialflow.ui.components.Spatial3DVisualizer
import com.codetrio.spatialflow.ui.components.Spatial8DVisualizer
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Locale

private val ReverbPresetLabels = listOf(1 to "Room", 2 to "Hall", 3 to "Stadium", 4 to "Plate", 5 to "Spring")

@Composable
fun SpatialDetailRoute(
    viewModel: PlayerSharedViewModel,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val state by viewModel.effectsState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isEffectsLockedByBitPerfect.collectAsStateWithLifecycle()

    SpatialDetailScreen(
        state = state,
        isLockedByBitPerfect = isLocked,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings,
        onSpatialToggle = viewModel::setSpatialAudioEnabled,
        onCrossfeedChange = viewModel::setCrossfeed,
        on8DToggle = viewModel::set8DEnabled,
        on8DSpeedChange = viewModel::set8DSpeed,
        on8DReverbChange = viewModel::set8DReverb,
        onReverbToggle = viewModel::setReverbEnabled,
        onReverbPresetChange = viewModel::setReverbPreset,
        onReverbIntensityChange = viewModel::setReverbIntensity
    )
}

@Composable
fun SpatialDetailScreen(
    state: EffectsSettingsState,
    isLockedByBitPerfect: Boolean,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onSpatialToggle: (Boolean) -> Unit,
    onCrossfeedChange: (Boolean, CrossfeedPreset) -> Unit,
    on8DToggle: (Boolean) -> Unit,
    on8DSpeedChange: (Float) -> Unit,
    on8DReverbChange: (Float) -> Unit,
    onReverbToggle: (Boolean) -> Unit,
    onReverbPresetChange: (Int) -> Unit,
    onReverbIntensityChange: (Float) -> Unit
) {
    EffectsBitPerfectLockScaffold(
        title = "Spatial & Headphones",
        subtitle = "3D Stage, Crossfeed, 8D & Reverb",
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
            // 3D Spatial Audio (0 of 4)
            Surface(shape = effectsSegmentedShape(0, 4), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "3D Spatial Audio",
                        subtitle = "Universal 16/24/32-bit binaural Mid/Side + ITD expansion",
                        badge = if (state.isSpatialAudioEnabled) "Wide" else "Off",
                        checked = state.isSpatialAudioEnabled,
                        interactionEnabled = active,
                        onCheckedChange = onSpatialToggle
                    )
                    EffectCardBody {
                        Spatial3DVisualizer(enabled = active && state.isSpatialAudioEnabled)
                    }
                }
            }

            // Headphone Optimization (Crossfeed) (1 of 4)
            Surface(shape = effectsSegmentedShape(1, 4), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Headphone Optimization",
                        subtitle = "Meier/Bauer binaural crossfeed reduces ear fatigue",
                        badge = if (state.isCrossfeedEnabled) state.crossfeedPreset.label else "Off",
                        checked = state.isCrossfeedEnabled,
                        interactionEnabled = active,
                        onCheckedChange = { onCrossfeedChange(it, state.crossfeedPreset) }
                    )
                    EffectCardBody {
                        BinauralCrossfeedVisualizer(enabled = active && state.isCrossfeedEnabled, preset = state.crossfeedPreset)
                        val presets = CrossfeedPreset.entries
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            presets.forEachIndexed { idx, preset ->
                                ToggleButton(
                                    checked = state.crossfeedPreset == preset,
                                    onCheckedChange = { if (it) onCrossfeedChange(true, preset) },
                                    enabled = active && state.isCrossfeedEnabled,
                                    shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        presets.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = ToggleButtonDefaults.toggleButtonColors(
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text(preset.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                                }
                            }
                        }
                    }
                }
            }

            // 8D Orbit Audio (2 of 4)
            Surface(shape = effectsSegmentedShape(2, 4), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "8D Orbit Audio",
                        subtitle = "Constant-power HRTF azimuth rotation up to 384 kHz",
                        badge = if (state.is8DEnabled) String.format(Locale.US, "%.2f Hz", state.speed8D) else "Off",
                        checked = state.is8DEnabled,
                        interactionEnabled = active,
                        onCheckedChange = on8DToggle
                    )
                    EffectCardBody {
                        Spatial8DVisualizer(
                            enabled = active && state.is8DEnabled,
                            speedHz = state.speed8D
                        )
                        EffectLabeledSlider(
                            label = "Rotation Speed",
                            valueText = String.format(Locale.US, "%.2f Hz", state.speed8D),
                            value = state.speed8D,
                            valueRange = 0.03f..0.40f,
                            enabled = active && state.is8DEnabled,
                            onValueChange = on8DSpeedChange
                        )
                        EffectLabeledSlider(
                            label = "Room Ambience",
                            valueText = "${(state.reverb8D * 250).toInt()}%",
                            value = state.reverb8D,
                            valueRange = 0.0f..0.40f,
                            enabled = active && state.is8DEnabled,
                            onValueChange = on8DReverbChange
                        )
                    }
                }
            }

            // Studio Reverb (3 of 4)
            Surface(shape = effectsSegmentedShape(3, 4), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Studio Reverb",
                        subtitle = "Native-depth Schroeder acoustic room simulation",
                        badge = if (state.isReverbEnabled) ReverbPresetLabels.firstOrNull { it.first == state.reverbPreset }?.second ?: "Room" else "Off",
                        checked = state.isReverbEnabled,
                        interactionEnabled = active,
                        onCheckedChange = onReverbToggle
                    )
                    EffectCardBody {
                        ReverbRoomVisualizer(
                            presetIndex = state.reverbPreset,
                            enabled = active && state.isReverbEnabled
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (pair in ReverbPresetLabels) {
                                FilterChip(
                                    selected = state.reverbPreset == pair.first,
                                    onClick = { onReverbPresetChange(pair.first) },
                                    enabled = active && state.isReverbEnabled,
                                    label = { Text(pair.second) }
                                )
                            }
                        }
                        EffectLabeledSlider(
                            label = "Wet Mix Intensity",
                            valueText = "${(state.reverbIntensity * 100).toInt()}%",
                            value = state.reverbIntensity,
                            valueRange = 0f..1f,
                            enabled = active && state.isReverbEnabled,
                            onValueChange = onReverbIntensityChange
                        )
                    }
                }
            }
        }
    }
}
