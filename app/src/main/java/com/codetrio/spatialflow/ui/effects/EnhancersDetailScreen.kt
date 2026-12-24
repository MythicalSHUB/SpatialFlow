@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.codetrio.spatialflow.ui.effects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.ui.components.LoudnessRingIndicator
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Locale

@Composable
fun EnhancersDetailRoute(
    viewModel: PlayerSharedViewModel,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val state by viewModel.effectsState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isEffectsLockedByBitPerfect.collectAsStateWithLifecycle()

    EnhancersDetailScreen(
        state = state,
        isLockedByBitPerfect = isLocked,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings,
        onDeepBassChange = viewModel::setDeepBass,
        onWarmChange = viewModel::setWarmAudio,
        onBrightChange = viewModel::setBrightAudio,
        onClearChange = viewModel::setClearAudio,
        onLoudnessToggle = viewModel::setLoudnessEnabled,
        onLoudnessGainChange = { viewModel.setLoudnessGain(it.toInt()) }
    )
}

@Composable
fun EnhancersDetailScreen(
    state: EffectsSettingsState,
    isLockedByBitPerfect: Boolean,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onDeepBassChange: (Boolean, Float) -> Unit,
    onWarmChange: (Boolean, Float) -> Unit,
    onBrightChange: (Boolean, Float) -> Unit,
    onClearChange: (Boolean, Float) -> Unit,
    onLoudnessToggle: (Boolean) -> Unit,
    onLoudnessGainChange: (Float) -> Unit
) {
    EffectsBitPerfectLockScaffold(
        title = "Sound Enhancers",
        subtitle = "Deep Bass, Analog Warmth & Air",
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
            // Deep Bass (0 of 5)
            Surface(shape = effectsSegmentedShape(0, 5), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Deep Bass",
                        subtitle = "28 Hz sub-cut, 68 Hz punch shelf & clean sub-harmonics",
                        badge = if (state.isDeepBassEnabled) "${(state.deepBassLevel * 100).toInt()}%" else "Off",
                        checked = state.isDeepBassEnabled,
                        interactionEnabled = active,
                        onCheckedChange = { onDeepBassChange(it, state.deepBassLevel) }
                    )
                    EffectCardBody {
                        SubBassWaveVisualizer(enabled = active && state.isDeepBassEnabled, level = state.deepBassLevel)
                        EffectLabeledSlider(
                            label = "Punch & Sub Depth",
                            valueText = "${(state.deepBassLevel * 100).toInt()}%",
                            value = state.deepBassLevel,
                            valueRange = 0f..1f,
                            enabled = active && state.isDeepBassEnabled,
                            onValueChange = { onDeepBassChange(true, it) }
                        )
                    }
                }
            }

            // Warm Audio (1 of 5)
            Surface(shape = effectsSegmentedShape(1, 5), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Warm Audio",
                        subtitle = "Low-mid body shelf with gentle analog tape saturation",
                        badge = if (state.isWarmEnabled) "${(state.warmLevel * 100).toInt()}%" else "Off",
                        checked = state.isWarmEnabled,
                        interactionEnabled = active,
                        onCheckedChange = { onWarmChange(it, state.warmLevel) }
                    )
                    EffectCardBody {
                        AnalogWarmthVisualizer(enabled = active && state.isWarmEnabled, level = state.warmLevel)
                        EffectLabeledSlider(
                            label = "Analog Warmth",
                            valueText = "${(state.warmLevel * 100).toInt()}%",
                            value = state.warmLevel,
                            valueRange = 0f..1f,
                            enabled = active && state.isWarmEnabled,
                            onValueChange = { onWarmChange(true, it) }
                        )
                    }
                }
            }

            // Bright Audio (2 of 5)
            Surface(shape = effectsSegmentedShape(2, 5), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Bright Audio",
                        subtitle = "Silky 8.5 kHz air lift without harsh sibilance",
                        badge = if (state.isBrightEnabled) "${(state.brightLevel * 100).toInt()}%" else "Off",
                        checked = state.isBrightEnabled,
                        interactionEnabled = active,
                        onCheckedChange = { onBrightChange(it, state.brightLevel) }
                    )
                    EffectCardBody {
                        AirPresenceCurveVisualizer(enabled = active && state.isBrightEnabled, level = state.brightLevel, isVocalPresence = false)
                        EffectLabeledSlider(
                            label = "Air & Sparkle",
                            valueText = "${(state.brightLevel * 100).toInt()}%",
                            value = state.brightLevel,
                            valueRange = 0f..1f,
                            enabled = active && state.isBrightEnabled,
                            onValueChange = { onBrightChange(true, it) }
                        )
                    }
                }
            }

            // Clear Audio (3 of 5)
            Surface(shape = effectsSegmentedShape(3, 5), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Clear Audio",
                        subtitle = "280 Hz de-mud dip & 2.8 kHz vocal presence clarity",
                        badge = if (state.isClearAudioEnabled) "${(state.clearAudioLevel * 100).toInt()}%" else "Off",
                        checked = state.isClearAudioEnabled,
                        interactionEnabled = active,
                        onCheckedChange = { onClearChange(it, state.clearAudioLevel) }
                    )
                    EffectCardBody {
                        AirPresenceCurveVisualizer(enabled = active && state.isClearAudioEnabled, level = state.clearAudioLevel, isVocalPresence = true)
                        EffectLabeledSlider(
                            label = "Vocal Clarity",
                            valueText = "${(state.clearAudioLevel * 100).toInt()}%",
                            value = state.clearAudioLevel,
                            valueRange = 0f..1f,
                            enabled = active && state.isClearAudioEnabled,
                            onValueChange = { onClearChange(true, it) }
                        )
                    }
                }
            }

            // Loudness Enhancer (4 of 5)
            Surface(shape = effectsSegmentedShape(4, 5), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Loudness Enhancer",
                        subtitle = "ISO-226 equal-loudness contour & peak-safe makeup gain",
                        badge = if (state.isLoudnessEnabled) String.format(Locale.US, "+%.0f dB", state.loudnessGainDb) else "Off",
                        checked = state.isLoudnessEnabled,
                        interactionEnabled = active,
                        onCheckedChange = onLoudnessToggle
                    )
                    EffectCardBody {
                        LoudnessRingIndicator(
                            gain = state.loudnessGainDb,
                            enabled = active && state.isLoudnessEnabled
                        )
                        EffectLabeledSlider(
                            label = "Boost Gain",
                            valueText = String.format(Locale.US, "+%.0f dB", state.loudnessGainDb),
                            value = state.loudnessGainDb,
                            valueRange = 0f..12f,
                            steps = 11,
                            enabled = active && state.isLoudnessEnabled,
                            onValueChange = onLoudnessGainChange
                        )
                    }
                }
            }
        }
    }
}
