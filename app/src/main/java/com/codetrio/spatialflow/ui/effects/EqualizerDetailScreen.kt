@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.codetrio.spatialflow.ui.effects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.audio.autoeq.AutoEqRepository
import com.codetrio.spatialflow.audio.dsp.AutoEqCatalogEntry
import com.codetrio.spatialflow.audio.dsp.AutoEqProfile
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.audio.dsp.EqFilterType
import com.codetrio.spatialflow.audio.dsp.EqMode
import com.codetrio.spatialflow.audio.dsp.EqPreset
import com.codetrio.spatialflow.audio.dsp.EqualizerDefaults
import com.codetrio.spatialflow.audio.dsp.ParametricBand
import com.codetrio.spatialflow.ui.ExpressiveSwitch
import com.codetrio.spatialflow.ui.ResponsiveSlider
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

@Composable
fun EqualizerDetailRoute(
    viewModel: PlayerSharedViewModel,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit
) {
    val state by viewModel.effectsState.collectAsStateWithLifecycle()
    val isLocked by viewModel.isEffectsLockedByBitPerfect.collectAsStateWithLifecycle()
    EqualizerDetailScreen(
        state = state,
        isLockedByBitPerfect = isLocked,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings,
        onEqToggle = viewModel::setEqualizerEnabled,
        onModeChange = viewModel::setEqMode,
        onPreampChange = viewModel::setEqPreamp,
        onBand10Change = viewModel::setEqBand10,
        onBand20Change = viewModel::setEqBand20,
        onParametricBandChange = viewModel::updateParametricBand,
        onApplyPreset = viewModel::applyEqPreset,
        onSaveCustomPreset = viewModel::saveCustomEqPreset,
        onDeleteCustomPreset = viewModel::deleteCustomEqPreset,
        onApplyAutoEq = viewModel::applyAutoEqProfile,
        onAutoEqToggle = viewModel::setAutoEqEnabled,
        onAutoEqStrengthChange = viewModel::setAutoEqStrength,
        onClearAutoEq = viewModel::clearAutoEq
    )
}

