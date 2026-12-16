@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.graphics.Matrix
import android.graphics.SweepGradient
import android.os.Build
import androidx.compose.material3.ButtonDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.compose.BackHandler
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.ui.theme.concentricInner
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.service.AudioPlaybackService
import com.codetrio.spatialflow.service.dac.AudioPipelineLiveState
import com.codetrio.spatialflow.service.dac.BitPerfectRuntimeState
import com.codetrio.spatialflow.service.dac.NativeOboeEngine
import com.codetrio.spatialflow.service.dac.UsbDacManager
import com.codetrio.spatialflow.util.QualityModeSelector
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

enum class DacSheetPage {
    MAIN_CONTROLS,
    DIAGNOSTICS
}

/**
 * Material 3 Expressive DAC Capabilities & Audio Routing Bottom Sheet.
 *
 * Features:
 * - Unified AudioSignalFlowCard with continuous Shimmer Effect
 * - Displays live Decoded Input on Left, Processor Icon in Centre, and Hardware Output on Right
 * - Distinct, functional control for Direct USB, Bit-Perfect, Native Sample Rate, and Line Out
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun DacCapabilitiesBottomSheet(
    onDismiss: () -> Unit
) {
    val liveState by UsbDacManager.liveState.collectAsStateWithLifecycle()
    val runtimeState by UsbDacManager.runtimeState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val usbExclusiveState by QualityModeSelector.usbExclusiveModeFlow.collectAsStateWithLifecycle()
    val bitPerfectState by QualityModeSelector.dacBitPerfectFlow.collectAsStateWithLifecycle()
    val nativeSampleRateState by QualityModeSelector.nativeSampleRateFlow.collectAsStateWithLifecycle()
    val fixedVolumeState by QualityModeSelector.dacFixedVolumeFlow.collectAsStateWithLifecycle()
    var showFixedVolumeConfirmDialog by remember {
        mutableStateOf(false)
    }
    var currentPage by remember {
        mutableStateOf(DacSheetPage.MAIN_CONTROLS)
    }

    val isUsbDac = liveState.hardware.isUsbDac
    val isVerified = runtimeState.verifiedBitPerfect
    val sourceStats = liveState.source

    // Sync live telemetry when the sheet opens so all values are current
    LaunchedEffect(Unit) {
        QualityModeSelector.init(context)
        AudioPlaybackService.currentInstance?.syncLiveTelemetryToDacManager()
    }

    BackHandler(enabled = currentPage == DacSheetPage.DIAGNOSTICS) {
        currentPage = DacSheetPage.MAIN_CONTROLS
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                if (targetState == DacSheetPage.DIAGNOSTICS) {
                    (slideInHorizontally(spatialSpec) { it } + fadeIn(effectsSpec)).togetherWith(
                        slideOutHorizontally(spatialSpec) { -it } + fadeOut(effectsSpec)
                    )
                } else {
                    (slideInHorizontally(spatialSpec) { -it } + fadeIn(effectsSpec)).togetherWith(
                        slideOutHorizontally(spatialSpec) { it } + fadeOut(effectsSpec)
                    )
                }
            },
            label = "DacSheetPageTransition"
        ) { page ->
            when (page) {
                DacSheetPage.MAIN_CONTROLS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 24.dp)
                            .animateContentSize(
                                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                            )
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
            Spacer(modifier = Modifier.height(4.dp))

            // ── Device Header ────────────────────────────────────────────
            Text(
                text = liveState.hardware.deviceName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            AnimatedVisibility(
                visible = isUsbDac,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            liveState.hardware.manufacturer?.let { append("$it  •  ") }
                            append(liveState.hardware.vendorIdHex ?: "")
                            liveState.hardware.productIdHex?.let { append(" / $it") }
                        },
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.4.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ── 1. Hero: Shimmer Signal Flow Card (Input → Processor → Output) ─
            AudioSignalFlowCard(
                runtimeState = runtimeState,
                sourceStats = sourceStats,
                deviceName = liveState.hardware.deviceName,
                isUsbDac = isUsbDac,
                isVerified = isVerified,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // ── 2. Live Status Badge & Stream Indicator ──────────────────
            AnimatedVisibility(
                visible = isUsbDac || liveState.hardware.isBluetooth,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val statusBg by animateColorAsState(
                        targetValue = when {
                            isVerified -> MaterialTheme.colorScheme.primaryContainer
                            runtimeState.resamplerActive -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "StatusBg"
                    )
                    val statusFg by animateColorAsState(
                        targetValue = when {
                            isVerified -> MaterialTheme.colorScheme.onPrimaryContainer
                            runtimeState.resamplerActive -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "StatusFg"
                    )

                    Surface(
                        shape = CircleShape,
                        color = statusBg,
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (isVerified) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = statusFg,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            AnimatedContent(
                                targetState = if (isVerified) runtimeState.qualityTierBadge else runtimeState.liveStatusDisplay,
                                transitionSpec = {
                                    (slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn())
                                        .togetherWith(slideOutVertically(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 2 } + fadeOut())
                                },
                                label = "StatusText"
                            ) { status ->
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Organic M3 Expressive stream indicator
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .height(6.dp),
                        color = if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )

                    Spacer(modifier = Modifier.height(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ── 4. Hardware Output Controls (USB DAC only) ───────────────
            AnimatedVisibility(
                visible = isUsbDac,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                ) {
                    Text(
                        text = "Hardware Routing & Interface",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val totalOptions = if (bitPerfectState) 4 else 3
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                        verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        // 1. Direct USB Playback
                        SegmentedConfigRow(
                            shape = verticalSegmentedShape(index = 0, count = totalOptions),
                            icon = Icons.Rounded.Usb,
                            title = "Direct USB",
                            description = if (usbExclusiveState) "Direct hardware routing" else "Default system audio",
                            checked = usbExclusiveState,
                            onCheckedChange = { isChecked ->
                                QualityModeSelector.setUsbExclusiveMode(context, isChecked)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        )

                        // 2. Bit-Perfect Output (Master)
                        SegmentedConfigRow(
                            shape = verticalSegmentedShape(index = 1, count = totalOptions),
                            icon = Icons.Rounded.Speed,
                            title = "Bit-Perfect",
                            description = if (bitPerfectState) "Byte-exact format match" else "Studio DSP & EQ enabled",
                            checked = bitPerfectState,
                            onCheckedChange = { isChecked ->
                                QualityModeSelector.setDacBitPerfect(context, isChecked)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        )

                        // 3. Native Sample Rate (Nested under Bit-Perfect)
                        AnimatedVisibility(
                            visible = bitPerfectState,
                            enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
                        ) {
                            SegmentedConfigRow(
                                shape = verticalSegmentedShape(index = 2, count = totalOptions),
                                icon = Icons.Rounded.MusicNote,
                                title = "Match Sample Rate",
                                description = if (nativeSampleRateState) "Auto-switch to track rate (${formatRate(runtimeState.sourceSampleRate)})" else "Fixed 48 kHz",
                                checked = nativeSampleRateState,
                                onCheckedChange = { isChecked ->
                                    QualityModeSelector.setNativeSampleRate(context, isChecked)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            )
                        }

                        // 4. Fixed Line-Out Volume
                        if (showFixedVolumeConfirmDialog) {
                            AlertDialog(
                                onDismissRequest = { showFixedVolumeConfirmDialog = false },
                                title = {
                                    Text(
                                        text = "Fixed Line-Out",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Fixed Line-Out sets volume to 100% for external amplifiers. Connect this only to gear with independent volume controls. Continue?",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                },
                                dismissButton = {
                                    TextButton(onClick = { showFixedVolumeConfirmDialog = false }, shapes = ExpressiveButtonTokens.shapes()) {
                                        Text("Cancel")
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            showFixedVolumeConfirmDialog = false
                                            QualityModeSelector.setDacFixedVolume(context, true)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        },
                                        shapes = ExpressiveButtonTokens.shapes()
                                    ) {
                                        Text("Enable")
                                    }
                                }
                            )
                        }

                        SegmentedConfigRow(
                            shape = verticalSegmentedShape(index = if (bitPerfectState) 3 else 2, count = totalOptions),
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Line-Out Mode",
                            description = if (fixedVolumeState) "Fixed 100% max output volume" else "Variable digital volume",
                            checked = fixedVolumeState,
                            onCheckedChange = { isChecked ->
                                if (isChecked) {
                                    showFixedVolumeConfirmDialog = true
                                } else {
                                    QualityModeSelector.setDacFixedVolume(context, false)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            // ── 5. Supported Sample Rates ────────────────────────────────
            AnimatedVisibility(
                visible = liveState.hardware.supportedSampleRates.isNotEmpty(),
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                ) {
                    Text(
                        text = "Supported Rates",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        liveState.hardware.supportedSampleRates.forEach { rate ->
                            val isCurrent = rate == runtimeState.outputSampleRate
                            val chipInteractionSource = remember { MutableInteractionSource() }
                            val isPressed by chipInteractionSource.collectIsPressedAsState()
                            val scale by animateFloatAsState(
                                targetValue = if (isPressed) 0.94f else 1.0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "ChipScale"
                            )

                            FilterChip(
                                selected = isCurrent,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                label = {
                                    Text(
                                        text = formatRate(rate),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                interactionSource = chipInteractionSource,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ── 6. In-Sheet Diagnostics Screen Action ────────────────────
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentPage = DacSheetPage.DIAGNOSTICS
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                shapes = ExpressiveButtonTokens.shapes(),
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Live Stream Diagnostics",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
    DacSheetPage.DIAGNOSTICS -> {
        DacDiagnosticsPage(
            liveState = liveState,
            runtimeState = runtimeState,
            onBack = {
                currentPage = DacSheetPage.MAIN_CONTROLS
            }
        )
            }
        }
    }
}
}

private data class DacLiveTelemetryState(
    val totalFramesRendered: Long = 0L,
    val underflowCount: Int = 0,
    val isStreamOpen: Boolean = false,
    val actualSampleRate: Int = 0,
    val bitDepth: Int = 0,
    val sharingMode: String = "",
    val audioApi: String = "",
    val bufferSizeInFrames: Int = 0,
    val framesPerBurst: Int = 0,
    val lastError: String = ""
) {
    companion object {
        fun capture(): DacLiveTelemetryState = DacLiveTelemetryState(
            totalFramesRendered = NativeOboeEngine.totalFramesRendered,
            underflowCount = NativeOboeEngine.underflowCount,
            isStreamOpen = NativeOboeEngine.isStreamOpen,
            actualSampleRate = NativeOboeEngine.actualSampleRate,
            bitDepth = NativeOboeEngine.bitDepth,
            sharingMode = NativeOboeEngine.sharingMode,
            audioApi = NativeOboeEngine.audioApi,
            bufferSizeInFrames = NativeOboeEngine.bufferSizeInFrames,
            framesPerBurst = NativeOboeEngine.framesPerBurst,
            lastError = NativeOboeEngine.lastError
        )
    }
}

/**
 * In-Sheet Material 3 Expressive Bit-Perfect & Pipeline Diagnostics Page.
 * Displays real-time live-updating metrics for Oboe MMAP, Android HAL, and active track decode.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DacDiagnosticsPage(
    liveState: AudioPipelineLiveState,
    runtimeState: BitPerfectRuntimeState,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // ── Top Navigation Bar ──────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onBack()
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Stream Diagnostics",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Live Hardware & Pipeline Telemetry",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Live Pill
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        DacLiveTelemetrySection(
            liveState = liveState,
            runtimeState = runtimeState
        )

        Spacer(modifier = Modifier.height(16.dp))

        // ── Single Export Action ────────────────────────────────────────
        Button(
            onClick = {
                val fullReport = AudioPlaybackService.dumpBitPerfectDiagnostics()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("SpatialFlow Bit-Perfect Diagnostics", fullReport))
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                SnackbarController.showMessage("Full diagnostics log copied to clipboard")
            },
            modifier = Modifier.fillMaxWidth(),
            shapes = ExpressiveButtonTokens.shapes(),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Copy Full Diagnostics Report", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun DacLiveTelemetrySection(
    liveState: AudioPipelineLiveState,
    runtimeState: BitPerfectRuntimeState
) {
    var telemetry by remember { mutableStateOf(DacLiveTelemetryState.capture()) }

    LaunchedEffect(Unit) {
        AudioPlaybackService.currentInstance?.syncLiveTelemetryToDacManager()
        while (isActive) {
            val next = DacLiveTelemetryState.capture()
            if (next != telemetry) {
                telemetry = next
            }
            delay(250)
        }
    }

    val sourceStats = liveState.source
    val isVerified = runtimeState.verifiedBitPerfect

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ── Hero Status Banner ──────────────────────────────────────────
        val heroBg = if (isVerified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
        val heroFg = if (isVerified) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        val heroIconTint = if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = heroBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isVerified) Icons.Rounded.VerifiedUser else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = heroIconTint,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = when {
                            isVerified -> "Bit-Perfect Verified"
                            runtimeState.isBluetooth -> "Bluetooth Wireless"
                            else -> "Standard Output Route"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = heroFg
                    )
                    Text(
                        text = when {
                            runtimeState.isBluetooth -> {
                                val codecPart = if (!runtimeState.bluetoothMode.isNullOrBlank()) "${runtimeState.bluetoothCodec} (${runtimeState.bluetoothMode})" else (runtimeState.bluetoothCodec ?: "Bluetooth A2DP")
                                "$codecPart • ${formatRate(runtimeState.outputSampleRate)}"
                            }
                            runtimeState.oboeExclusiveActive -> "Oboe MMAP Exclusive • Byte-Exact"
                            runtimeState.oboeDirectActive || (isVerified && telemetry.isStreamOpen) -> "Oboe AAudio Direct • Bit-Matched"
                            isVerified -> "Android HAL Direct Route • Byte-Exact"
                            runtimeState.resamplerActive -> "Resampling Active (${formatRate(runtimeState.sourceSampleRate)} → ${formatRate(runtimeState.outputSampleRate)})"
                            else -> "Shared Audio Mixer"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = heroFg.copy(alpha = 0.85f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ── 2x2 Live Telemetry Grid ─────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DiagnosticsGridTile(
                title = "Sample Rate",
                value = formatRate(
                    if (telemetry.isStreamOpen && telemetry.actualSampleRate > 0) telemetry.actualSampleRate else runtimeState.outputSampleRate
                ),
                subtitle = "Track: ${formatRate(runtimeState.sourceSampleRate)}",
                modifier = Modifier.weight(1f)
            )
            DiagnosticsGridTile(
                title = "Bit Depth",
                value = "${if (telemetry.isStreamOpen && telemetry.bitDepth > 0) telemetry.bitDepth else runtimeState.outputBitDepth}-bit",
                subtitle = "Track: ${runtimeState.sourceBitDepth}-bit",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DiagnosticsGridTile(
                title = "Buffer Size",
                value = if (telemetry.bufferSizeInFrames > 0) "${telemetry.bufferSizeInFrames} frames" else "Direct HAL",
                subtitle = if (telemetry.framesPerBurst > 0) "Burst: ${telemetry.framesPerBurst} frames" else "Low Latency",
                modifier = Modifier.weight(1f)
            )
            DiagnosticsGridTile(
                title = "Buffer Glitches",
                value = if (telemetry.underflowCount == 0) "0 XRuns" else "${telemetry.underflowCount} XRuns",
                subtitle = if (telemetry.underflowCount == 0) "Glitch-Free Stream" else "Underruns Detected",
                isPositive = telemetry.underflowCount == 0,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ── Stream & Endpoint Info ──────────────────────────────────────
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Stream Details",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                DiagnosticsDetailRow("Active Track", sourceStats.title ?: "None")
                if (!sourceStats.artist.isNullOrBlank()) {
                    DiagnosticsDetailRow("Artist", sourceStats.artist)
                }
                DiagnosticsDetailRow("Codec / Format", "${sourceStats.codec ?: "PCM"} • ${sourceStats.mimeType}")
                DiagnosticsDetailRow("Pipeline Engine", "${telemetry.audioApi} (${telemetry.sharingMode})")
                DiagnosticsDetailRow("Hardware Device", liveState.hardware.deviceName)
                if (telemetry.totalFramesRendered > 0L) {
                    DiagnosticsDetailRow("Rendered", String.format(Locale.US, "%,d frames", telemetry.totalFramesRendered))
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsGridTile(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    isPositive: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isPositive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiagnosticsDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ────────────────────────────────────────────────────────────────────────────────
// Audio Signal Flow Card with Shimmering Route Lines & Arrows
// ────────────────────────────────────────────────────────────────────────────────

/**
 * Shimmer-infused Audiophile Signal Flow Card.
 * Visualizes the complete live pipeline:
 * [INPUT: Decoded Stream] ──(Shimmer line + arrow)──► [PROCESSOR: Memory Icon] ──(Shimmer line + arrow)──► [REAL OUTPUT: Hardware DAC]
 * Displays dynamic data pulses traveling continuously across the route connectors.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AudioSignalFlowCard(
    runtimeState: com.codetrio.spatialflow.service.dac.BitPerfectRuntimeState,
    sourceStats: com.codetrio.spatialflow.service.dac.SourceAudioStats,
    deviceName: String,
    isUsbDac: Boolean,
    isVerified: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "FlowShimmerTransition")
    val shimmerTranslate = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "FlowShimmerTranslate"
    )
    val glowRotation = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "GlowRotation"
    )

    // Pure Material 3 Expressive rotating shimmer palette derived from theme colorScheme
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer

    val sweepColors = remember(primary, secondary, tertiary, primaryContainer, tertiaryContainer) {
        val p = primary.toArgb()
        val s = secondary.toArgb()
        val t = tertiary.toArgb()
        val tc = tertiaryContainer.toArgb()
        val pc = primaryContainer.toArgb()
        val trans = android.graphics.Color.TRANSPARENT
        intArrayOf(
            p, s, t, tc, pc, p,
            trans, trans, trans, trans, trans,
            p
        )
    }

    val cardCornerRadius = 20.dp

    Surface(
        shape = RoundedCornerShape(cardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .animateContentSize(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
            )
            .drawWithCache {
                val strokeWidth = 1.5.dp.toPx()
                val cornerRadiusPx = cardCornerRadius.toPx()
                val haloStrokeWidth = 7.dp.toPx()

                val sweepShader = SweepGradient(
                    size.width / 2f,
                    size.height / 2f,
                    sweepColors,
                    null
                )
                val matrix = Matrix()
                val sweepBrush = ShaderBrush(sweepShader)

                onDrawWithContent {
                    // Rotate the sweep gradient along the perimeter
                    matrix.setRotate(glowRotation.value, size.width / 2f, size.height / 2f)
                    sweepShader.setLocalMatrix(matrix)

                    // 1. Soft Ambient Halo Glow (radiates seamlessly behind the card with matching rounded corners)
                    drawRoundRect(
                        brush = sweepBrush,
                        topLeft = Offset(0f, 0f),
                        size = size,
                        cornerRadius = CornerRadius(cornerRadiusPx),
                        style = Stroke(width = haloStrokeWidth),
                        alpha = 0.28f
                    )

                    // 2. Draw Card Surface & Content
                    drawContent()

                    // 3. Crisp Rotating Border Stroke (mathematically locked to the card's 20.dp rounded perimeter)
                    drawRoundRect(
                        brush = sweepBrush,
                        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                        size = Size(size.width - strokeWidth, size.height - strokeWidth),
                        cornerRadius = CornerRadius((cornerRadiusPx - strokeWidth / 2f).coerceAtLeast(0f)),
                        style = Stroke(width = strokeWidth)
                    )
                }
            }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Signal chain label row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE AUDIO SIGNAL CHAIN",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AnimatedVisibility(
                    visible = isVerified,
                    enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "HAL LOCKED",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // ── Active Track Header ──────────────────────────────────────
            val trackTitle = runtimeState.trackTitle ?: sourceStats.title
            val trackArtist = runtimeState.trackArtist ?: sourceStats.artist
            if (!trackTitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Playing / Paused dot
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (runtimeState.isPlaying) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = trackTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!trackArtist.isNullOrBlank()) {
                            Text(
                                text = trackArtist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    // Codec badge chip
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = sourceStats.displayCodec,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── Stage Headers: INPUT and OUTPUT markers ──────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "INPUT",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "OUTPUT",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // ── Central Signal Pipeline: Input ──► Processor ──► Output ──
            // Guaranteed perfect vertical centerline alignment across all nodes
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: INPUT Stream Rates
                Column(
                    modifier = Modifier.weight(1.05f),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = "${runtimeState.sourceBitDepth}-bit",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = formatRate(runtimeState.sourceSampleRate),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = sourceStats.displayChannels,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Shimmer Connector 1: INPUT ──► PROCESSOR
                SignalRouteConnector(
                    modifier = Modifier.weight(0.9f),
                    isVerified = isVerified,
                    shimmerProgress = { shimmerTranslate.value },
                    phaseOffset = 0f
                )

                // Center: PROCESSOR Node (Memory Icon from Library)
                Surface(
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = if (isVerified) MaterialTheme.colorScheme.primaryContainer
                    else if (isUsbDac) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = "Audio Processor",
                            tint = if (isVerified) MaterialTheme.colorScheme.onPrimaryContainer
                            else if (isUsbDac) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Shimmer Connector 2: PROCESSOR ──► OUTPUT
                SignalRouteConnector(
                    modifier = Modifier.weight(0.9f),
                    isVerified = isVerified,
                    shimmerProgress = { shimmerTranslate.value },
                    phaseOffset = 0.35f
                )

                // Right: OUTPUT Node Rates
                Column(
                    modifier = Modifier.weight(1.05f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "${runtimeState.outputBitDepth}-bit",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End
                    )
                    Text(
                        text = formatRate(runtimeState.outputSampleRate),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End
                    )
                    Text(
                        text = deviceName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // ── Stream Subtitles & Center DSP Mode Badge ─────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Stream Subtitle — real codec + bitrate
                Text(
                    text = buildString {
                        append(sourceStats.displayCodec)
                        val br = sourceStats.displayBitrate
                        if (br.isNotBlank() && br != "Variable VBR") append(" • $br")
                    }.ifEmpty {
                        runtimeState.sourceEncoding.replace(" PCM", "").takeIf { it.isNotBlank() && !it.contains("-bit") } ?: "Decoded Audio"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // Center: DSP / Routing Pill Badge
                Surface(
                    shape = CircleShape,
                    color = if (isVerified) MaterialTheme.colorScheme.primary
                    else if (runtimeState.resamplerActive) MaterialTheme.colorScheme.tertiaryContainer
                    else if (runtimeState.dspActive) MaterialTheme.colorScheme.surfaceContainerHighest
                    else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = when {
                            !isUsbDac && runtimeState.isBluetooth -> (runtimeState.bluetoothCodec ?: "BLUETOOTH").uppercase()
                            !isUsbDac -> "SYSTEM MIXER"
                            runtimeState.oboeExclusiveActive -> "OBOE EXCLUSIVE"
                            runtimeState.oboeDirectActive || (isVerified && NativeOboeEngine.isStreamOpen) -> "OBOE DIRECT"
                            isVerified -> "BIT-PERFECT"
                            runtimeState.resamplerActive -> buildString {
                                append("RESAMPLER")
                                if (runtimeState.sourceSampleRate > 0 && runtimeState.outputSampleRate > 0 &&
                                    runtimeState.sourceSampleRate != runtimeState.outputSampleRate) {
                                    append(" (${formatRate(runtimeState.sourceSampleRate)} → ${formatRate(runtimeState.outputSampleRate)})")
                                }
                            }
                            runtimeState.usbExclusiveActive -> "DIRECT HAL"
                            else -> "SYSTEM MIXER"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isVerified) MaterialTheme.colorScheme.onPrimary
                        else if (runtimeState.resamplerActive) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                // Right Output Subtitle
                Text(
                    text = when {
                        !isUsbDac && runtimeState.isBluetooth -> {
                            if (!runtimeState.bluetoothMode.isNullOrBlank()) {
                                "${runtimeState.bluetoothCodec} (${runtimeState.bluetoothMode})"
                            } else if (!runtimeState.bluetoothCodec.isNullOrBlank()) {
                                "Bluetooth • ${runtimeState.bluetoothCodec}"
                            } else {
                                "Bluetooth A2DP"
                            }
                        }
                        !isUsbDac -> "Android Mixer"
                        runtimeState.oboeExclusiveActive -> "Oboe MMAP (Bit-Exact)"
                        runtimeState.oboeDirectActive || (isVerified && NativeOboeEngine.isStreamOpen) -> "Oboe Direct (Bit-Matched)"
                        isVerified -> "Direct Bit-Exact"
                        runtimeState.resamplerActive -> "Mixer (Resampled)"
                        runtimeState.usbExclusiveActive -> "Direct HAL"
                        else -> "Android Mixer"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Visual route connector displaying a continuous signal line with a directional arrow
 * and a traveling shimmer wave indicating live audio stream flow.
 */
