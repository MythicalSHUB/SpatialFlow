@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.domain.error.onFailure
import com.codetrio.spatialflow.domain.error.toUiText
import com.codetrio.spatialflow.ui.SettingsViewModel
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.util.DeviceHapticCapabilities
import com.codetrio.spatialflow.util.PlayerHapticManager
import kotlin.math.abs

@Composable
private fun rememberSystemPowerSaveMode(): Boolean {
    val context = LocalContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    var isPowerSave by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }
    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                isPowerSave = powerManager?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return isPowerSave
}

@Composable
fun HapticsScreen(
    navController: NavController,
    viewModel: SettingsViewModel
) {
    SettingsScaffold(
        title = "Haptics",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "device_capabilities", contentType = "device_capabilities") {
                ScopedHapticsDeviceCapabilitiesSection(viewModel = viewModel)
            }

            item(key = "music_haptics_engine", contentType = "music_haptics_engine") {
                ScopedMusicHapticsEngineSection(viewModel = viewModel)
            }

            item(key = "touch_and_power", contentType = "touch_and_power") {
                ScopedTouchAndPowerSection(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ScopedHapticsDeviceCapabilitiesSection(viewModel: SettingsViewModel) {
    val hasHaptics by viewModel.hasHapticsState.collectAsStateWithLifecycle()
    val batterySaverEnabled by viewModel.hapticBatterySaver.collectAsStateWithLifecycle()
    val isPowerSaveActive = rememberSystemPowerSaveMode()
    HapticsDeviceCapabilitiesSection(
        hasHaptics = hasHaptics,
        isBlockedByBatterySaver = isPowerSaveActive && batterySaverEnabled
    )
}

@Composable
private fun HapticsDeviceCapabilitiesSection(
    hasHaptics: Boolean,
    isBlockedByBatterySaver: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasRecordAudioPermission by remember(context) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasRecordAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val recordAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRecordAudioPermission = granted
        if (granted) {
            com.codetrio.spatialflow.service.AudioPlaybackService.currentInstance?.syncVisualizerTap()
        }
    }
    val capabilities by produceState<DeviceHapticCapabilities?>(initialValue = null, hasHaptics) {
        value = if (hasHaptics) PlayerHapticManager.getDeviceCapabilitiesAsync(context) else null
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Hardware & Live Test")
        SettingsGroupCard(buildList {
            if (!hasHaptics) {
                add { HapticsNotSupported() }
            } else {
                val caps = capabilities
                if (caps == null) {
                    add {
                        CapabilityInfoRow(
                            title = "Haptic Actuator",
                            description = "Detecting device haptic hardware capabilities…",
                            badgeText = "Checking",
                            isSuccess = false,
                            icon = Icons.Rounded.Vibration
                        )
                    }
                } else {
                    add {
                        CapabilityInfoRow(
                            title = "Haptic Actuator",
                            description = if (caps.isLraActuator) {
                                if (!caps.resonantFrequencyHz.isNaN() && caps.resonantFrequencyHz > 0f) {
                                    "Linear Resonant Actuator (LRA) — Tuned at ${caps.resonantFrequencyHz.toInt()} Hz"
                                } else {
                                    "Linear Resonant Actuator (LRA) — Crisp native tactile motor"
                                }
                            } else {
                                "Eccentric Rotating Mass (ERM) — Standard rotational motor"
                            },
                            badgeText = if (caps.isLraActuator) {
                                if (!caps.resonantFrequencyHz.isNaN() && caps.resonantFrequencyHz > 0f) {
                                    "${caps.resonantFrequencyHz.toInt()} Hz LRA"
                                } else "LRA"
                            } else "ERM",
                            isSuccess = caps.isLraActuator,
                            icon = Icons.Rounded.Vibration
                        )
                    }
                    add {
                        CapabilityInfoRow(
                            title = "Native Output Pipeline",
                            description = buildString {
                                append(if (caps.hasAmplitudeControl) "256-level amplitude" else "Fixed pulse")
                                append(" • ")
                                append(
                                    when {
                                        caps.supportsCompositionPrimitives -> "Primitives (${caps.supportedPrimitivesList.joinToString(", ")})"
                                        caps.supportsWaveforms -> "Dynamic waveforms"
                                        else -> "Timed pulses"
                                    }
                                )
                            },
                            badgeText = if (caps.supportsCompositionPrimitives) "Primitives" else if (caps.hasAmplitudeControl) "Waveforms" else "Legacy",
                            isSuccess = caps.hasAmplitudeControl || caps.supportsCompositionPrimitives,
                            icon = Icons.Rounded.Sensors
                        )
                    }
                    add {
                        CapabilityInfoRow(
                            title = "Audio Session Tap (Post-EQ)",
                            description = if (hasRecordAudioPermission) {
                                "Active — captures post-EQ & BassBoost audio directly from the mixer"
                            } else {
                                "Tap to grant permission for stronger post-EQ & BassBoost kick sensing"
                            },
                            badgeText = if (hasRecordAudioPermission) "Active" else "Grant",
                            isSuccess = hasRecordAudioPermission,
                            icon = Icons.Rounded.Mic,
                            modifier = if (!hasRecordAudioPermission) {
                                Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable { recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                            } else {
                                Modifier.heightIn(min = 48.dp)
                            }
                        )
                    }
                    add {
                        HapticTestBenchRow(isBlockedByBatterySaver = isBlockedByBatterySaver)
                    }
                }
            }
        })
    }
}

@Composable
private fun ScopedMusicHapticsEngineSection(viewModel: SettingsViewModel) {
    val hasHaptics by viewModel.hasHapticsState.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val vibrationStrength by viewModel.vibrationStrength.collectAsStateWithLifecycle()
    val hapticAudioMode by viewModel.hapticAudioMode.collectAsStateWithLifecycle()
    val hapticPunchBoost by viewModel.hapticPunchBoost.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Music Haptics")
        SettingsGroupCard(listOf(
            {
                HapticToggleRow(
                    title = "Music Haptics",
                    subtitle = "Synchronize native tactile vibrations with playing music",
                    checked = hapticsEnabled,
                    onToggle = { viewModel.setHapticsEnabled(it) },
                    enabled = hasHaptics,
                    icon = Icons.Rounded.MusicNote
                )
            },
            {
                VibrationStrengthRow(
                    value = vibrationStrength,
                    onValueChange = { viewModel.setVibrationStrength(it) },
                    enabled = hasHaptics && hapticsEnabled
                )
            },
            {
                FrequencyFocusRow(
                    selectedMode = hapticAudioMode,
                    onModeSelected = { viewModel.setHapticAudioMode(it) },
                    enabled = hasHaptics && hapticsEnabled
                )
            },
            {
                HapticToggleRow(
                    title = "Kick Punch Boost",
                    subtitle = "Drives kick transients with heavy LRA thuds instead of subtle scaling",
                    checked = hapticPunchBoost,
                    onToggle = { viewModel.setHapticPunchBoost(it) },
                    enabled = hasHaptics && hapticsEnabled,
                    icon = Icons.Rounded.Bolt
                )
            }
        ))
    }
}

@Composable
private fun ScopedTouchAndPowerSection(viewModel: SettingsViewModel) {
    val hasHaptics by viewModel.hasHapticsState.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val hapticUiFeedback by viewModel.hapticUiFeedback.collectAsStateWithLifecycle()
    val hapticPlayPause by viewModel.hapticPlayPause.collectAsStateWithLifecycle()
    val hapticSliderTicks by viewModel.hapticSliderTicks.collectAsStateWithLifecycle()
    val hapticFavorite by viewModel.hapticFavorite.collectAsStateWithLifecycle()
    val hapticQueue by viewModel.hapticQueue.collectAsStateWithLifecycle()
    val hapticPauseInBackground by viewModel.hapticPauseInBackground.collectAsStateWithLifecycle()
    val hapticBatterySaver by viewModel.hapticBatterySaver.collectAsStateWithLifecycle()
    val isPowerSaveActive = rememberSystemPowerSaveMode()

    val granularUiFeedbackToggles = listOf(
        GranularHapticToggle(
            title = "Play / Pause Haptic",
            subtitle = "Crisp mechanical tick when playing, pausing, or skipping tracks",
            checked = hapticPlayPause,
            onToggle = { viewModel.setHapticPlayPause(it) },
            icon = Icons.Rounded.PlayArrow
        ),
        GranularHapticToggle(
            title = "Slider & Seeking Detents",
            subtitle = "Fine haptic notches while scrubbing progress bars and sliders",
            checked = hapticSliderTicks,
            onToggle = { viewModel.setHapticSliderTicks(it) },
            icon = Icons.Rounded.FastForward
        ),
        GranularHapticToggle(
            title = "Heart / Favorite Haptic",
            subtitle = "Expressive pulse when liking or favoriting songs and playlists",
            checked = hapticFavorite,
            onToggle = { viewModel.setHapticFavorite(it) },
            icon = Icons.Rounded.Favorite
        ),
        GranularHapticToggle(
            title = "Queue Reordering Haptic",
            subtitle = "Tactile detent when dragging, reordering, or managing queue items",
            checked = hapticQueue,
            onToggle = { viewModel.setHapticQueue(it) },
            icon = Icons.AutoMirrored.Rounded.QueueMusic
        )
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Touch & Power")
        SettingsGroupCard(listOf(
            {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HapticToggleRow(
                        title = "UI Touch Feedback",
                        subtitle = "Subtle detents and clicks on player controls, sliders, queue and favorites",
                        checked = hapticUiFeedback,
                        onToggle = { viewModel.setHapticUiFeedback(it) },
                        enabled = hasHaptics && hapticsEnabled,
                        icon = Icons.Rounded.Tune
                    )
                    AnimatedVisibility(
                        visible = hapticUiFeedback,
                        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                        exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                            Column(modifier = Modifier.padding(start = 12.dp)) {
                                granularUiFeedbackToggles.forEach { toggle ->
                                    HapticToggleRow(
                                        title = toggle.title,
                                        subtitle = toggle.subtitle,
                                        checked = toggle.checked,
                                        onToggle = toggle.onToggle,
                                        enabled = hasHaptics && hapticsEnabled && hapticUiFeedback,
                                        icon = toggle.icon
                                    )
                                }
                            }
                        }
                    }
                }
            },
            {
                HapticToggleRow(
                    title = "Pause in Background",
                    subtitle = "Pause music haptics when app is backgrounded or screen is off",
                    checked = hapticPauseInBackground,
                    onToggle = { viewModel.setHapticPauseInBackground(it) },
                    enabled = hasHaptics,
                    icon = Icons.Rounded.PhoneAndroid
                )
            },
            {
                HapticToggleRow(
                    title = "Battery Saver Integration",
                    subtitle = if (isPowerSaveActive && hapticBatterySaver) {
                        "Android Battery Saver is active — haptics are paused"
                    } else {
                        "Automatically pause haptics when Android Battery Saver is active"
                    },
                    checked = hapticBatterySaver,
                    onToggle = { viewModel.setHapticBatterySaver(it) },
                    enabled = hasHaptics,
                    icon = Icons.Rounded.DataSaverOn
                )
            }
        ))
    }
}

