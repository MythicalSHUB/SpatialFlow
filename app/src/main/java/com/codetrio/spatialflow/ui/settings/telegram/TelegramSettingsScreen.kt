@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.telegram

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.content.Context
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.telegram.TdLibNativeLibrary
import com.codetrio.spatialflow.telegram.TelegramAuthState
import com.codetrio.spatialflow.telegram.TelegramClient
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsGroupCard
import com.codetrio.spatialflow.ui.settings.SettingsHeader
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.File

private val TelegramBlue = Color(0xFF2AABEE)

@Composable
fun TelegramSettingsScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val authState by TelegramClient.authState.collectAsStateWithLifecycle()
    val isReady = authState is TelegramAuthState.Ready

    var userProfile by remember { mutableStateOf<com.codetrio.spatialflow.telegram.TelegramAccount?>(null) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    var losslessOnly by remember { mutableStateOf(true) }
    var autoForward by remember { mutableStateOf(true) }
    var needsEngineDownload by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val (savedLossless, savedAutoForward, engineNeedsDownload) = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
            Triple(
                prefs.getBoolean("telegram_lossless_only", true),
                prefs.getBoolean("telegram_bot_forward_to_channel", true),
                TdLibNativeLibrary.needsDownload(context)
            )
        }
        losslessOnly = savedLossless
        autoForward = savedAutoForward
        needsEngineDownload = engineNeedsDownload
        TelegramClient.ensureStarted(context)
    }

    LaunchedEffect(isReady) {
        if (isReady) {
            runCatching {
                userProfile = TelegramClient.getMe()
            }
        } else {
            userProfile = null
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Log Out from Telegram?") },
            text = {
                Text(
                    "You will be disconnected from Telegram music channels and bots. " +
                        "Cached tracks already synced to your library playlists will remain."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showLogoutDialog = false
                        coroutineScope.launch {
                            TelegramClient.logOut()
                            SnackbarController.showMessage("Logged out from Telegram")
                        }
                    },
                    shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Log Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }, shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Cancel")
                }
            },
        )
    }

    SettingsScaffold(
        title = "Telegram",
        onBack = { navController.navigateUp() },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ── Account / Connection Hero Card ──────────────────────────────────
            item(key = "account_header", contentType = "header") {
                SettingsHeader("Account & Connection")
            }
            item(key = "account_card", contentType = "account_card") {
                SettingsCard {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = TelegramBlue,
                                modifier = Modifier.size(56.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_telegram),
                                        contentDescription = "Telegram",
                                        tint = Color.White,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                val displayName = remember(userProfile) {
                                    userProfile?.displayName?.ifBlank { "Telegram User" } ?: "Telegram"
                                }
                                Text(
                                    text = if (isReady) displayName else "Telegram Music",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = when {
                                        isReady -> "Connected • Lossless Streaming Active"
                                        authState is TelegramAuthState.WaitCode -> "Awaiting confirmation code..."
                                        authState is TelegramAuthState.WaitPassword -> "Awaiting 2FA password..."
                                        else -> "Connect to stream FLAC/ALAC from channels & bots"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isReady) Color(0xFF57F287) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (isReady && userProfile != null) {
                            val user = userProfile!!
                            val phone = user.phoneNumber?.takeIf { it.isNotBlank() }
                            val username = user.username?.takeIf { it.isNotBlank() }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!phone.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "+$phone",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                if (!username.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "@$username",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TelegramBlue,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = { navController.navigate("telegram_browse") },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Channels")
                                }

                                FilledTonalButton(
                                    onClick = { navController.navigate("telegram_bots") },
                                    modifier = Modifier.weight(1f),
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Icon(Icons.Rounded.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Music Bots")
                                }
                            }

                            OutlinedButton(
                                onClick = { showLogoutDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Disconnect Account")
                            }
                        } else {
                            Button(
                                onClick = { navController.navigate("telegram_login") },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Connect Telegram")
                            }
                        }
                    }
                }
            }

            // ── Dynamic Native Engine Status (If Applicable) ────────────────────
            item(key = "runtime_engine_section", contentType = "runtime_engine") {
                TelegramRuntimeEngineSection(
                    needsEngineDownload = needsEngineDownload,
                    onEngineReady = { needsEngineDownload = false },
                )
            }

            // ── Music & Streaming Preferences ──────────────────────────────────
            item(key = "prefs_header", contentType = "header") {
                SettingsHeader("Streaming & Library Preferences")
            }
            item(key = "prefs_group", contentType = "settings_group") {
                val prefItems = remember(losslessOnly, autoForward) {
                    listOf<@Composable () -> Unit>(
                        {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = TelegramBlue,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = "Lossless Audio Only",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        text = "Only index and stream FLAC, ALAC, WAV, and DSD tracks from channels",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = losslessOnly,
                                    onCheckedChange = { checked ->
                                        losslessOnly = checked
                                        coroutineScope.launch(Dispatchers.IO) {
                                            context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
                                                .edit { putBoolean("telegram_lossless_only", checked) }
                                        }
                                    },
                                )
                            }
                        },
                        {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Sync,
                                            contentDescription = null,
                                            tint = TelegramBlue,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = "Auto-forward Bot Songs",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        text = "Automatically forward songs downloaded from music bots to your saved Telegram channel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = autoForward,
                                    onCheckedChange = { checked ->
                                        autoForward = checked
                                        coroutineScope.launch(Dispatchers.IO) {
                                            context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
                                                .edit { putBoolean("telegram_bot_forward_to_channel", checked) }
                                        }
                                    },
                                )
                            }
                        },
                    )
                }
                SettingsGroupCard(prefItems)
            }

            // ── Maintenance & Cache ───────────────────────────────────────────
            item(key = "storage_header", contentType = "header") {
                SettingsHeader("Storage & Cache")
            }
            item(key = "storage_group", contentType = "settings_group") {
                val storageItems = remember(context) {
                    listOf<@Composable () -> Unit>(
                        {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = "Clear Telegram Artwork Cache",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        text = "Frees space by removing cached channel & album cover minithumbnails",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            val size = withContext(Dispatchers.IO) {
                                                val dir = File(context.cacheDir, "telegram_artwork")
                                                val computedSize = dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
                                                dir.deleteRecursively()
                                                computedSize
                                            }
                                            val mb = String.format(java.util.Locale.US, "%.1f MB", size / (1024f * 1024f))
                                            SnackbarController.showMessage("Cleared $mb of Telegram artwork cache")
                                        }
                                    },
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Text("Clear")
                                }
                            }
                        }
                    )
                }
                SettingsGroupCard(storageItems)
            }
        }
    }
}

