@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings.muzo

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.painterResource
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.muzo.MuzoPromoCheckResult
import com.codetrio.spatialflow.data.muzo.MuzoStreamPref
import com.codetrio.spatialflow.data.muzo.MuzoUserUsage
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.settings.ExpressiveConnectedButtonGroup
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import com.codetrio.spatialflow.ui.settings.getSettingsSegmentedShape
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle

/**
 * Short, crisp endpoint descriptor metadata for the connected API status list.
 */
private data class MuzoEndpointSpec(
    val path: String,
    val method: String,
    val title: String,
    val quotaBadge: String,
    val isUnmetered: Boolean
)

private val MUZO_ENDPOINTS = listOf(
    MuzoEndpointSpec(
        path = "/api/v1/stream/lossless",
        method = "GET",
        title = "True Lossless FLAC",
        quotaBadge = "1 req • 0/byte",
        isUnmetered = false
    ),
    MuzoEndpointSpec(
        path = "/api/v1/stream",
        method = "GET",
        title = "320k M4A & Stream",
        quotaBadge = "1 req • 0/byte",
        isUnmetered = false
    ),
    MuzoEndpointSpec(
        path = "/api/v1/canvas",
        method = "GET",
        title = "9:16 Video Canvas",
        quotaBadge = "1 req • 0/byte",
        isUnmetered = false
    ),
    MuzoEndpointSpec(
        path = "/api/v1/lyrics",
        method = "GET",
        title = "Syllable Lyrics",
        quotaBadge = "1 req",
        isUnmetered = false
    ),
    MuzoEndpointSpec(
        path = "/api/v1/metadata",
        method = "GET",
        title = "Track & Counterpart",
        quotaBadge = "1 req",
        isUnmetered = false
    ),
    MuzoEndpointSpec(
        path = "/api/v1/ytm/song",
        method = "GET",
        title = "YTM Data Endpoints",
        quotaBadge = "0.25 req",
        isUnmetered = false
    ),
    MuzoEndpointSpec(
        path = "/api/v1/stream/add",
        method = "POST",
        title = "Catalog Ingest",
        quotaBadge = "Free • Open",
        isUnmetered = true
    ),
    MuzoEndpointSpec(
        path = "/api/v1/health",
        method = "GET",
        title = "Cluster Health",
        quotaBadge = "Free",
        isUnmetered = true
    ),
    MuzoEndpointSpec(
        path = "/api/v1/stats",
        method = "GET",
        title = "Fleet Telemetry",
        quotaBadge = "Free",
        isUnmetered = true
    )
)

private val MUZO_STREAM_PREFS = listOf(
    MuzoStreamPref.LOSSLESS_FLAC,
    MuzoStreamPref.M4A_320K,
    MuzoStreamPref.AUTO
)

private val DEFAULT_EDGE_NODES by lazy {
    com.codetrio.spatialflow.data.muzo.MuzoApiClient.configuredEdgeNodes()
}