private data class GranularHapticToggle(
    val title: String,
    val subtitle: String,
    val checked: Boolean,
    val onToggle: (Boolean) -> Unit,
    val icon: ImageVector
)

@Composable
fun CapabilityInfoRow(
    title: String,
    description: String,
    badgeText: String,
    isSuccess: Boolean,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    ListItem(
        modifier = modifier,
        leadingContent = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        headlineContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
        },
        supportingContent = {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSuccess) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (isSuccess) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun HapticTestBenchRow(isBlockedByBatterySaver: Boolean = false) {
    val context = LocalContext.current
    val view = LocalView.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Live Haptic Test Bench",
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            text = if (isBlockedByBatterySaver) {
                "Paused while Android Battery Saver is active — disable Battery Saver Integration below to preview"
            } else {
                "Previews drive your device's OEM haptic motor and waveform engine at current strength & punch settings"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (isBlockedByBatterySaver) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val reportFailure: (com.codetrio.spatialflow.domain.error.EmptyResult<com.codetrio.spatialflow.domain.error.HapticError>) -> Unit = { result ->
                result.onFailure { err ->
                    SnackbarController.showMessage(err.toUiText().asString(context))
                }
            }
            FilledTonalButton(
                onClick = { reportFailure(PlayerHapticManager.triggerTestKick(context, view)) },
                enabled = !isBlockedByBatterySaver,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Kick", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            FilledTonalButton(
                onClick = { reportFailure(PlayerHapticManager.triggerTestBeatPattern(context, view)) },
                enabled = !isBlockedByBatterySaver,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Beat Groove", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            FilledTonalButton(
                onClick = { reportFailure(PlayerHapticManager.triggerTestSliderTick(context, view)) },
                enabled = !isBlockedByBatterySaver,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Detent", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
fun FrequencyFocusRow(
    selectedMode: String,
    onModeSelected: (String) -> Unit,
    enabled: Boolean
) {
    val modes = listOf(
        "full" to "Full Mix",
        "beats" to "Beats Only",
        "subbass" to "Sub-Bass"
    )
    val alphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = SmoothSpring,
        label = "frequency_focus_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = alphaState.value }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = "Audio Frequency Focus",
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Text(
            text = when (selectedMode) {
                "beats" -> "Beats Only: Haptics motor primitives only (no vibration hum)"
                "subbass" -> "Sub-Bass: Continuous vibration only (no discrete primitives)"
                else -> "Full Mix: Haptics motor (all 8 primitives) + continuous vibration"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 40.dp)
                .padding(bottom = 12.dp)
        )

        val selectedOption = modes.firstOrNull { it.first == selectedMode } ?: modes[0]

        ExpressiveConnectedButtonGroup(
            items = modes,
            selectedItem = selectedOption,
            onItemSelected = { if (enabled) onModeSelected(it.first) },
            buttonHeight = 48.dp,
            modifier = Modifier.fillMaxWidth()
        ) { (_, label), checked ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
fun HapticToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    enabled: Boolean,
    icon: ImageVector? = null
) {
    val alphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = SmoothSpring,
        label = "haptic_row_alpha"
    )

    ListItem(
        leadingContent = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { alpha = alphaState.value }
                )
            }
        },
        headlineContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.graphicsLayer { alpha = alphaState.value }
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { alpha = alphaState.value }
            )
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onToggle,
                enabled = enabled
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun HapticsNotSupported() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.settings_haptics_not_supported),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
fun VibrationStrengthRow(
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean
) {
    val context = LocalContext.current
    var lastTickValue by remember { mutableFloatStateOf(value) }
    val alphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = SmoothSpring,
        label = "haptic_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = alphaState.value }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Vibration,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.setting_vibration_strength),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Text(
                    text = "${value.toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Slider(
            value = value.coerceIn(0f, 100f),
            onValueChange = { newVal ->
                onValueChange(newVal)
                if (abs(newVal - lastTickValue) >= 10f) {
                    lastTickValue = newVal
                    PlayerHapticManager.triggerSliderTick(context)
                }
            },
            enabled = enabled,
            valueRange = 0f..100f,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
