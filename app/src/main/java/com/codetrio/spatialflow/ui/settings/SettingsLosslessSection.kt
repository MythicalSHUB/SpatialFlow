@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.sourcepool.LosslessProvider
import com.codetrio.spatialflow.service.dac.UsbDacManager
import com.codetrio.spatialflow.telegram.TelegramAuthState
import com.codetrio.spatialflow.telegram.TelegramClient
import com.codetrio.spatialflow.ui.SettingsRoute
import com.codetrio.spatialflow.ui.SettingsViewModel
import com.codetrio.spatialflow.util.QualityModeSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LosslessSettingsScreen(
    navController: NavController,
    viewModel: SettingsViewModel
) {
    SettingsScaffold(
        title = "Lossless Settings",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "lossless_streaming", contentType = "lossless_streaming") {
                ScopedLosslessStreamingSection(viewModel = viewModel)
            }
            item(key = "realtime_upgrade", contentType = "realtime_upgrade") {
                RealtimeQualityUpgradeSection()
            }
            item(key = "lossless_providers", contentType = "lossless_providers") {
                LosslessProvidersSection(navController = navController)
            }
            item(key = "usb_dac_bit_perfect", contentType = "usb_dac_bit_perfect") {
                ScopedUsbDacSection(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ScopedLosslessStreamingSection(viewModel: SettingsViewModel) {
    val losslessStreamPool by viewModel.losslessStreamPool.collectAsStateWithLifecycle()
    val losslessPriorityOrder by viewModel.losslessPriorityOrder.collectAsStateWithLifecycle()
    val disabledLosslessProviders by viewModel.disabledLosslessProviders.collectAsStateWithLifecycle()

    LosslessStreamingSectionContent(
        losslessStreamPool = losslessStreamPool,
        onLosslessStreamPoolChange = { viewModel.setLosslessStreamPool(it) },
        losslessPriorityOrder = losslessPriorityOrder,
        disabledLosslessProviders = disabledLosslessProviders,
        onLosslessPriorityOrderChange = { viewModel.setLosslessPriorityOrder(it) },
        onToggleLosslessProvider = { provider, enabled -> viewModel.toggleLosslessProvider(provider, enabled) },
        onResetLosslessPriorityOrder = { viewModel.resetLosslessPriorityOrder() }
    )
}

@Composable
private fun LosslessStreamingSectionContent(
    losslessStreamPool: Boolean,
    onLosslessStreamPoolChange: (Boolean) -> Unit,
    losslessPriorityOrder: List<LosslessProvider>,
    disabledLosslessProviders: Set<String>,
    onLosslessPriorityOrderChange: (List<LosslessProvider>) -> Unit,
    onToggleLosslessProvider: (LosslessProvider, Boolean) -> Unit,
    onResetLosslessPriorityOrder: () -> Unit
) {
    var showPrioritySheet by remember { mutableStateOf(false) }

    if (showPrioritySheet) {
        LosslessPriorityBottomSheet(
            priorityOrder = losslessPriorityOrder,
            disabledProviders = disabledLosslessProviders,
            onOrderChange = onLosslessPriorityOrderChange,
            onToggleProvider = onToggleLosslessProvider,
            onResetDefaults = onResetLosslessPriorityOrder,
            onDismiss = { showPrioritySheet = false }
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Lossless Streaming")
        SettingsGroupCard(buildList {
            add { LosslessStreamRow(losslessStreamPool, onLosslessStreamPoolChange) }
            if (losslessStreamPool) {
                add {
                    LosslessPriorityRow(
                        priorityOrder = losslessPriorityOrder,
                        disabledProviders = disabledLosslessProviders,
                        onClick = { showPrioritySheet = true }
                    )
                }
            }
        })
    }
}

@Composable
private fun RealtimeQualityUpgradeSection() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE) }
    var realtimeUpgrade by remember { mutableStateOf(true) }
    var slackSeconds by remember { mutableIntStateOf(com.codetrio.spatialflow.service.quality.QualityUpgradeManager.DEFAULT_SLACK_SECONDS) }

    LaunchedEffect(prefs) {
        val (upgrade, slack) = withContext(Dispatchers.IO) {
            prefs.getBoolean("realtime_quality_upgrade", true) to
                prefs.getInt(
                    "upgrade_length_slack_seconds",
                    com.codetrio.spatialflow.service.quality.QualityUpgradeManager.DEFAULT_SLACK_SECONDS
                )
        }
        realtimeUpgrade = upgrade
        slackSeconds = slack
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Realtime Quality Upgrade", badge = {
            BetaPill(
                text = "HOT-SWAP",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        })
        SettingsGroupCard(buildList {
            add {
                ListItem(
                    headlineContent = {
                        Text(
                            text = "Realtime Quality Upgrade",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Text(
                            text = "Conduct a background second look for Lossless FLAC / Hi-Res copies and seamlessly hot-swap into playback",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.HighQuality,
                            contentDescription = null,
                            tint = if (realtimeUpgrade) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = realtimeUpgrade,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                realtimeUpgrade = checked
                                prefs.edit().putBoolean("realtime_quality_upgrade", checked).apply()
                            }
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
            if (realtimeUpgrade) {
                add {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Duration Match Tolerance",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "±${slackSeconds}s",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Maximum allowable track duration difference when matching external lossless candidates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                        )
                        Slider(
                            value = slackSeconds.toFloat(),
                            onValueChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                slackSeconds = it.toInt()
                                prefs.edit().putInt("upgrade_length_slack_seconds", it.toInt()).apply()
                            },
                            valueRange = 1f..10f,
                            steps = 8
                        )
                    }
                }
            }
        })
    }
}

@Composable
private fun LosslessProvidersSection(navController: NavController) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("Lossless Providers & Sources")
        SettingsGroupCard(listOf(
            { CheckProvidersRow(onClick = { navController.navigate(SettingsRoute.CheckProviders.route) }) },
            { SourcePoolStatusRow(onClick = { navController.navigate(SettingsRoute.SourcePool.route) }) },
            { LosslessAddonsRow(onClick = { navController.navigate(SettingsRoute.LosslessAddons.route) }) },
            { TidalAccountRow(onClick = { navController.navigate(SettingsRoute.TidalSettings.route) }) },
            { DeezerAccountRow(onClick = { navController.navigate(SettingsRoute.DeezerSettings.route) }) },
            { MuzoAccountRow(onClick = { navController.navigate(SettingsRoute.MuzoSettings.route) }) },
            { TelegramLosslessRow(onClick = { navController.navigate(SettingsRoute.TelegramSettings.route) }) },
        ))
    }
}