@Composable
private fun TelegramRuntimeEngineSection(
    needsEngineDownload: Boolean,
    onEngineReady: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val downloadProgress by TelegramClient.nativeDownloadProgress.collectAsStateWithLifecycle()

    if (!needsEngineDownload && downloadProgress == null) return

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsHeader("Runtime Engine")
        SettingsCard {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = TelegramBlue,
                        modifier = Modifier.size(28.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TDLib Native Engine",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (downloadProgress != null) {
                                downloadProgress?.statusText ?: "Downloading native library..."
                            } else {
                                "Required for partial streaming & TDLib protocol"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (downloadProgress != null) {
                    val progressInfo = downloadProgress!!
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (progressInfo.progress >= 0f) {
                            LinearWavyProgressIndicator(
                                progress = { progressInfo.progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = TelegramBlue,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = progressInfo.statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = "${(progressInfo.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramBlue,
                                )
                            }
                        } else {
                            LinearWavyProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = TelegramBlue,
                            )
                            Text(
                                text = progressInfo.statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                val ok = TelegramClient.downloadNativeEngine(context)
                                if (ok) {
                                    onEngineReady()
                                    SnackbarController.showMessage("TDLib engine installed and ready!")
                                } else {
                                    val err = TdLibNativeLibrary.lastLoadError ?: "Engine download failed"
                                    SnackbarController.showMessage("Engine download failed: $err")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                        shapes = ExpressiveButtonTokens.shapes()) {
                        Text("Download Engine (~18MB)")
                    }
                }
            }
        }
    }
}