@Composable
fun MuzoSettingsScreen(
    navController: androidx.navigation.NavController? = null,
    onNavigateBack: () -> Unit = { navController?.navigateUp() },
    viewModel: MuzoViewModel = viewModel()
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val isConfigured by viewModel.isConfigured.collectAsStateWithLifecycle()

    var showKeyDialog by remember { mutableStateOf(false) }
    var showVoucherDialog by remember { mutableStateOf(false) }
    var showRollKeyDialog by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showSocialBoostDialog by remember { mutableStateOf(false) }

    val onConnectKey = remember(viewModel, haptic) {
        { key: String ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.verifyAndSaveKey(key) { _, msg ->
                SnackbarController.showMessage(msg)
            }
        }
    }
    val onRefresh = remember(viewModel, haptic) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.refresh()
        }
    }
    val onChangeKey = remember { { showKeyDialog = true } }
    val onDisconnect = remember(viewModel, haptic) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.clearAccount()
            SnackbarController.showMessage("Muzo account disconnected")
        }
    }
    val onPrefChanged = remember(viewModel, haptic) {
        { pref: MuzoStreamPref ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.updateStreamPref(pref)
        }
    }
    val onToggleLyricsQuota = remember(viewModel, haptic) {
        { enabled: Boolean ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.toggleLyricsQuota(enabled)
        }
    }
    val onToggleCanvas = remember(viewModel, haptic) {
        { enabled: Boolean ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.toggleCanvas(enabled)
        }
    }
    val onPingAll = remember(viewModel, haptic) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.pingAllEndpoints()
        }
    }
    val onCheckEndpoint = remember(viewModel, haptic) {
        { path: String ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.pingEndpoint(path)
        }
    }
    val onOpenVouchers = remember { { showVoucherDialog = true } }
    val onOpenSocialBoost = remember { { showSocialBoostDialog = true } }
    val onOpenRollKey = remember { { showRollKeyDialog = true } }
    val onOpenSecurity = remember { { showSecurityDialog = true } }
    val onOpenConsole = remember(context) {
        {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://data.kouzu.in/console"))
                )
            }.onFailure {
                SnackbarController.showMessage("No browser app found to open link")
            }
            Unit
        }
    }
    val onOpenContributor = remember(context) {
        {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Shashwat-CODING"))
                )
            }.onFailure {
                SnackbarController.showMessage("No browser app found to open link")
            }
            Unit
        }
    }

    androidx.compose.runtime.LaunchedEffect(isConfigured) {
        if (isConfigured) {
            viewModel.refresh()
        }
    }

    SettingsScaffold(
        title = "Muzo Data API",
        onBack = onNavigateBack
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            if (!isConfigured) {
                // -------------------------------------------------------------
                // DISCONNECTED STATE: Deezer-style Clean Connect Hero
                // -------------------------------------------------------------
                item(key = "connect_header", contentType = "section_header") {
                    MuzoSectionHeader(title = "Connect Account")
                }

                item(key = "connect_hero", contentType = "connect_hero") {
                    MuzoConnectHeroSection(
                        viewModel = viewModel,
                        onConnectKey = onConnectKey,
                        onOpenConsole = onOpenConsole
                    )
                }
            } else {
                // -------------------------------------------------------------
                // CONNECTED STATE: Segmented Connected Lists Everywhere
                // -------------------------------------------------------------
                item(key = "account_header", contentType = "section_header") {
                    MuzoSectionHeader(title = "Account Status")
                }

                item(key = "account_list", contentType = "account_list") {
                    MuzoConnectedAccountSection(
                        viewModel = viewModel,
                        onRefresh = onRefresh,
                        onChangeKey = onChangeKey,
                        onDisconnect = onDisconnect
                    )
                }

                // 1. Audio & Quota Controls (Segmented Connected List)
                item(key = "streaming_header", contentType = "section_header") {
                    MuzoSectionHeader(
                        title = "Streaming & Quota Controls",
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
                item(key = "streaming_controls", contentType = "streaming_controls") {
                    MuzoStreamingQuotaSection(
                        viewModel = viewModel,
                        onPrefChanged = onPrefChanged,
                        onToggleLyricsQuota = onToggleLyricsQuota,
                        onToggleCanvas = onToggleCanvas
                    )
                }

                // 2. Cloudflare Edge CDN Nodes (Segmented Connected List with Unsqueezed Pill)
                item(key = "edge_nodes_header", contentType = "section_header") {
                    val edgeNodesList by viewModel.edgeNodes.collectAsStateWithLifecycle()
                    val onlineCount = edgeNodesList.count { it.isOnline }
                    MuzoSectionHeader(
                        title = "Cloudflare Edge CDNs",
                        modifier = Modifier.padding(top = 16.dp),
                        action = {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "$onlineCount Online",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    )
                }
                item(key = "edge_nodes_list", contentType = "edge_nodes_list") {
                    MuzoEdgeNodesSection(viewModel = viewModel)
                }

                // 3. API Endpoints & Health Check (Segmented Connected List with Unsqueezed Button)
                item(key = "endpoints_header", contentType = "section_header") {
                    MuzoSectionHeader(
                        title = "API Endpoints & Status",
                        modifier = Modifier.padding(top = 16.dp),
                        action = {
                            FilledTonalButton(
                                onClick = onPingAll,
                                shapes = ExpressiveButtonTokens.shapes(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Check All",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    )
                }
                item(key = "endpoints_list", contentType = "endpoints_list") {
                    MuzoEndpointsSection(
                        viewModel = viewModel,
                        onCheckEndpoint = onCheckEndpoint
                    )
                }

                // 4. Key & Quota Management (Segmented Connected List)
                item(key = "key_mgmt_header", contentType = "section_header") {
                    MuzoSectionHeader(
                        title = "Key & Quota Management",
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
                item(key = "key_mgmt_list", contentType = "key_mgmt_list") {
                    MuzoKeyManagementConnectedList(
                        onOpenVouchers = onOpenVouchers,
                        onOpenSocialBoost = onOpenSocialBoost,
                        onOpenRollKey = onOpenRollKey,
                        onOpenSecurity = onOpenSecurity,
                        onOpenConsole = onOpenConsole
                    )
                }

                // 5. Contributor Section (Segmented List)
                item(key = "contributor_header", contentType = "section_header") {
                    MuzoSectionHeader(
                        title = "Contributor",
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
                item(key = "contributor_card", contentType = "contributor_card") {
                    Surface(
                        shape = getSettingsSegmentedShape(0, 1),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ListItem(
                            modifier = Modifier.clickable(onClick = onOpenContributor),
                            leadingContent = {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_muzo),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            },
                            headlineContent = {
                                Text(
                                    text = "Shashwat (Shashwat-CODING)",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = "Muzo Data API Creator • github.com/Shashwat-CODING",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------
    // DIALOGS: Key Change, Vouchers, Roll Key, Zero-Trust
    // -----------------------------------------------------------------
    if (showKeyDialog) {
        val currentApiKey by viewModel.apiKey.collectAsStateWithLifecycle()
        MuzoChangeKeyDialog(
            currentKey = currentApiKey,
            onDismiss = { showKeyDialog = false },
            onSave = { newKey ->
                showKeyDialog = false
                viewModel.verifyAndSaveKey(newKey) { _, msg ->
                    SnackbarController.showMessage(msg)
                }
            }
        )
    }

    if (showVoucherDialog) {
        MuzoVoucherDialog(
            onDismiss = { showVoucherDialog = false },
            onCheck = { code, cb -> viewModel.checkPromoCode(code, cb) },
            onRedeem = { code, cb ->
                viewModel.redeemPromoCode(code) { success, msg ->
                    if (success) {
                        SnackbarController.showMessage(msg)
                    }
                    cb(success, msg)
                }
            }
        )
    }

    if (showRollKeyDialog) {
        AlertDialog(
            onDismissRequest = { showRollKeyDialog = false },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = {
                Text(
                    "Roll API Key",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "This will immediately revoke your active key across all Cloudflare Edge CDNs and provision a brand new live token. All apps using the old key will stop working until updated.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRollKeyDialog = false
                        viewModel.regenerateApiKey { _, msg ->
                            SnackbarController.showMessage(msg)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Regenerate Immediately", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRollKeyDialog = false }, shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp)
        )
    }

    if (showSecurityDialog) {
        val currentUserProfile by viewModel.userProfile.collectAsStateWithLifecycle()
        MuzoSecurityAllowlistDialog(
            currentIps = currentUserProfile?.allowedIps.orEmpty(),
            currentOrigins = currentUserProfile?.allowedOrigins.orEmpty(),
            onDismiss = { showSecurityDialog = false },
            onSave = { ips, origins ->
                showSecurityDialog = false
                viewModel.updateSecurityAllowlists(ips, origins) { _, msg ->
                    SnackbarController.showMessage(msg)
                }
            }
        )
    }

    if (showSocialBoostDialog) {
        MuzoSocialBoostDialog(
            onDismiss = { showSocialBoostDialog = false },
            onSubmit = { postUrl ->
                viewModel.submitSocialPost(postUrl) { success, msg ->
                    SnackbarController.showMessage(msg)
                    if (success) showSocialBoostDialog = false
                }
            }
        )
    }
}

@Composable
private fun MuzoConnectHeroSection(
    viewModel: MuzoViewModel,
    onConnectKey: (String) -> Unit,
    onOpenConsole: () -> Unit
) {
    val isActionLoading by viewModel.isActionLoading.collectAsStateWithLifecycle()
    MuzoConnectHeroCard(
        isConnecting = isActionLoading,
        onConnectKey = onConnectKey,
        onOpenConsole = onOpenConsole
    )
}

@Composable
private fun MuzoConnectedAccountSection(
    viewModel: MuzoViewModel,
    onRefresh: () -> Unit,
    onChangeKey: () -> Unit,
    onDisconnect: () -> Unit
) {
    val apiKey by viewModel.apiKey.collectAsStateWithLifecycle()
    val userAccount by viewModel.userAccount.collectAsStateWithLifecycle()
    val userUsage by viewModel.userUsage.collectAsStateWithLifecycle()
    MuzoConnectedAccountConnectedList(
        apiKey = apiKey,
        userAccount = userAccount,
        userUsage = userUsage,
        onRefresh = onRefresh,
        onChangeKey = onChangeKey,
        onDisconnect = onDisconnect
    )
}

@Composable
private fun MuzoStreamingQuotaSection(
    viewModel: MuzoViewModel,
    onPrefChanged: (MuzoStreamPref) -> Unit,
    onToggleLyricsQuota: (Boolean) -> Unit,
    onToggleCanvas: (Boolean) -> Unit
) {
    val streamPref by viewModel.streamPref.collectAsStateWithLifecycle()
    val isLyricsQuotaEnabled by viewModel.isLyricsQuotaEnabled.collectAsStateWithLifecycle()
    val canvasEnabled by viewModel.canvasEnabled.collectAsStateWithLifecycle()
    MuzoStreamingQuotaConnectedList(
        streamPref = streamPref,
        onPrefChanged = onPrefChanged,
        isLyricsQuotaEnabled = isLyricsQuotaEnabled,
        onToggleLyricsQuota = onToggleLyricsQuota,
        canvasEnabled = canvasEnabled,
        onToggleCanvas = onToggleCanvas
    )
}

@Composable
private fun MuzoEdgeNodesSection(viewModel: MuzoViewModel) {
    val edgeNodes by viewModel.edgeNodes.collectAsStateWithLifecycle()
    MuzoEdgeNodesConnectedList(edgeNodes = edgeNodes)
}

@Composable
private fun MuzoEndpointsSection(
    viewModel: MuzoViewModel,
    onCheckEndpoint: (String) -> Unit
) {
    val endpointStatuses by viewModel.endpointStatuses.collectAsStateWithLifecycle()
    MuzoEndpointsConnectedList(
        endpointStatuses = endpointStatuses,
        onCheckEndpoint = onCheckEndpoint
    )
}

// =====================================================================
// SECTION HEADER: Full-Width Space-Between Layout (Never Squeezed)
// =====================================================================
@Composable
private fun MuzoSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = GoogleSansFlexTitle,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (action != null) {
            Spacer(modifier = Modifier.width(12.dp))
            action()
        }
    }
}

// =====================================================================
// COMPONENT 1: Disconnected Connect Hero (Deezer-Style)
// =====================================================================
@Composable
private fun MuzoConnectHeroCard(
    isConnecting: Boolean,
    onConnectKey: (String) -> Unit,
    onOpenConsole: () -> Unit
) {
    val context = LocalContext.current
    var keyInput by remember { mutableStateOf("") }

    SettingsCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_muzo),
                        contentDescription = "Muzo Logo",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Connect Muzo Data API",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "True lossless FLAC audio & syllable synced lyrics.",
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = {
                    com.codetrio.spatialflow.data.muzo.MuzoAccountManager.launchConnectFlow(context)
                },
                enabled = !isConnecting,
                shapes = ExpressiveButtonTokens.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Get & Connect Key Automatically",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel),
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onOpenConsole,
                enabled = !isConnecting,
                shapes = ExpressiveButtonTokens.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Open data.kouzu.in/console",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel),
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "How to get a free key (100 req/day, unlimited audio bytes):\n" +
                            "1. Tap \"Get & Connect Key Automatically\" to sign in at data.kouzu.in — your key links back automatically.\n" +
                            "2. Or open data.kouzu.in/console, copy your muzo_live_... key, and paste it below.",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text("Or paste Muzo API Key manually", fontFamily = GoogleSansFlexLabel) },
                placeholder = { Text("muzo_live_...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    IconButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                        if (!clip.isNullOrBlank()) {
                            keyInput = clip.trim()
                        }
                    },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = "Paste from clipboard")
                    }
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            FilledTonalButton(
                onClick = {
                    if (keyInput.isNotBlank()) {
                        onConnectKey(keyInput.trim())
                    }
                },
                enabled = keyInput.trim().length >= 10 && !isConnecting,
                shapes = ExpressiveButtonTokens.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isConnecting) {
                    LoadingIndicator(
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Verify & Connect Pasted Key", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// =====================================================================
// COMPONENT 2: Connected Account Segmented List
// =====================================================================
@Composable
private fun MuzoConnectedAccountConnectedList(
    apiKey: String,
    userAccount: com.codetrio.spatialflow.data.muzo.MuzoUserAccount? = null,
    userUsage: MuzoUserUsage?,
    onRefresh: () -> Unit,
    onChangeKey: () -> Unit,
    onDisconnect: () -> Unit
) {
    val totalItems = 3
    val dailyLimit = userUsage?.dailyLimit ?: 100
    val usageToday = userUsage?.usageToday ?: 0
    val remainingToday = userUsage?.remainingToday ?: (dailyLimit - usageToday).coerceAtLeast(0)
    val progress = (usageToday.toFloat() / dailyLimit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    val accountSubtitle = when {
        userAccount != null && !userAccount.name.isNullOrBlank() -> "${userAccount.name} (${userAccount.username ?: "dev"})"
        userAccount != null && !userAccount.username.isNullOrBlank() -> "@${userAccount.username}"
        userAccount != null && !userAccount.email.isNullOrBlank() -> userAccount.email.orEmpty()
        else -> "24-bit Studio FLAC • High Fidelity"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // Item 0: Key & Tier Status Row
        Surface(
            shape = getSettingsSegmentedShape(0, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_muzo),
                                contentDescription = "Muzo",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                headlineContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (apiKey.length > 14) "${apiKey.take(12)}••••" else "Muzo Live Key",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexTitle),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = userUsage?.validityLabel ?: "Active Developer Key",
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                supportingContent = {
                    Text(
                        text = accountSubtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingContent = {
                    IconButton(onClick = onDisconnect, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Disconnect",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }

        // Item 1: Big Request Counter & Quota Progress Showcase
        Surface(
            shape = getSettingsSegmentedShape(1, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Daily Requests",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "$remainingToday",
                                style = MaterialTheme.typography.displayMedium.copy(
                                    fontFamily = GoogleSansFlexTitle,
                                    fontSize = 38.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = " / $dailyLimit left",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexBody),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "$usageToday Used Today",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = if (progress > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }

        // Item 2: Key Actions (Change / Refresh)
        Surface(
            shape = getSettingsSegmentedShape(2, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                headlineContent = {
                    Text(
                        text = "Account & Token Actions",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexTitle),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                supportingContent = {
                    Text(
                        text = "Manage token or refresh usage",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onChangeKey,
                            shapes = ExpressiveButtonTokens.shapes(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Change", style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel), fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = onRefresh,
                            shapes = ExpressiveButtonTokens.shapes(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Refresh", style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel), fontWeight = FontWeight.Bold)
                        }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

// =====================================================================
// COMPONENT 3: Streaming & Quota Connected List
// =====================================================================
@Composable
private fun MuzoStreamingQuotaConnectedList(
    streamPref: MuzoStreamPref,
    onPrefChanged: (MuzoStreamPref) -> Unit,
    isLyricsQuotaEnabled: Boolean,
    onToggleLyricsQuota: (Boolean) -> Unit,
    canvasEnabled: Boolean,
    onToggleCanvas: (Boolean) -> Unit
) {
    val totalItems = 3

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // Item 0: Audio Quality Tier Selector
        Surface(
            shape = getSettingsSegmentedShape(0, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_muzo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Preferred Streaming Quality Tier",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Unmetered edge streaming with auto-fallback",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                ExpressiveConnectedButtonGroup(
                    items = MUZO_STREAM_PREFS,
                    selectedItem = streamPref,
                    onItemSelected = onPrefChanged,
                    modifier = Modifier.fillMaxWidth()
                ) { item, _ ->
                    val title = when (item) {
                        MuzoStreamPref.LOSSLESS_FLAC -> "Lossless FLAC"
                        MuzoStreamPref.M4A_320K -> "320k M4A"
                        MuzoStreamPref.AUTO -> "Auto Fallback"
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Item 1: Syllable Lyrics Quota Toggle
        Surface(
            shape = getSettingsSegmentedShape(1, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                headlineContent = {
                    Text(
                        text = "Sync Lyrics Quota",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                supportingContent = {
                    Text(
                        text = "Uses 1 req/track. Turn off to save quota.",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Switch(
                        checked = isLyricsQuotaEnabled,
                        onCheckedChange = onToggleLyricsQuota
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }

        // Item 2: Vertical Video Canvas Loops Toggle
        Surface(
            shape = getSettingsSegmentedShape(2, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                headlineContent = {
                    Text(
                        text = "Stream 9:16 Canvas Loops",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                supportingContent = {
                    Text(
                        text = "Vertical looping video (Unmetered CDN).",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Switch(
                        checked = canvasEnabled,
                        onToggleCanvas
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

// =====================================================================
// COMPONENT 4: Cloudflare Edge CDN Nodes Connected List
// =====================================================================
@Composable
private fun MuzoEdgeNodesConnectedList(
    edgeNodes: List<com.codetrio.spatialflow.data.muzo.MuzoEdgeNodeStatus>
) {
    val defaultNodes = if (edgeNodes.isEmpty()) DEFAULT_EDGE_NODES else edgeNodes

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        defaultNodes.forEachIndexed { index, node ->
            Surface(
                shape = getSettingsSegmentedShape(index, defaultNodes.size),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                ListItem(
                    leadingContent = {
                        Surface(
                            shape = CircleShape,
                            color = if (node.isOnline) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Dns,
                                    contentDescription = null,
                                    tint = if (node.isOnline) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    headlineContent = {
                        Text(
                            text = node.label.ifBlank { "Edge Node #${index + 1}" },
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexTitle),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    supportingContent = {
                        Text(
                            text = node.hostname,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Surface(
                            shape = CircleShape,
                            color = if (node.isOnline) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = when {
                                    !node.isOnline -> "Down"
                                    node.pingMs > 0L -> "${node.pingMs}ms"
                                    else -> "Ready"
                                },
                                color = if (node.isOnline) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
}

// =====================================================================
// COMPONENT 5: API Endpoints & Health Status Connected List
// =====================================================================
@Composable
private fun MuzoEndpointsConnectedList(
    endpointStatuses: Map<String, MuzoEndpointHealthStatus>,
    onCheckEndpoint: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        MUZO_ENDPOINTS.forEachIndexed { index, ep ->
            MuzoEndpointRow(
                index = index,
                totalCount = MUZO_ENDPOINTS.size,
                ep = ep,
                status = endpointStatuses[ep.path],
                onCheckEndpoint = onCheckEndpoint
            )
        }
    }
}

@Composable
private fun MuzoEndpointRow(
    index: Int,
    totalCount: Int,
    ep: MuzoEndpointSpec,
    status: MuzoEndpointHealthStatus?,
    onCheckEndpoint: (String) -> Unit
) {
    Surface(
        shape = getSettingsSegmentedShape(index, totalCount),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        ListItem(
            leadingContent = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = ep.method,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            },
            headlineContent = {
                Text(
                    text = ep.path,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexTitle),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            supportingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = ep.title,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (ep.isUnmetered) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = ep.quotaBadge,
                            color = if (ep.isUnmetered) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            },
            trailingContent = {
                when {
                    status?.isChecking == true -> {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    status?.isAlive == true -> {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Alive",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${status.latencyMs ?: 0}ms",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    status?.isAlive == false -> {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = "Failed",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = status.errorMessage ?: "Err",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel)
                                )
                            }
                        }
                    }
                    else -> {
                        FilledTonalButton(
                            onClick = { onCheckEndpoint(ep.path) },
                            shapes = ExpressiveButtonTokens.shapes(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text(
                                text = "Check",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

// =====================================================================
// COMPONENT 6: Key & Quota Management Connected List
// =====================================================================
@Composable
private fun MuzoKeyManagementConnectedList(
    onOpenVouchers: () -> Unit,
    onOpenSocialBoost: () -> Unit,
    onOpenRollKey: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenConsole: () -> Unit
) {
    val totalItems = 5

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        // Item 0: Voucher Redeem
        Surface(
            shape = getSettingsSegmentedShape(0, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenVouchers),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                headlineContent = {
                    Text("Redeem Voucher", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle), fontWeight = FontWeight.SemiBold)
                },
                supportingContent = {
                    Text("Upgrade daily quota up to 5,000", style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody), color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                trailingContent = {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }

        // Item 1: Social Post Quota Boost
        Surface(
            shape = getSettingsSegmentedShape(1, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenSocialBoost),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                headlineContent = {
                    Text("Post About Muzo (Quota Boost)", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle), fontWeight = FontWeight.SemiBold)
                },
                supportingContent = {
                    Text("500+ views earn 300–10,000 req/day", style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody), color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                trailingContent = {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }

        // Item 2: Roll Key
        Surface(
            shape = getSettingsSegmentedShape(2, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenRollKey),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                headlineContent = {
                    Text("Roll / Regenerate API Key", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle), fontWeight = FontWeight.SemiBold)
                },
                supportingContent = {
                    Text("Rotate key across all edge workers", style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody), color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                trailingContent = {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }

        // Item 3: Zero-Trust Security Allowlists
        Surface(
            shape = getSettingsSegmentedShape(3, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenSecurity),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                headlineContent = {
                    Text("Zero-Trust Security Allowlists", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle), fontWeight = FontWeight.SemiBold)
                },
                supportingContent = {
                    Text("Configure IP CIDRs and origins", style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody), color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                trailingContent = {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }

        // Item 4: Muzo Web Console
        Surface(
            shape = getSettingsSegmentedShape(4, totalItems),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenConsole),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                headlineContent = {
                    Text("Muzo Web Console", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle), fontWeight = FontWeight.SemiBold)
                },
                supportingContent = {
                    Text("Manage key on data.kouzu.in", style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody), color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                trailingContent = {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

// =====================================================================
// DIALOG 1: Change Key Dialog
// =====================================================================
@Composable
private fun MuzoChangeKeyDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val context = LocalContext.current
    var keyInput by remember { mutableStateOf(currentKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Update Muzo API Key", style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle)) },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Paste your live developer key from data.kouzu.in/console.",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text("Muzo API Key", fontFamily = GoogleSansFlexLabel) },
                    placeholder = { Text("muzo_live_...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                            if (!clip.isNullOrBlank()) keyInput = clip.trim()
                        },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = "Paste")
                        }
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(keyInput.trim()) },
                enabled = keyInput.trim().length >= 10,
                shapes = ExpressiveButtonTokens.shapes()) {
                Text("Save Key", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp)
    )
}

// =====================================================================
// DIALOG 2: Voucher Redemption Dialog
// =====================================================================
@Composable
private fun MuzoVoucherDialog(
    onDismiss: () -> Unit,
    onCheck: (String, (MuzoPromoCheckResult) -> Unit) -> Unit,
    onRedeem: (String, (Boolean, String) -> Unit) -> Unit
) {
    var promoCode by remember { mutableStateOf("") }
    var checkResult by remember { mutableStateOf<MuzoPromoCheckResult?>(null) }
    var redeemError by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }
    var isRedeeming by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Redeem Quota Voucher", style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle)) },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Vouchers upgrade your daily quota up to 5,000 req/day without payment.",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = promoCode,
                    onValueChange = {
                        promoCode = it.uppercase()
                        checkResult = null
                        redeemError = null
                    },
                    label = { Text("Voucher / Promo Code", fontFamily = GoogleSansFlexLabel) },
                    placeholder = { Text("e.g. PRO1MONTH") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                val statusText = redeemError ?: checkResult?.let { res ->
                    when {
                        res.alreadyRedeemed -> "Already redeemed on this account"
                        res.valid -> "Valid! Limit: ${res.dailyLimit} req/day (${res.remainingUses} left)"
                        else -> res.message ?: "Invalid or expired promo code"
                    }
                }
                val isPositiveStatus = redeemError == null && checkResult?.let { it.valid && !it.alreadyRedeemed } == true
                statusText?.let { text ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isPositiveStatus) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                            color = if (isPositiveStatus) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        redeemError = null
                        isChecking = true
                        onCheck(promoCode.trim()) { res ->
                            isChecking = false
                            checkResult = res
                        }
                    },
                    enabled = promoCode.isNotBlank() && !isChecking && !isRedeeming,
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text(if (isChecking) "Checking..." else "Check", style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel))
                }
                Button(
                    onClick = {
                        redeemError = null
                        isRedeeming = true
                        onRedeem(promoCode.trim()) { success, msg ->
                            isRedeeming = false
                            if (success) {
                                onDismiss()
                            } else {
                                redeemError = msg.ifBlank { "Voucher redemption failed" }
                            }
                        }
                    },
                    enabled = promoCode.isNotBlank() && !isChecking && !isRedeeming,
                    shapes = ExpressiveButtonTokens.shapes()) {
                    Text(if (isRedeeming) "Redeeming..." else "Redeem", style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Close", style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp)
    )
}

// =====================================================================
// DIALOG 3: Zero-Trust Security Dialog
// =====================================================================
@Composable
private fun MuzoSecurityAllowlistDialog(
    currentIps: List<String>,
    currentOrigins: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>, List<String>) -> Unit
) {
    var ipsInput by remember { mutableStateOf(currentIps.joinToString(", ")) }
    var originsInput by remember { mutableStateOf(currentOrigins.joinToString(", ")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Zero-Trust Security Allowlists", style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle)) },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Leave empty to allow all networks. Comma-separate entries.",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ipsInput,
                    onValueChange = { ipsInput = it },
                    label = { Text("Allowed IP Addresses (CIDR)", fontFamily = GoogleSansFlexLabel) },
                    placeholder = { Text("e.g. 192.168.1.1, 10.0.0.0/24") },
                    singleLine = false,
                    maxLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = originsInput,
                    onValueChange = { originsInput = it },
                    label = { Text("Allowed Origin Domains", fontFamily = GoogleSansFlexLabel) },
                    placeholder = { Text("e.g. https://myplayer.com") },
                    singleLine = false,
                    maxLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ips = ipsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    val origins = originsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onSave(ips, origins)
                },
                shapes = ExpressiveButtonTokens.shapes()) {
                Text("Save Allowlists", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun MuzoSocialBoostDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var postUrl by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Submit Social Post", style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle)) },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Share Muzo or Muzo Data on X, Instagram, YouTube, or TikTok. Posts with 500+ views earn 300–10,000 req/day.",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = postUrl,
                    onValueChange = { postUrl = it },
                    label = { Text("Post URL", fontFamily = GoogleSansFlexLabel) },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (postUrl.isNotBlank()) onSubmit(postUrl.trim()) },
                enabled = postUrl.trim().startsWith("http"),
                shapes = ExpressiveButtonTokens.shapes()) {
                Text("Submit", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp)
    )
}
