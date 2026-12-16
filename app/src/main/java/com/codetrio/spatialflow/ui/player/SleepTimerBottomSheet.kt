@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.player

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

private data class SleepTimerOptionItem(
    val title: String,
    val supportingText: String? = null,
    val icon: ImageVector,
    val isSelected: Boolean = false,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SleepTimerBottomSheet(
    onDismissRequest: () -> Unit,
    sleepTimerEndTime: Long,
    sleepTimerMode: PlayerSharedViewModel.SleepTimerMode,
    onStartTimer: (minutes: Int) -> Unit,
    onCancelTimer: () -> Unit,
    onSetEndOfSong: (Boolean) -> Unit,
    onSetSleepTimerMode: ((PlayerSharedViewModel.SleepTimerMode) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCustomPicker by remember { mutableStateOf(false) }
    var sliderMinutes by remember { mutableFloatStateOf(30f) }

    // Live countdown tracking for CUSTOM mode
    var remainingMinutes by remember { mutableLongStateOf(0L) }
    var remainingSeconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(sleepTimerEndTime, sleepTimerMode) {
        if (sleepTimerMode == PlayerSharedViewModel.SleepTimerMode.CUSTOM && sleepTimerEndTime > 0) {
            while (true) {
                val diffMs = sleepTimerEndTime - System.currentTimeMillis()
                if (diffMs <= 0) {
                    remainingMinutes = 0
                    remainingSeconds = 0
                    break
                }
                val totalSecs = diffMs / 1000
                remainingMinutes = totalSecs / 60
                remainingSeconds = totalSecs % 60
                kotlinx.coroutines.delay(1000.milliseconds)
            }
        } else {
            remainingMinutes = 0
            remainingSeconds = 0
        }
    }

    val countdownText = remember(remainingMinutes, remainingSeconds) {
        if (remainingMinutes >= 60) {
            val hrs = remainingMinutes / 60
            val mins = remainingMinutes % 60
            String.format(Locale.getDefault(), "%dh %02dm %02ds", hrs, mins, remainingSeconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", remainingMinutes, remainingSeconds)
        }
    }

    val selectMode: (PlayerSharedViewModel.SleepTimerMode) -> Unit = { mode ->
        if (onSetSleepTimerMode != null) {
            onSetSleepTimerMode(mode)
        } else {
            if (mode == PlayerSharedViewModel.SleepTimerMode.END_OF_SONG) {
                onSetEndOfSong(true)
            } else if (mode == PlayerSharedViewModel.SleepTimerMode.OFF) {
                onCancelTimer()
            }
        }
    }

    val isCustomActive = sleepTimerMode == PlayerSharedViewModel.SleepTimerMode.CUSTOM
    val isEndOfSongActive = sleepTimerMode == PlayerSharedViewModel.SleepTimerMode.END_OF_SONG
    val isEndOfQueueActive = sleepTimerMode == PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE
    val isAnyActive = sleepTimerMode != PlayerSharedViewModel.SleepTimerMode.OFF

    val otherOptions = buildList {
        add(
            SleepTimerOptionItem(
                title = "Custom...",
                supportingText = if (isCustomActive) "$countdownText remaining" else "Pick custom hours & minutes",
                icon = Icons.Rounded.Edit,
                isSelected = isCustomActive,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showCustomPicker = true
                }
            )
        )
        add(
            SleepTimerOptionItem(
                title = "End of track",
                supportingText = if (isEndOfSongActive) "Active • Pauses when current track finishes" else null,
                icon = Icons.Rounded.MusicNote,
                isSelected = isEndOfSongActive,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isEndOfSongActive) {
                        onCancelTimer()
                    } else {
                        selectMode(PlayerSharedViewModel.SleepTimerMode.END_OF_SONG)
                    }
                    onDismissRequest()
                }
            )
        )
        add(
            SleepTimerOptionItem(
                title = "End of queue",
                supportingText = if (isEndOfQueueActive) "Active • Pauses after queue finishes" else null,
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                isSelected = isEndOfQueueActive,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isEndOfQueueActive) {
                        onCancelTimer()
                    } else {
                        selectMode(PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE)
                    }
                    onDismissRequest()
                }
            )
        )
        if (isAnyActive) {
            add(
                SleepTimerOptionItem(
                    title = "Turn off timer",
                    icon = Icons.Rounded.Stop,
                    isDestructive = true,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCancelTimer()
                        onDismissRequest()
                    }
                )
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .animateContentSize(animationSpec = spring()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Title Header
            Text(
                text = "Sleep Timer",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 2.dp)
            )

            // Active Countdown Banner
            AnimatedVisibility(
                visible = isAnyActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when (sleepTimerMode) {
                                            PlayerSharedViewModel.SleepTimerMode.END_OF_SONG -> Icons.Rounded.MusicNote
                                            PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
                                            else -> Icons.Rounded.Timer
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = when (sleepTimerMode) {
                                        PlayerSharedViewModel.SleepTimerMode.END_OF_SONG -> "Stop at end of track"
                                        PlayerSharedViewModel.SleepTimerMode.END_OF_QUEUE -> "Stop at end of queue"
                                        PlayerSharedViewModel.SleepTimerMode.CUSTOM -> "$countdownText remaining"
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Sleep timer active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCancelTimer()
                            },
                            shapes = ExpressiveButtonTokens.shapes(),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Turn Off",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // ── Slider Card ────────────────────────────────────────────────
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Timer Duration",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${sliderMinutes.toInt()} min",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Slider(
                        value = sliderMinutes,
                        onValueChange = { sliderMinutes = it },
                        valueRange = 5f..120f,
                        steps = 22,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStartTimer(sliderMinutes.toInt())
                            onDismissRequest()
                        },
                        shapes = ExpressiveButtonTokens.shapes(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Start Timer (${sliderMinutes.toInt()} min)",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // ── Segmented List (Custom, Conditions, Turn Off) ──────────────
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                otherOptions.forEachIndexed { index, item ->
                    val containerColor = when {
                        item.isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                        item.isSelected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }

                    val headlineColor = when {
                        item.isDestructive -> MaterialTheme.colorScheme.onErrorContainer
                        item.isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }

                    val iconColor = when {
                        item.isDestructive -> MaterialTheme.colorScheme.error
                        item.isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    val supportingColor = when {
                        item.isSelected -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    ListItem(
                        onClick = item.onClick,
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = otherOptions.size),
                        colors = ListItemDefaults.colors(
                            containerColor = containerColor,
                            headlineColor = headlineColor,
                            leadingIconColor = iconColor,
                            trailingIconColor = iconColor,
                            supportingColor = supportingColor
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        leadingContent = {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingContent = if (item.isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Active",
                                    tint = if (item.isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else null,
                        supportingContent = if (item.supportingText != null) {
                            {
                                Text(
                                    text = item.supportingText,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        } else null,
                        content = {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (item.isSelected || item.isDestructive) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }
        }
    }

    // Material 3 TimePicker Dialog for Custom Duration
    if (showCustomPicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = 0,
            initialMinute = 30,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showCustomPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val totalMinutes = timePickerState.hour * 60 + timePickerState.minute
                    if (totalMinutes > 0) {
                        onStartTimer(totalMinutes)
                        showCustomPicker = false
                        onDismissRequest()
                    }
                },
    shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Set", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomPicker = false }, shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Cancel")
                }
            },
            title = {
                Text(
                    text = "Set Custom Timer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            }
        )
    }
}