@Composable
private fun SignalRouteConnector(
    modifier: Modifier = Modifier,
    isVerified: Boolean,
    shimmerProgress: () -> Float,
    phaseOffset: Float = 0f
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val activeColor = if (isVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    val shimmerColors = remember(trackColor, activeColor) {
        val trackArgb = trackColor.toArgb()
        val halfActiveArgb = activeColor.copy(alpha = 0.55f).toArgb()
        val activeArgb = activeColor.toArgb()
        intArrayOf(
            trackArgb,
            trackArgb,
            halfActiveArgb,
            activeArgb,
            halfActiveArgb,
            trackArgb,
            trackArgb
        )
    }

    Spacer(
        modifier = modifier
            .height(28.dp)
            .padding(horizontal = 4.dp)
            .drawWithCache {
                val strokeWidth = 2.dp.toPx()
                val centerY = size.height / 2f
                val arrowHeadWidth = 7.dp.toPx()
                val arrowHalfHeight = 4.5.dp.toPx()
                val lineEndX = (size.width - arrowHeadWidth).coerceAtLeast(0f)
                val shimmerSpan = (size.width * 0.85f).coerceAtLeast(1f)

                val gradient = android.graphics.LinearGradient(
                    0f,
                    centerY,
                    shimmerSpan,
                    centerY,
                    shimmerColors,
                    null,
                    android.graphics.Shader.TileMode.CLAMP
                )
                val matrix = Matrix()
                val lineBrush = ShaderBrush(gradient)

                val arrowPath = Path().apply {
                    moveTo(size.width, centerY)
                    lineTo(size.width - arrowHeadWidth, centerY - arrowHalfHeight)
                    lineTo(size.width - arrowHeadWidth * 0.6f, centerY)
                    lineTo(size.width - arrowHeadWidth, centerY + arrowHalfHeight)
                    close()
                }

                onDrawBehind {
                    val progress = (shimmerProgress() + phaseOffset) % 1f
                    val startX = (size.width + shimmerSpan) * progress - shimmerSpan
                    matrix.setTranslate(startX, 0f)
                    gradient.setLocalMatrix(matrix)

                    drawLine(
                        brush = lineBrush,
                        start = Offset(0f, centerY),
                        end = Offset(lineEndX, centerY),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round
                    )

                    val arrowPulse = if (progress in 0.65f..1.0f) 1f else 0.55f
                    drawPath(
                        path = arrowPath,
                        color = activeColor,
                        alpha = arrowPulse
                    )
                }
            }
    )
}

// ────────────────────────────────────────────────────────────────────────────────
// Supporting Expressive Components
// ────────────────────────────────────────────────────────────────────────────────

/**
 * Creates properly shaped corners for a vertical segmented card group.
 * Top item has rounded top corners, middle items have minimal corners,
 * and bottom item has rounded bottom corners.
 */
private fun verticalSegmentedShape(
    index: Int,
    count: Int,
    outerCorner: Dp = 20.dp,
    innerCorner: Dp = 4.dp
): Shape {
    return when {
        count <= 1 -> RoundedCornerShape(outerCorner)
        index == 0 -> RoundedCornerShape(
            topStart = outerCorner,
            topEnd = outerCorner,
            bottomStart = innerCorner,
            bottomEnd = innerCorner
        )
        index == count - 1 -> RoundedCornerShape(
            topStart = innerCorner,
            topEnd = innerCorner,
            bottomStart = outerCorner,
            bottomEnd = outerCorner
        )
        else -> RoundedCornerShape(innerCorner)
    }
}

/**
 * Segmented Configuration Row with spring switch feedback and zero borders.
 */
@Composable
private fun SegmentedConfigRow(
    shape: Shape,
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Concentric corner calculation: Outer Card (20.dp) - Vertical Padding (14.dp) = 6.dp
            val iconCornerRadius = 20.dp.concentricInner(14.dp)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(iconCornerRadius))
                    .background(
                        if (checked) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )
        }
    }
}

/**
 * Formats sample rate for audiophile display: 44.1 kHz, 96 kHz, 192 kHz, etc.
 */
private fun formatRate(rate: Int): String {
    return if (rate > 0) "${rate / 1000.0} kHz".replace(".0 ", " ") else "—"
}

