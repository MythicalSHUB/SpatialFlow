@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.crossmix.CrossmixLength
import com.codetrio.spatialflow.crossmix.CrossmixMode
import com.codetrio.spatialflow.crossmix.CrossmixTempoMatch
import com.codetrio.spatialflow.crossmix.TransportEffect
import com.codetrio.spatialflow.service.dac.UsbDacManager
import com.codetrio.spatialflow.ui.SettingsViewModel
import com.codetrio.spatialflow.util.QualityModeSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class DjStyleOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val group: String
)

val ALL_DJ_STYLES = listOf(
    DjStyleOption("auto", "Auto (Smart Track Fit)", "Planner dynamically scores BPM, vocals, and musical key for the optimal transition", "Recommended"),
    // Everyday Blends
    DjStyleOption("SilkBlend", "Silk Blend", "Smooth equal-power volume and frequency handover", "Everyday Blends"),
    DjStyleOption("BassSwap", "Bass Swap", "Seamlessly trades basslines on the first downbeat", "Everyday Blends"),
    DjStyleOption("FilterSweep", "Filter Sweep", "Resonant low-pass sweep into wide open intro", "Everyday Blends"),
    DjStyleOption("EchoOut", "Echo Out", "Quarter-note delay throws outgoing track into echo trail", "Everyday Blends"),
    DjStyleOption("VocalHandoff", "Vocal Handoff", "Clears outgoing vocals right as incoming vocals enter", "Everyday Blends"),
    DjStyleOption("DropCut", "Drop Cut", "Sharp, punchy cut locked precisely on the 4th beat", "Everyday Blends"),
    DjStyleOption("HarmonicGlide", "Harmonic Glide", "Gentle key-matched glide between harmonically compatible songs", "Everyday Blends"),
    DjStyleOption("FarAway", "Fade to Far", "Pushes outgoing song into deep distant reverb space", "Everyday Blends"),
    DjStyleOption("Dampen", "Dampen", "Muffles high frequencies before introducing next song", "Everyday Blends"),
    // Energy Lifts
    DjStyleOption("HighPassLift", "High-Pass Lift", "Sweeps away sub-bass for a massive energy drop", "Energy Lifts"),
    DjStyleOption("Backspin", "Backspin", "Classic vinyl rewind spin-back into new track", "Energy Lifts"),
    DjStyleOption("LoopRoll", "Loop Roll", "Rhythmic beat roll accelerating into the drop", "Energy Lifts"),
    DjStyleOption("RiserBuild", "Riser Build", "High-frequency riser sweep building anticipation", "Energy Lifts"),
    DjStyleOption("ThunderDrop", "Thunder Drop", "Heavy drum impact announcing the incoming song", "Energy Lifts"),
    // Energy Falls
    DjStyleOption("TapeStop", "Tape Stop", "Analog vinyl motor brake and pitch dive", "Energy Falls"),
    DjStyleOption("PowerDown", "Power Down", "Synthesizer deceleration and sub-bass falloff", "Energy Falls"),
    DjStyleOption("Downlifter", "Downlifter", "Descending frequency drop easing energy down", "Energy Falls"),
    // Creative Flavors
    DjStyleOption("DubThrow", "Dub Throw", "Extended dub reggae delay echo wash", "Creative Flavors"),
    DjStyleOption("ReverbWash", "Reverb Wash", "Infinite diffusion wash floating away", "Creative Flavors"),
    DjStyleOption("RewindWash", "Rewind Wash", "Spinning tape rewind with warm space diffusion", "Creative Flavors"),
    DjStyleOption("StutterGate", "Stutter Gate", "Tempo-synchronized volume chopper gate", "Creative Flavors"),
    DjStyleOption("PhaserGlide", "Phaser Glide", "Flanger swoosh across both tracks", "Creative Flavors"),
    DjStyleOption("LofiMelt", "Lo-Fi Melt", "Vintage tape flutter and warm cassette saturation", "Creative Flavors"),
    DjStyleOption("SpatialOrbit", "Spatial Orbit", "Dynamic stereo panning orbiting the listener's head", "Creative Flavors"),
    DjStyleOption("DopplerPass", "Doppler Pass", "Doppler frequency shift as if driving past", "Creative Flavors"),
    DjStyleOption("GateFade", "Gate Fade", "Rhythmic noise-gate stepping to the beat", "Creative Flavors"),
    DjStyleOption("BreakdownBridge", "Breakdown Bridge", "Builds a smooth ambient bridge between beats", "Creative Flavors")
)