@Composable
private fun ScopedUsbDacSection(viewModel: SettingsViewModel) {
    val dacDirectMode by viewModel.dacDirectMode.collectAsStateWithLifecycle()
    val dacBitPerfect by viewModel.dacBitPerfect.collectAsStateWithLifecycle()
    val nativeSampleRate by viewModel.nativeSampleRate.collectAsStateWithLifecycle()
    val dacFixedVolume by viewModel.dacFixedVolume.collectAsStateWithLifecycle()
    val dacBannerEnabled by viewModel.dacBannerEnabled.collectAsStateWithLifecycle()

    UsbDacSectionContent(
        dacDirectMode = dacDirectMode,
        onDacDirectModeChange = { viewModel.setDacDirectMode(it) },
        dacBitPerfect = dacBitPerfect,
        onDacBitPerfectChange = { viewModel.setDacBitPerfect(it) },
        nativeSampleRate = nativeSampleRate,
        onNativeSampleRateChange = { viewModel.setNativeSampleRate(it) },
        dacFixedVolume = dacFixedVolume,
        onDacFixedVolumeChange = { viewModel.setDacFixedVolume(it) },
        dacBannerEnabled = dacBannerEnabled,
        onDacBannerChange = { viewModel.setDacBannerEnabled(it) }
    )
}

@Composable
private fun UsbDacSectionContent(
    dacDirectMode: Boolean,
    onDacDirectModeChange: (Boolean) -> Unit,
    dacBitPerfect: Boolean,
    onDacBitPerfectChange: (Boolean) -> Unit,
    nativeSampleRate: Boolean,
    onNativeSampleRateChange: (Boolean) -> Unit,
    dacFixedVolume: Boolean,
    onDacFixedVolumeChange: (Boolean) -> Unit,
    dacBannerEnabled: Boolean,
    onDacBannerChange: (Boolean) -> Unit
) {
    var showDacInspector by remember { mutableStateOf(false) }

    if (showDacInspector) {
        DacCapabilitiesBottomSheet(onDismiss = { showDacInspector = false })
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsHeader("USB DAC & Bit-Perfect Audio")
        SettingsGroupCard(buildList {
            add { DacStatusRow(onClick = { showDacInspector = true }) }
            add { DacDirectModeRow(dacDirectMode, onDacDirectModeChange) }
            if (dacDirectMode) {
                add { DacBitPerfectRow(dacBitPerfect, onDacBitPerfectChange) }
                if (dacBitPerfect) {
                    add { DacNativeSampleRateRow(nativeSampleRate, onNativeSampleRateChange) }
                }
                add { DacFixedVolumeRow(dacFixedVolume, onDacFixedVolumeChange) }
            }
            add { DacBannerRow(dacBannerEnabled, onDacBannerChange) }
        })
    }
}

