@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.codetrio.spatialflow.ui.effects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.ui.ExpressiveSwitch
import com.codetrio.spatialflow.ui.components.BalanceChannelMeter
import com.codetrio.spatialflow.ui.components.SpeedDialVisualizer
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Locale
import kotlin.math.abs

@Composable
fun PlaybackFxDetailRoute(
    viewModel: PlayerSharedViewModel,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val state by viewModel.effectsState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isEffectsLockedByBitPerfect.collectAsStateWithLifecycle()

    PlaybackFxDetailScreen(
        state = state,
        isLockedByBitPerfect = isLocked,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings,
        onBalanceToggle = viewModel::setBalanceEnabled,
        onBalanceChange = viewModel::setBalance,
        onSpeedToggle = viewModel::setSpeedEnabled,
        onSpeedChange = viewModel::setPlaybackSpeed,
        onPitchMatchChange = viewModel::setPitchMatched
    )
}

@Composable
fun PlaybackFxDetailScreen(
    state: EffectsSettingsState,
    isLockedByBitPerfect: Boolean,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onBalanceToggle: (Boolean) -> Unit,
    onBalanceChange: (Float) -> Unit,
    onSpeedToggle: (Boolean) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPitchMatchChange: (Boolean) -> Unit
) {
    EffectsBitPerfectLockScaffold(
        title = "Balance & Speed",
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
            // Stereo L/R Balance (0 of 2)
            Surface(shape = effectsSegmentedShape(0, 2), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                val balLabel = when {
                    abs(state.balancePosition) < 1f -> "Center"
                    state.balancePosition < 0f -> "L ${abs(state.balancePosition).toInt()}"
                    else -> "R ${state.balancePosition.toInt()}"
                }
                Column {
                    EffectSectionHeader(
                        title = "Stereo L/R Balance",
                        subtitle = "Processed in 64-bit without 16-bit Hi-Res downsampling",
                        badge = if (state.isBalanceEnabled) balLabel else "Center",
                        checked = state.isBalanceEnabled,
                        interactionEnabled = active,
                        onCheckedChange = onBalanceToggle
                    )
                    EffectCardBody {
                        BalanceChannelMeter(
                            balancePosition = state.balancePosition,
                            enabled = active && state.isBalanceEnabled
                        )
                        EffectLabeledSlider(
                            label = "Left / Right Pan",
                            valueText = balLabel,
                            value = state.balancePosition,
                            valueRange = -50f..50f,
                            enabled = active && state.isBalanceEnabled,
                            onValueChange = { raw ->
                                val snapped = if (abs(raw) < 2.2f) 0f else raw
                                onBalanceChange(snapped)
                            }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onBalanceChange(0f) }, enabled = active && state.isBalanceEnabled) { Text("Reset Center") }
                        }
                    }
                }
            }

            // Playback Speed & Pitch Match (1 of 2)
            Surface(shape = effectsSegmentedShape(1, 2), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column {
                    EffectSectionHeader(
                        title = "Speed & Pitch Match",
                        subtitle = "Sonic time-stretch with vinyl pitch-lock mode",
                        badge = if (state.isSpeedEnabled) String.format(Locale.US, "%.2fx", state.playbackSpeed) else "1.00x",
                        checked = state.isSpeedEnabled,
                        interactionEnabled = active,
                        onCheckedChange = onSpeedToggle
                    )
                    EffectCardBody {
                        SpeedDialVisualizer(
                            speed = state.playbackSpeed,
                            isPitchMatched = state.isPitchMatched,
                            enabled = active && state.isSpeedEnabled
                        )
                        EffectLabeledSlider(
                            label = "Playback Tempo",
                            valueText = String.format(Locale.US, "%.2fx", state.playbackSpeed),
                            value = state.playbackSpeed,
                            valueRange = 0.5f..2.0f,
                            enabled = active && state.isSpeedEnabled,
                            onValueChange = onSpeedChange
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Match Pitch", style = MaterialTheme.typography.labelLarge)
                                Text("Keep vocals natural at custom speed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ExpressiveSwitch(
                                checked = state.isPitchMatched,
                                onCheckedChange = onPitchMatchChange,
                                enabled = active && state.isSpeedEnabled
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onSpeedChange(1.0f) }, enabled = active && state.isSpeedEnabled) { Text("Reset 1.00x") }
                        }
                    }
                }
            }
        }
    }
}