private val GROUPED_DJ_STYLES: Map<String, List<DjStyleOption>> by lazy {
    ALL_DJ_STYLES.groupBy { it.group }
}

/**
 * Clean summary row displayed in Settings > Playback.
 * Tapping navigates to [CrossmixSettingsScreen].
 */
@Composable
fun TransitionSettingsRow(
    transitionMode: CrossmixMode,
    crossfadeDuration: Float,
    crossmixStyle: String,
    isBitPerfect: Boolean,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    val subtitle = when {
        isBitPerfect -> "Disabled (Bypassed in Bit-Perfect USB DAC mode)"
        transitionMode == CrossmixMode.OFF -> "Off • Play songs naturally to end"
        transitionMode == CrossmixMode.AUTO_CROSSFADE -> "Auto Crossfade • Smooth 5s blend"
        transitionMode == CrossmixMode.MANUAL_CROSSFADE -> "Manual Crossfade • ${crossfadeDuration.toInt()}s overlap"
        transitionMode == CrossmixMode.CROSSMIX -> {
            val styleTitle = ALL_DJ_STYLES.firstOrNull { it.id.equals(crossmixStyle, ignoreCase = true) }?.title ?: "Auto"
            "AutoMix • DJ Beatlock ($styleTitle)"
        }
        else -> "Music transitions & DJ mix"
    }

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        },
        headlineContent = {
            Text(
                text = stringResource(R.string.transition_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isBitPerfect) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Navigate",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun CrossmixSettingsScreen(
    navController: NavController,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            QualityModeSelector.init(context)
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.transition_title),
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp)
        ) {
            item(key = "bit_perfect_banner", contentType = "bit_perfect_banner") {
                ScopedCrossmixBitPerfectBanner(viewModel = viewModel)
            }
            item(key = "explainer_card", contentType = "explainer_card") {
                CrossmixExplainerCard()
            }
            item(key = "transition_mode", contentType = "transition_mode") {
                ScopedTransitionModeSection(viewModel = viewModel)
            }
            item(key = "manual_crossfade_length", contentType = "manual_crossfade_length") {
                ScopedCrossfadeLengthSection(viewModel = viewModel)
            }
            item(key = "automix_controls", contentType = "automix_controls") {
                ScopedAutoMixControlsSection(viewModel = viewModel)
            }
            item(key = "album_playback", contentType = "album_playback") {
                ScopedGaplessPlaybackSection(viewModel = viewModel)
            }
            item(key = "transport_transitions", contentType = "transport_transitions") {
                ScopedTransportEffectsSection(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ScopedCrossmixBitPerfectBanner(viewModel: SettingsViewModel) {
    val isDacConnected by UsbDacManager.isDacConnected.collectAsStateWithLifecycle()
    val vmBitPerfect by viewModel.dacBitPerfect.collectAsStateWithLifecycle()
    val vmDirectMode by viewModel.dacDirectMode.collectAsStateWithLifecycle()
    val selectorBitPerfect by QualityModeSelector.dacBitPerfectFlow.collectAsStateWithLifecycle()
    val isBitPerfect = isDacConnected && ((vmBitPerfect && vmDirectMode) || selectorBitPerfect)
    if (isBitPerfect) {
        CrossmixBitPerfectWarningBanner()
    }
}

@Composable
private fun CrossmixBitPerfectWarningBanner() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Bit-Perfect USB DAC Mode is active. Audio transitions and DSP filters are bypassed to maintain pure bit-depth and native sample rate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CrossmixExplainerCard() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "How AutoMix Works",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "AutoMix acts like a live club DJ: it listens ahead to the next track, aligns tempos on beat drops, avoids vocal clashes using synced lyrics, and swaps basslines cleanly without volume jumps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ScopedTransitionModeSection(viewModel: SettingsViewModel) {
    val transitionMode by viewModel.transitionMode.collectAsStateWithLifecycle()
    TransitionModeSectionContent(
        transitionMode = transitionMode,
        onTransitionModeChange = { viewModel.setTransitionMode(it) }
    )
}

@Composable
private fun TransitionModeSectionContent(
    transitionMode: CrossmixMode,
    onTransitionModeChange: (CrossmixMode) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Transition Mode")

        val modeOptions = remember {
            listOf(
                CrossmixMode.OFF to ("Off" to "Play every song to its natural end"),
                CrossmixMode.AUTO_CROSSFADE to ("Auto Crossfade" to "Intelligent 5-second volume crossfade"),
                CrossmixMode.MANUAL_CROSSFADE to ("Manual Crossfade" to "Customizable overlap length (1s – 20s)"),
                CrossmixMode.CROSSMIX to ("AutoMix (Crossmix)" to "DJ mix with beat-matching, key locking & filters")
            )
        }

        SettingsGroupCard(
            containerColors = modeOptions.map { (mode, _) ->
                if (transitionMode == mode) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surfaceContainerLow
            },
            items = modeOptions.map { (mode, details) ->
                val isSelected = (transitionMode == mode)
                {
                    ListItem(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTransitionModeChange(mode)
                            },
                        headlineContent = {
                            Text(
                                text = details.first,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        supportingContent = {
                            Text(
                                text = details.second,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingContent = {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        )
    }
}

@Composable
private fun ScopedCrossfadeLengthSection(viewModel: SettingsViewModel) {
    val transitionMode by viewModel.transitionMode.collectAsStateWithLifecycle()
    val crossfadeDuration by viewModel.crossfadeDuration.collectAsStateWithLifecycle()
    CrossfadeLengthSectionContent(
        visible = transitionMode == CrossmixMode.MANUAL_CROSSFADE,
        crossfadeDuration = crossfadeDuration,
        onCrossfadeDurationChange = { viewModel.setCrossfadeDuration(it) }
    )
}

@Composable
private fun CrossfadeLengthSectionContent(
    visible: Boolean,
    crossfadeDuration: Float,
    onCrossfadeDurationChange: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            SettingsHeader("Crossfade Length")
            SettingsCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Overlap Duration",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${crossfadeDuration.toInt()}s",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Slider(
                        value = crossfadeDuration.coerceIn(1f, 20f),
                        onValueChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCrossfadeDurationChange(it.roundToInt().toFloat())
                        },
                        valueRange = 1f..20f,
                        steps = 18,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("1 second", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("20 seconds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopedAutoMixControlsSection(viewModel: SettingsViewModel) {
    val transitionMode by viewModel.transitionMode.collectAsStateWithLifecycle()
    val crossmixStyle by viewModel.crossmixStyle.collectAsStateWithLifecycle()
    val crossmixLength by viewModel.crossmixLength.collectAsStateWithLifecycle()
    val crossmixTempoMatch by viewModel.crossmixTempoMatch.collectAsStateWithLifecycle()
    val crossmixAlwaysMix by viewModel.crossmixAlwaysMix.collectAsStateWithLifecycle()
    val crossmixStunts by viewModel.crossmixStunts.collectAsStateWithLifecycle()

    AutoMixControlsSectionContent(
        visible = transitionMode == CrossmixMode.CROSSMIX,
        crossmixStyle = crossmixStyle,
        onCrossmixStyleChange = { viewModel.setCrossmixStyle(it) },
        crossmixLength = crossmixLength,
        onCrossmixLengthChange = { viewModel.setCrossmixLength(it) },
        crossmixTempoMatch = crossmixTempoMatch,
        onCrossmixTempoMatchChange = { viewModel.setCrossmixTempoMatch(it) },
        crossmixAlwaysMix = crossmixAlwaysMix,
        onCrossmixAlwaysMixChange = { viewModel.setCrossmixAlwaysMix(it) },
        crossmixStunts = crossmixStunts,
        onCrossmixStuntsChange = { viewModel.setCrossmixStunts(it) }
    )
}

@Composable
private fun AutoMixControlsSectionContent(
    visible: Boolean,
    crossmixStyle: String,
    onCrossmixStyleChange: (String) -> Unit,
    crossmixLength: CrossmixLength,
    onCrossmixLengthChange: (CrossmixLength) -> Unit,
    crossmixTempoMatch: CrossmixTempoMatch,
    onCrossmixTempoMatchChange: (CrossmixTempoMatch) -> Unit,
    crossmixAlwaysMix: Boolean,
    onCrossmixAlwaysMixChange: (Boolean) -> Unit,
    crossmixStunts: Boolean,
    onCrossmixStuntsChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var styleSpinnerExpanded by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            SettingsHeader("DJ Transition Style")

            val currentStyleObj = remember(crossmixStyle) {
                ALL_DJ_STYLES.firstOrNull { it.id.equals(crossmixStyle, ignoreCase = true) } ?: ALL_DJ_STYLES[0]
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        styleSpinnerExpanded = !styleSpinnerExpanded
                    }
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = currentStyleObj.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        supportingContent = {
                            Text(
                                text = currentStyleObj.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = if (styleSpinnerExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Expand DJ Transition Style",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                DropdownMenu(
                    expanded = styleSpinnerExpanded,
                    onDismissRequest = { styleSpinnerExpanded = false },
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .heightIn(max = 380.dp),
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    GROUPED_DJ_STYLES.forEach { (groupName, styles) ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = groupName.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {},
                            enabled = false
                        )
                        styles.forEach { item ->
                            val isSelected = crossmixStyle.equals(item.id, ignoreCase = true)
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else null,
                                modifier = if (isSelected) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)) else Modifier,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCrossmixStyleChange(item.id)
                                    styleSpinnerExpanded = false
                                },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            SettingsHeader("AutoMix Parameters")

            SettingsGroupCard(
                items = listOf(
                    {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.crossmix_length_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.crossmix_length_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                            )
                            ExpressiveConnectedButtonGroup(
                                items = listOf(CrossmixLength.SHORT, CrossmixLength.MEDIUM, CrossmixLength.LONG),
                                selectedItem = crossmixLength,
                                onItemSelected = onCrossmixLengthChange
                            ) { len, checked ->
                                val label = when (len) {
                                    CrossmixLength.SHORT -> "Short (0.6x)"
                                    CrossmixLength.MEDIUM -> "Medium (1.0x)"
                                    CrossmixLength.LONG -> "Long (1.5x)"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    },
                    {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.crossmix_tempo_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.crossmix_tempo_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                            )
                            ExpressiveConnectedButtonGroup(
                                items = listOf(CrossmixTempoMatch.OFF, CrossmixTempoMatch.GENTLE, CrossmixTempoMatch.FULL),
                                selectedItem = crossmixTempoMatch,
                                onItemSelected = onCrossmixTempoMatchChange
                            ) { tempo, checked ->
                                val label = when (tempo) {
                                    CrossmixTempoMatch.OFF -> "Off (Natural)"
                                    CrossmixTempoMatch.GENTLE -> "Gentle (±4%)"
                                    CrossmixTempoMatch.FULL -> "Full (±10%)"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    },
                    {
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = stringResource(R.string.crossmix_always_mix_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = stringResource(R.string.crossmix_always_mix_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = crossmixAlwaysMix,
                                    onCheckedChange = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCrossmixAlwaysMixChange(it)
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
                                    text = stringResource(R.string.crossmix_stunts_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = stringResource(R.string.crossmix_stunts_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = crossmixStunts,
                                    onCheckedChange = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCrossmixStuntsChange(it)
                                    }
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    },
                    {
                        TestMixHandoverRow()
                    }
                )
            )
        }
    }
}

@Composable
private fun TestMixHandoverRow() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isProcessingMix by com.codetrio.spatialflow.service.automix.AutoMixUiState.isProcessing.collectAsStateWithLifecycle()
    val mixEngineStatus by com.codetrio.spatialflow.service.automix.AutoMixUiState.status.collectAsStateWithLifecycle()

    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isProcessingMix) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                com.codetrio.spatialflow.service.AudioPlaybackService.testCrossmix(context)
            },
        headlineContent = {
            AnimatedContent(
                targetState = isProcessingMix,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "testMixHeadline"
            ) { processing ->
                Text(
                    text = if (processing) "Analyzing & Planning Mix…" else "Test Mix Handover",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (processing) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
            }
        },
        supportingContent = {
            Column {
                AnimatedContent(
                    targetState = isProcessingMix,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "testMixDesc"
                ) { processing ->
                    Text(
                        text = if (processing) {
                            "Listening to tracks and computing downbeats, harmonic keys, and vocal clearance…"
                        } else {
                            "Instantly jump to the handover point of the current track to preview the transition live"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(
                    visible = mixEngineStatus.isNotBlank(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        ) {
                            AnimatedContent(
                                targetState = mixEngineStatus,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "testMixStatus"
                            ) { statusText ->
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        trailingContent = {
            AnimatedContent(
                targetState = isProcessingMix,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "testMixIcon"
            ) { processing ->
                if (processing) {
                    LoadingIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Test Mix Handover",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun ScopedGaplessPlaybackSection(viewModel: SettingsViewModel) {
    val crossfadeGapless by viewModel.crossfadeGapless.collectAsStateWithLifecycle()
    GaplessPlaybackSectionContent(
        crossfadeGapless = crossfadeGapless,
        onCrossfadeGaplessChange = { viewModel.setCrossfadeGapless(it) }
    )
}

@Composable
private fun GaplessPlaybackSectionContent(
    crossfadeGapless: Boolean,
    onCrossfadeGaplessChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Album Playback")
        SettingsGroupCard(
            items = listOf(
                {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.crossmix_gapless_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(R.string.crossmix_gapless_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = crossfadeGapless,
                                onCheckedChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCrossfadeGaplessChange(it)
                                }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            )
        )
    }
}

@Composable
private fun ScopedTransportEffectsSection(viewModel: SettingsViewModel) {
    val transportEffect by viewModel.transportEffect.collectAsStateWithLifecycle()
    LaunchedEffect(transportEffect) {
        if (transportEffect == TransportEffect.ECHO || transportEffect == TransportEffect.REVERB) {
            viewModel.setTransportEffect(TransportEffect.OFF)
        }
    }
    TransportEffectsSectionContent(
        transportEffect = transportEffect,
        onTransportEffectChange = { viewModel.setTransportEffect(it) }
    )
}

@Composable
private fun TransportEffectsSectionContent(
    transportEffect: TransportEffect,
    onTransportEffectChange: (TransportEffect) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader(stringResource(R.string.transition_transport_heading))
        SettingsGroupCard(
            items = listOf(
                {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Pause & Skip Effects",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.transition_transport_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
                        )

                        val transportEffects = remember {
                            listOf(
                                TransportEffect.OFF to "None",
                                TransportEffect.REWIND to "Rewind",
                                TransportEffect.TAPE_STOP to "Tape Stop",
                                TransportEffect.FILTER to "Filter"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            transportEffects.forEach { (effect, label) ->
                                val isSelected = (transportEffect == effect)
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTransportEffectChange(effect)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        val effectDescription = when (transportEffect) {
                            TransportEffect.OFF -> "Normal playback pause with a gentle, click-free audio fade out."
                            TransportEffect.REWIND -> "Classic DJ vinyl rewind spin-back effect when pausing or skipping."
                            TransportEffect.TAPE_STOP -> "Analog tape motor brake and pitch drop when pausing."
                            TransportEffect.FILTER -> "Smooth resonant low-pass filter sweep down on pause."
                            else -> "Smooth audio fade out when pausing or skipping."
                        }

                        AnimatedContent(
                            targetState = effectDescription,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "transportEffectDesc"
                        ) { desc ->
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                }
            )
        )
    }
}

/**
 * Dedicated AutoMix & Transitions Settings Screen.
 * Fully built with Material 3 Expressive standards.
 */
@Composable
fun CrossmixSettingsScreen(
    navController: NavController,
    transitionMode: CrossmixMode,
    onTransitionModeChange: (CrossmixMode) -> Unit,
    crossfadeDuration: Float,
    onCrossfadeDurationChange: (Float) -> Unit,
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
    isBitPerfect: Boolean
) {
    // Ensure deprecated transport effects (Echo, Reverb) fall back to OFF
    LaunchedEffect(transportEffect) {
        if (transportEffect == TransportEffect.ECHO || transportEffect == TransportEffect.REVERB) {
            onTransportEffectChange(TransportEffect.OFF)
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.transition_title),
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp)
        ) {
            if (isBitPerfect) {
                item(key = "bit_perfect_banner", contentType = "bit_perfect_banner") {
                    CrossmixBitPerfectWarningBanner()
                }
            }
            item(key = "explainer_card", contentType = "explainer_card") {
                CrossmixExplainerCard()
            }
            item(key = "transition_mode", contentType = "transition_mode") {
                TransitionModeSectionContent(
                    transitionMode = transitionMode,
                    onTransitionModeChange = onTransitionModeChange
                )
            }
            item(key = "manual_crossfade_length", contentType = "manual_crossfade_length") {
                CrossfadeLengthSectionContent(
                    visible = transitionMode == CrossmixMode.MANUAL_CROSSFADE,
                    crossfadeDuration = crossfadeDuration,
                    onCrossfadeDurationChange = onCrossfadeDurationChange
                )
            }
            item(key = "automix_controls", contentType = "automix_controls") {
                AutoMixControlsSectionContent(
                    visible = transitionMode == CrossmixMode.CROSSMIX,
                    crossmixStyle = crossmixStyle,
                    onCrossmixStyleChange = onCrossmixStyleChange,
                    crossmixLength = crossmixLength,
                    onCrossmixLengthChange = onCrossmixLengthChange,
                    crossmixTempoMatch = crossmixTempoMatch,
                    onCrossmixTempoMatchChange = onCrossmixTempoMatchChange,
                    crossmixAlwaysMix = crossmixAlwaysMix,
                    onCrossmixAlwaysMixChange = onCrossmixAlwaysMixChange,
                    crossmixStunts = crossmixStunts,
                    onCrossmixStuntsChange = onCrossmixStuntsChange
                )
            }
            item(key = "album_playback", contentType = "album_playback") {
                GaplessPlaybackSectionContent(
                    crossfadeGapless = crossfadeGapless,
                    onCrossfadeGaplessChange = onCrossfadeGaplessChange
                )
            }
            item(key = "transport_transitions", contentType = "transport_transitions") {
                TransportEffectsSectionContent(
                    transportEffect = transportEffect,
                    onTransportEffectChange = onTransportEffectChange
                )
            }
        }
    }
}