@Composable
fun LosslessSettingsScreen(
    navController: NavController,
    losslessStreamPool: Boolean,
    onLosslessStreamPoolChange: (Boolean) -> Unit,
    losslessPriorityOrder: List<LosslessProvider>,
    disabledLosslessProviders: Set<String>,
    onLosslessPriorityOrderChange: (List<LosslessProvider>) -> Unit,
    onToggleLosslessProvider: (LosslessProvider, Boolean) -> Unit,
    onResetLosslessPriorityOrder: () -> Unit,
    dacDirectMode: Boolean,
    onDacDirectModeChange: (Boolean) -> Unit,
    dacBitPerfect: Boolean,
    onDacBitPerfectChange: (Boolean) -> Unit,
    nativeSampleRate: Boolean,
    onNativeSampleRateChange: (Boolean) -> Unit,
    dacFixedVolume: Boolean,
    onDacFixedVolumeChange: (Boolean) -> Unit,
    dacBannerEnabled: Boolean,
    onDacBannerChange: (Boolean) -> Unit,
) {
    SettingsScaffold(
        title = "Lossless Settings",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "lossless_streaming", contentType = "lossless_streaming") {
                LosslessStreamingSectionContent(
                    losslessStreamPool = losslessStreamPool,
                    onLosslessStreamPoolChange = onLosslessStreamPoolChange,
                    losslessPriorityOrder = losslessPriorityOrder,
                    disabledLosslessProviders = disabledLosslessProviders,
                    onLosslessPriorityOrderChange = onLosslessPriorityOrderChange,
                    onToggleLosslessProvider = onToggleLosslessProvider,
                    onResetLosslessPriorityOrder = onResetLosslessPriorityOrder
                )
            }
            item(key = "realtime_upgrade", contentType = "realtime_upgrade") {
                RealtimeQualityUpgradeSection()
            }
            item(key = "lossless_providers", contentType = "lossless_providers") {
                LosslessProvidersSection(navController = navController)
            }
            item(key = "usb_dac_bit_perfect", contentType = "usb_dac_bit_perfect") {
                UsbDacSectionContent(
                    dacDirectMode = dacDirectMode,
                    onDacDirectModeChange = onDacDirectModeChange,
                    dacBitPerfect = dacBitPerfect,
                    onDacBitPerfectChange = onDacBitPerfectChange,
                    nativeSampleRate = nativeSampleRate,
                    onNativeSampleRateChange = onNativeSampleRateChange,
                    dacFixedVolume = dacFixedVolume,
                    onDacFixedVolumeChange = onDacFixedVolumeChange,
                    dacBannerEnabled = dacBannerEnabled,
                    onDacBannerChange = onDacBannerChange
                )
            }
        }
    }
}

@Composable
fun LosslessSettingsRow(
    losslessStreamPool: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            QualityModeSelector.init(context)
        }
    }
    val isDacConnected by UsbDacManager.isDacConnected.collectAsStateWithLifecycle()
    val dacBitPerfect by QualityModeSelector.dacBitPerfectFlow.collectAsStateWithLifecycle()
    val isBitPerfect = isDacConnected && dacBitPerfect

    val subtitle = when {
        losslessStreamPool && isBitPerfect -> "FLAC Streaming Active • Bit-Perfect USB DAC"
        losslessStreamPool && isDacConnected -> "FLAC Streaming Active • USB DAC Connected"
        losslessStreamPool -> "FLAC Streaming, Providers & USB DAC"
        isBitPerfect -> "FLAC Disabled • Bit-Perfect USB DAC Active"
        else -> "Disabled • Providers & USB DAC Settings"
    }

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Lossless Settings",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BetaPill(
                    text = if (isBitPerfect) "BIT-PERFECT" else "FLAC",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.HighQuality,
                contentDescription = null,
                tint = if (losslessStreamPool || isBitPerfect) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open Lossless Settings",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun TelegramLosslessRow(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val tgAuthState by TelegramClient.authState.collectAsStateWithLifecycle()
    val isTgConnected = tgAuthState is TelegramAuthState.Ready
    val tgName = TelegramClient.account?.let {
        listOfNotNull(it.firstName, it.lastName).filter { s -> s.isNotBlank() }.joinToString(" ")
    }?.ifBlank { null } ?: "Telegram"

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isTgConnected) "Telegram ($tgName)" else "Telegram",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isTgConnected) {
                    BetaPill(
                        text = "CONNECTED",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        },
        supportingContent = {
            Text(
                text = if (isTgConnected) {
                    "Lossless channels & bots connected"
                } else {
                    "Stream FLAC/ALAC from channels & bots"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                painter = painterResource(id = R.drawable.ic_telegram),
                contentDescription = "Telegram",
                tint = if (isTgConnected) Color(0xFF2AABEE) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun LosslessAddonsRow(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val installedAddons by com.codetrio.spatialflow.data.sourcepool.extensions.SpatialAddonRepository.installedAddons.collectAsStateWithLifecycle()
    val activeCount = installedAddons.count { it.isEnabled }
    val subtitle = when {
        installedAddons.isEmpty() -> "Add custom FLAC & Hi-Res endpoints"
        activeCount == 0 -> "${installedAddons.size} installed • All disabled"
        else -> "$activeCount active of ${installedAddons.size} • High-speed resolution"
    }

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Provider Addons",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (activeCount > 0) {
                    BetaPill(
                        text = "$activeCount ACTIVE",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = "Provider Addons",
                tint = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun CheckProvidersRow(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current

    ListItem(
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Check Providers",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BetaPill(
                    text = "DIAGNOSTICS",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        },
        supportingContent = {
            Text(
                text = "Ping all audio sources for Live or Dead status, latency & exact errors",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Sensors,
                contentDescription = "Check Providers",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}