@Composable
fun EqualizerDetailScreen(
    state: EffectsSettingsState,
    isLockedByBitPerfect: Boolean,
    onNavigateUp: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onEqToggle: (Boolean) -> Unit,
    onModeChange: (EqMode) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBand10Change: (Int, Float) -> Unit,
    onBand20Change: (Int, Float) -> Unit,
    onParametricBandChange: (ParametricBand) -> Unit,
    onApplyPreset: (EqPreset) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onApplyAutoEq: (AutoEqProfile) -> Unit,
    onAutoEqToggle: (Boolean) -> Unit,
    onAutoEqStrengthChange: (Float) -> Unit,
    onClearAutoEq: () -> Unit
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var showAutoEqSheet by remember { mutableStateOf(false) }
    var selectedParametricIdx by remember { mutableIntStateOf(0) }

    EffectsBitPerfectLockScaffold(
        title = "Equalizer & AutoEQ",
        subtitle = "${state.eqMode.label} • 64-bit RBJ Filters",
        isLockedByBitPerfect = isLockedByBitPerfect,
        onNavigateUp = onNavigateUp,
        onOpenAudioSettings = onOpenAudioSettings
    ) { innerPadding, interactionEnabled ->
        val active = interactionEnabled && state.masterEnabled
        val eqControlsEnabled = active && state.isEqualizerEnabled

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = innerPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(EffectsSegmentedGap)
        ) {
            // Main EQ Card (segment 0 of 2)
            Surface(
                shape = effectsSegmentedShape(0, 2),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    EffectSectionHeader(
                        title = "Precision Equalizer",
                        subtitle = "Zero-dropout 10/20-band graphic & parametric EQ",
                        badge = if (state.isEqualizerEnabled) state.eqMode.label else "Off",
                        checked = state.isEqualizerEnabled,
                        interactionEnabled = active,
                        onCheckedChange = onEqToggle
                    )

                    EffectCardBody {
                        // Connected M3 Expressive ButtonGroup mode switch
                        val modes = EqMode.entries
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            modes.forEachIndexed { idx, mode ->
                                val selected = state.eqMode == mode
                                ToggleButton(
                                    checked = selected,
                                    onCheckedChange = { if (it) onModeChange(mode) },
                                    enabled = active,
                                    shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                    colors = ToggleButtonDefaults.toggleButtonColors(
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Exact real-time combined EQ + AutoEQ + Enhancers frequency curve
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            EqResponseCurveCanvas(
                                settings = state,
                                active = eqControlsEnabled || (active && state.isAutoEqEnabled),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                        }

                        // Presets strip + Save Custom
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { showSaveDialog = true },
                                enabled = active,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save", style = MaterialTheme.typography.labelMedium)
                            }
                            for (preset in state.customPresets) {
                                val selected = state.activePresetId == preset.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { onApplyPreset(preset) },
                                    enabled = active,
                                    label = { Text(preset.name) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${preset.name}",
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable(enabled = active) { onDeleteCustomPreset(preset.id) }
                                        )
                                    }
                                )
                            }
                            for (preset in EqualizerDefaults.BuiltInPresets) {
                                FilterChip(
                                    selected = state.activePresetId == preset.id,
                                    onClick = { onApplyPreset(preset) },
                                    enabled = active,
                                    label = { Text(preset.name) }
                                )
                            }
                        }

                        // Preamp
                        EffectLabeledSlider(
                            label = "Preamp",
                            valueText = String.format(Locale.US, "%+.1f dB", state.eqPreampDb),
                            value = state.eqPreampDb,
                            valueRange = -12f..12f,
                            enabled = eqControlsEnabled,
                            onValueChange = onPreampChange
                        )

                        // Band Rack
                        when (state.eqMode) {
                            EqMode.GRAPHIC_10 -> GraphicBandRack(
                                labels = EqualizerDefaults.ISO_10_LABELS,
                                values = state.bands10,
                                enabled = eqControlsEnabled,
                                compact = false,
                                onValueChange = onBand10Change
                            )
                            EqMode.GRAPHIC_20 -> GraphicBandRack(
                                labels = EqualizerDefaults.ISO_20_LABELS,
                                values = state.bands20,
                                enabled = eqControlsEnabled,
                                compact = true,
                                onValueChange = onBand20Change
                            )
                            EqMode.PARAMETRIC -> ParametricBandEditor(
                                bands = state.parametricBands,
                                selectedIndex = selectedParametricIdx.coerceIn(0, (state.parametricBands.size - 1).coerceAtLeast(0)),
                                enabled = eqControlsEnabled,
                                onSelectBand = { selectedParametricIdx = it },
                                onUpdateBand = onParametricBandChange
                            )
                        }
                    }
                }
            }

            // AutoEQ Headphone Compensation Card (segment 1 of 2)
            Surface(
                shape = effectsSegmentedShape(1, 2),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    EffectSectionHeader(
                        title = "AutoEQ Compensation",
                        subtitle = if (state.autoEqProfileName.isNotBlank()) state.autoEqProfileName else "Harman target headphone correction",
                        badge = if (state.isAutoEqEnabled) "${(state.autoEqStrength * 100).toInt()}%" else "Off",
                        checked = state.isAutoEqEnabled,
                        interactionEnabled = active && state.autoEqBands.isNotEmpty(),
                        onCheckedChange = onAutoEqToggle
                    )
                    EffectCardBody {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showAutoEqSheet = true },
                                enabled = active,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.autoEqProfileName.isBlank()) "Choose Headphone" else "Change Profile",
                                    maxLines = 1
                                )
                            }
                            if (state.autoEqBands.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onClearAutoEq,
                                    enabled = active,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                        EffectLabeledSlider(
                            label = "Compensation Mix",
                            valueText = "${(state.autoEqStrength * 100).toInt()}%",
                            value = state.autoEqStrength,
                            valueRange = 0f..1.5f,
                            enabled = active && state.isAutoEqEnabled && state.autoEqBands.isNotEmpty(),
                            onValueChange = onAutoEqStrengthChange
                        )
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SaveCustomPresetDialog(
            onDismiss = { showSaveDialog = false },
            onSave = { name ->
                onSaveCustomPreset(name)
                showSaveDialog = false
            }
        )
    }

    if (showAutoEqSheet) {
        AutoEqPickerBottomSheet(
            selectedProfileId = state.autoEqProfileId,
            onDismiss = { showAutoEqSheet = false },
            onSelect = { profile ->
                onApplyAutoEq(profile)
                showAutoEqSheet = false
            }
        )
    }
}

@Composable
private fun GraphicBandRack(
    labels: List<String>,
    values: List<Float>,
    enabled: Boolean,
    compact: Boolean,
    onValueChange: (Int, Float) -> Unit
) {
    val itemWidth = if (compact) 46.dp else 52.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val v = values.getOrElse(index) { 0f }
            Column(
                modifier = Modifier
                    .width(itemWidth)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (v > 0.05f) "+${v.toInt()}" else "${v.toInt()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                FastEqVerticalSlider(
                    value = v,
                    onValueChange = { onValueChange(index, it) },
                    valueRange = -12f..12f,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Draw-phase optimized vertical EQ slider: reads animated value strictly inside `Canvas`,
 * preventing parent column recompositions during continuous dragging.
 */
@Composable
private fun FastEqVerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var localValue by remember { mutableFloatStateOf(value.coerceIn(valueRange)) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(value, isDragging) {
        if (!isDragging) {
            localValue = value.coerceIn(valueRange)
        }
    }

    val animatedState = animateFloatAsState(
        targetValue = localValue,
        animationSpec = if (isDragging) snap() else spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "fast_eq_val"
    )
    val scaleState = animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "fast_eq_scale"
    )

    val activeColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val zeroMarkerColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val disabledColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)

    Box(
        modifier = modifier
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val span = valueRange.endInclusive - valueRange.start
                        val frac = (1f - (offset.y / size.height)).coerceIn(0f, 1f)
                        val next = valueRange.start + frac * span
                        if ((localValue <= 0f && next > 0f) || (localValue >= 0f && next < 0f)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        localValue = next
                        onValueChange(next)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val span = valueRange.endInclusive - valueRange.start
                        val frac = (1f - (change.position.y / size.height)).coerceIn(0f, 1f)
                        val next = valueRange.start + frac * span
                        if ((localValue < 0f && next >= 0f) || (localValue > 0f && next <= 0f)) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        localValue = next
                        onValueChange(next)
                    }
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val span = valueRange.endInclusive - valueRange.start
                    val frac = (1f - (offset.y / size.height)).coerceIn(0f, 1f)
                    val next = valueRange.start + frac * span
                    localValue = next
                    onValueChange(next)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val totalRange = valueRange.endInclusive - valueRange.start
            val norm = ((animatedState.value - valueRange.start) / totalRange).coerceIn(0f, 1f)
            val zeroFrac = ((0f - valueRange.start) / totalRange).coerceIn(0f, 1f)
            val scale = scaleState.value

            val cx = size.width * 0.5f
            val h = size.height
            val trackW = 10.dp.toPx()
            val zeroY = h * (1f - zeroFrac)
            val curY = h * (1f - norm)
            val fg = if (enabled) activeColor else disabledColor
            val bg = if (enabled) trackColor else disabledColor.copy(alpha = 0.16f)

            drawRoundRect(bg, Offset(cx - trackW * 0.5f, 0f), Size(trackW, h), CornerRadius(trackW * 0.5f))
            val fillH = abs(curY - zeroY)
            if (fillH > 0.5f) {
                drawRoundRect(fg, Offset(cx - trackW * 0.5f, minOf(zeroY, curY)), Size(trackW, fillH), CornerRadius(trackW * 0.5f))
            }
            drawRoundRect(if (enabled) zeroMarkerColor else disabledColor, Offset(cx - 5.dp.toPx(), zeroY - 1.dp.toPx()), Size(10.dp.toPx(), 2.dp.toPx()), CornerRadius(1.dp.toPx()))
            val thumbW = 24.dp.toPx() * scale
            val thumbH = 7.dp.toPx() * scale
            drawRoundRect(fg, Offset(cx - thumbW * 0.5f, curY - thumbH * 0.5f), Size(thumbW, thumbH), CornerRadius(thumbH * 0.5f))
            drawRoundRect(if (enabled) onPrimaryColor else trackColor, Offset(cx - 5.dp.toPx(), curY - 1.dp.toPx()), Size(10.dp.toPx(), 2.dp.toPx()), CornerRadius(1.dp.toPx()))
        }
    }
}

@Composable
private fun ParametricBandEditor(
    bands: List<ParametricBand>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelectBand: (Int) -> Unit,
    onUpdateBand: (ParametricBand) -> Unit
) {
    if (bands.isEmpty()) return
    val activeBand = bands.getOrElse(selectedIndex) { bands.first() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            bands.forEachIndexed { idx, band ->
                val freqLabel = if (band.freqHz >= 1000f) String.format(Locale.US, "%.1fk", band.freqHz / 1000f) else "${band.freqHz.toInt()}"
                FilterChip(
                    selected = idx == selectedIndex,
                    onClick = { onSelectBand(idx) },
                    enabled = enabled,
                    label = { Text("B${idx + 1} $freqLabel") }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Band ${activeBand.index + 1} • ${activeBand.type.name.replace('_', ' ')}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            ExpressiveSwitch(
                checked = activeBand.enabled,
                onCheckedChange = { onUpdateBand(activeBand.copy(enabled = it)) },
                enabled = enabled
            )
        }

        val types = listOf(EqFilterType.LOW_SHELF, EqFilterType.PEAKING, EqFilterType.HIGH_SHELF)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            types.forEachIndexed { idx, type ->
                ToggleButton(
                    checked = activeBand.type == type,
                    onCheckedChange = { if (it) onUpdateBand(activeBand.copy(type = type)) },
                    enabled = enabled,
                    shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        types.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text(
                        text = when (type) {
                            EqFilterType.LOW_SHELF -> "Low Shelf"
                            EqFilterType.HIGH_SHELF -> "High Shelf"
                            else -> "Peak"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        EffectLabeledSlider(
            label = "Frequency",
            valueText = if (activeBand.freqHz >= 1000f) String.format(Locale.US, "%.2f kHz", activeBand.freqHz / 1000f) else "${activeBand.freqHz.toInt()} Hz",
            value = activeBand.freqHz,
            valueRange = 20f..20000f,
            enabled = enabled && activeBand.enabled,
            onValueChange = { onUpdateBand(activeBand.copy(freqHz = it)) }
        )
        EffectLabeledSlider(
            label = "Gain",
            valueText = String.format(Locale.US, "%+.1f dB", activeBand.gainDb),
            value = activeBand.gainDb,
            valueRange = -12f..12f,
            enabled = enabled && activeBand.enabled,
            onValueChange = { onUpdateBand(activeBand.copy(gainDb = it)) }
        )
        EffectLabeledSlider(
            label = "Bandwidth (Q)",
            valueText = String.format(Locale.US, "%.2f", activeBand.q),
            value = activeBand.q,
            valueRange = 0.25f..10f,
            enabled = enabled && activeBand.enabled,
            onValueChange = { onUpdateBand(activeBand.copy(q = it)) }
        )
    }
}

@Composable
private fun SaveCustomPresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Custom Preset") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(32) },
                label = { Text("Preset name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().imePadding()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private enum class AutoEqFilterTab(val label: String) {
    ALL("All"),
    SAVED("Saved"),
    OVER_EAR("Over-Ear"),
    IN_EAR("In-Ear"),
    EARBUDS("Earbuds")
}

private sealed interface AutoEqPickerRow {
    val rowKey: String
    val contentType: String

    data class Local(val profile: AutoEqProfile, val isSaved: Boolean) : AutoEqPickerRow {
        override val rowKey: String get() = "${if (isSaved) "s" else "b"}_${profile.id}"
        override val contentType: String get() = if (isSaved) "autoeq_saved" else "autoeq_bundled"
    }

    data class Online(val entry: AutoEqCatalogEntry) : AutoEqPickerRow {
        override val rowKey: String get() = "o_${entry.id}"
        override val contentType: String get() = "autoeq_online"
    }

    data class Footer(val text: String) : AutoEqPickerRow {
        override val rowKey: String get() = "footer_hint"
        override val contentType: String get() = "autoeq_footer"
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun AutoEqPickerBottomSheet(
    selectedProfileId: String?,
    onDismiss: () -> Unit,
    onSelect: (AutoEqProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelect)

    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf(AutoEqFilterTab.ALL) }
    var isImporting by remember { mutableStateOf(false) }
    var isLoadingIndex by remember { mutableStateOf(true) }
    var isOfflineFallback by remember { mutableStateOf(false) }
    var downloadingEntryId by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    var savedProfiles by remember { mutableStateOf<List<AutoEqProfile>>(emptyList()) }
    var bundledProfiles by remember { mutableStateOf<List<AutoEqProfile>>(emptyList()) }
    var onlineIndex by remember { mutableStateOf<List<AutoEqCatalogEntry>>(emptyList()) }
    var displayedRows by remember { mutableStateOf<List<AutoEqPickerRow>>(emptyList()) }

    fun refreshOnlineIndex(force: Boolean) {
        scope.launch {
            isLoadingIndex = true
            val res = AutoEqRepository.loadOnlineIndex(context, forceRefresh = force)
            onlineIndex = res.entries
            isOfflineFallback = res.isOfflineFallback
            isLoadingIndex = false
        }
    }

    LaunchedEffect(context) {
        savedProfiles = AutoEqRepository.loadSavedProfiles(context)
        bundledProfiles = AutoEqRepository.loadBuiltInProfiles(context)
        refreshOnlineIndex(force = false)
    }

    // 150 ms debounced off-main ranking/filtering against precomputed searchKey & sourceRank
    LaunchedEffect(savedProfiles, bundledProfiles, onlineIndex, activeTab) {
        snapshotFlow { query }
            .debounce(150L)
            .distinctUntilChanged()
            .collectLatest { rawQuery ->
                val computed = withContext(Dispatchers.Default) {
                    buildPickerRows(
                        query = rawQuery,
                        tab = activeTab,
                        saved = savedProfiles,
                        bundled = bundledProfiles,
                        online = onlineIndex
                    )
                }
                displayedRows = computed
            }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            isImporting = true
            scope.launch {
                val parsed = AutoEqRepository.importProfileFromUri(context, uri)
                isImporting = false
                if (parsed != null) {
                    savedProfiles = AutoEqRepository.loadSavedProfiles(context)
                    latestOnSelect(parsed)
                } else {
                    SnackbarController.showMessage("Could not parse AutoEQ file (max 2 MB, ParametricEQ or GraphicEQ .txt)")
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            downloadJob?.cancel()
            onDismiss()
        },
        sheetMaxWidth = 600.dp,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            val listHeight = (maxHeight * 0.56f).coerceIn(260.dp, 460.dp)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AutoEQ Profiles",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        val countText = if (onlineIndex.isNotEmpty()) {
                            "${onlineIndex.size + bundledProfiles.size + savedProfiles.size} models available"
                        } else {
                            "${bundledProfiles.size + savedProfiles.size} offline models"
                        }
                        Text(
                            text = countText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { refreshOnlineIndex(force = true) },
                        enabled = !isLoadingIndex,
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh online AutoEQ catalog")
                    }
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("text/*")) },
                        shapes = ButtonDefaults.shapes(),
                        enabled = !isImporting,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import .txt")
                    }
                }

                if (isImporting || isLoadingIndex || downloadingEntryId != null) {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (isOfflineFallback && !isLoadingIndex) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = if (onlineIndex.isNotEmpty()) {
                                    "Offline — showing cached catalog"
                                } else {
                                    "Offline — showing saved & built-in profiles"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                // Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (tab in AutoEqFilterTab.entries) {
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = {
                                Text(
                                    text = if (tab == AutoEqFilterTab.SAVED && savedProfiles.isNotEmpty()) {
                                        "${tab.label} (${savedProfiles.size})"
                                    } else {
                                        tab.label
                                    }
                                )
                            }
                        )
                    }
                }

                // Compact Material 3 Expressive pill search bar (48 dp target, zero boxy outline)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = if (query.isNotEmpty()) 0.dp else 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search headphones...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(listHeight),
                    verticalArrangement = Arrangement.spacedBy(EffectsSegmentedGap)
                ) {
                    itemsIndexed(
                        items = displayedRows,
                        key = { _, item -> item.rowKey },
                        contentType = { _, item -> item.contentType }
                    ) { index, row ->
                        when (row) {
                            is AutoEqPickerRow.Footer -> {
                                Text(
                                    text = row.text,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp)
                                )
                            }
                            is AutoEqPickerRow.Local -> {
                                val profile = row.profile
                                val isSelectedProvider = { profile.id == selectedProfileId }
                                val title = listOf(profile.brand, profile.name).filter { it.isNotBlank() }.joinToString(" ")
                                val sourceTag = profile.source.ifBlank { if (row.isSaved) "Saved" else "Bundled" }
                                val meta = buildString {
                                    append(profile.formFactor)
                                    append(" • ")
                                    append(sourceTag)
                                    if (profile.rig.isNotBlank()) append(" • ").append(profile.rig)
                                    append(" • ")
                                    append("${profile.bands.size} bands")
                                }
                                AutoEqRowItem(
                                    title = title,
                                    subtitle = meta,
                                    badge = if (row.isSaved) "Saved" else "Built-in",
                                    isSelected = isSelectedProvider,
                                    isDownloading = { false },
                                    showDelete = row.isSaved,
                                    shape = effectsSegmentedShape(index, displayedRows.size, outerDp = 22, innerDp = 6),
                                    onClick = { latestOnSelect(profile) },
                                    onDelete = {
                                        scope.launch {
                                            savedProfiles = AutoEqRepository.deleteSavedProfile(context, profile.id)
                                        }
                                    }
                                )
                            }
                            is AutoEqPickerRow.Online -> {
                                val entry = row.entry
                                val isSelectedProvider = { entry.id == selectedProfileId }
                                val isDownloadingProvider = { downloadingEntryId == entry.id }
                                val meta = buildString {
                                    append(entry.formFactor)
                                    append(" • ")
                                    append(entry.source)
                                    if (entry.rig.isNotBlank()) append(" on ").append(entry.rig)
                                }
                                AutoEqRowItem(
                                    title = entry.name,
                                    subtitle = meta,
                                    badge = "Online",
                                    isSelected = isSelectedProvider,
                                    isDownloading = isDownloadingProvider,
                                    showDelete = false,
                                    shape = effectsSegmentedShape(index, displayedRows.size, outerDp = 22, innerDp = 6),
                                    onClick = {
                                        downloadJob?.cancel()
                                        downloadingEntryId = entry.id
                                        downloadJob = scope.launch {
                                            val downloaded = AutoEqRepository.fetchOnlineProfile(context, entry)
                                            downloadingEntryId = null
                                            if (downloaded != null) {
                                                savedProfiles = AutoEqRepository.loadSavedProfiles(context)
                                                latestOnSelect(downloaded)
                                            } else {
                                                SnackbarController.showMessage("Failed to download ${entry.name}")
                                            }
                                        }
                                    },
                                    onDelete = {}
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoEqRowItem(
    title: String,
    subtitle: String,
    badge: String,
    isSelected: () -> Boolean,
    isDownloading: () -> Boolean,
    showDelete: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val selected = isSelected()
    val downloading = isDownloading()
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val titleColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val subColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .clickable(enabled = !downloading, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "$title, $badge. $subtitle"
                stateDescription = when {
                    downloading -> "Downloading"
                    selected -> "Active"
                    badge == "Saved" -> "Saved offline"
                    else -> "Available"
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = if (showDelete) 6.dp else 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = titleColor,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    maxLines = 1
                )
            }

            when {
                downloading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                }
                selected -> {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = titleColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                badge == "Online" -> {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                else -> {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = badge,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showDelete) {
                IconButton(
                    onClick = onDelete,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete $title",
                        tint = subColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

private fun buildPickerRows(
    query: String,
    tab: AutoEqFilterTab,
    saved: List<AutoEqProfile>,
    bundled: List<AutoEqProfile>,
    online: List<AutoEqCatalogEntry>
): List<AutoEqPickerRow> {
    val q = query.trim().lowercase(Locale.ROOT)
    val rows = ArrayList<AutoEqPickerRow>(220)
    val savedIds = HashSet<String>(saved.size * 2)

    fun matchesFormFactor(ff: String): Boolean = when (tab) {
        AutoEqFilterTab.ALL -> true
        AutoEqFilterTab.SAVED -> false
        AutoEqFilterTab.OVER_EAR -> ff.equals("Over-Ear", ignoreCase = true)
        AutoEqFilterTab.IN_EAR -> ff.equals("In-Ear", ignoreCase = true)
        AutoEqFilterTab.EARBUDS -> ff.equals("Earbuds", ignoreCase = true)
    }

    // 1. Saved / Imported profiles always shown first
    for (i in saved.indices) {
        val p = saved[i]
        savedIds.add(p.id)
        if (tab != AutoEqFilterTab.ALL && tab != AutoEqFilterTab.SAVED && !matchesFormFactor(p.formFactor)) continue
        if (q.isNotEmpty()) {
            val hay = "${p.brand} ${p.name} ${p.source} ${p.rig} ${p.formFactor}".lowercase(Locale.ROOT)
            if (!hay.contains(q)) continue
        }
        rows.add(AutoEqPickerRow.Local(p, isSaved = true))
    }

    if (tab == AutoEqFilterTab.SAVED) {
        if (rows.isEmpty()) {
            rows.add(AutoEqPickerRow.Footer("No saved profiles yet — pick an online model or import a .txt file"))
        }
        return rows
    }

    // 2. Bundled offline fallbacks (deduplicated against Saved)
    for (i in bundled.indices) {
        val p = bundled[i]
        if (savedIds.contains(p.id)) continue
        if (!matchesFormFactor(p.formFactor)) continue
        if (q.isNotEmpty()) {
            val hay = "${p.brand} ${p.name} ${p.formFactor}".lowercase(Locale.ROOT)
            if (!hay.contains(q)) continue
        }
        rows.add(AutoEqPickerRow.Local(p, isSaved = false))
    }

    // 3. Ranked online catalog entries (capped for 60/120 fps LazyColumn hygiene)
    val maxOnline = if (q.isEmpty()) 120 else 200
    var totalOnlineMatches = 0
    val scoredOnline = ArrayList<AutoEqCatalogEntry>(minOf(online.size, 512))
    val matchTier = ArrayList<Int>(minOf(online.size, 512))

    for (i in online.indices) {
        val e = online[i]
        if (savedIds.contains(e.id)) continue
        if (!matchesFormFactor(e.formFactor)) continue
        if (q.isEmpty()) {
            totalOnlineMatches++
            if (e.sourceRank <= 1 && scoredOnline.size < maxOnline) {
                scoredOnline.add(e)
                matchTier.add(0)
            }
            continue
        }
        val key = e.searchKey
        if (!key.contains(q)) continue
        totalOnlineMatches++
        val lowerName = e.name.lowercase(Locale.ROOT)
        val tier = when {
            lowerName.startsWith(q) -> 0
            lowerName.contains(q) -> 1
            else -> 2
        }
        scoredOnline.add(e)
        matchTier.add(tier)
    }

    if (scoredOnline.isNotEmpty()) {
        val indices = IntArray(scoredOnline.size) { it }
        val sorted = indices.sortedWith { a, b ->
            val ta = matchTier[a]
            val tb = matchTier[b]
            if (ta != tb) return@sortedWith ta - tb
            val ra = scoredOnline[a].sourceRank
            val rb = scoredOnline[b].sourceRank
            if (ra != rb) return@sortedWith ra - rb
            scoredOnline[a].name.compareTo(scoredOnline[b].name, ignoreCase = true)
        }
        val limit = minOf(sorted.size, maxOnline)
        for (k in 0 until limit) {
            rows.add(AutoEqPickerRow.Online(scoredOnline[sorted[k]]))
        }
        if (totalOnlineMatches > limit) {
            rows.add(
                AutoEqPickerRow.Footer(
                    if (q.isEmpty()) "Showing top $limit of $totalOnlineMatches online models — search to find any headphone"
                    else "Showing $limit of $totalOnlineMatches matches — type more to narrow"
                )
            )
        }
    } else if (rows.isEmpty()) {
        rows.add(AutoEqPickerRow.Footer("No profiles matched \"$query\""))
    }

    return rows
}
