@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.discord

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.discord.DiscordAuthCoordinator
import com.codetrio.spatialflow.discord.DiscordAuthResult
import com.codetrio.spatialflow.discord.DiscordAuthSession
import com.codetrio.spatialflow.discord.DiscordOAuthRepository
import com.codetrio.spatialflow.discord.DiscordPresenceManager
import com.codetrio.spatialflow.service.AudioPlaybackService
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsGroupCard
import com.codetrio.spatialflow.ui.settings.SettingsHeader
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DiscordBlurple = Color(0xFF5865F2)
private val DiscordGreen = Color(0xFF57F287)
private val DiscordYellow = Color(0xFFFEE75C)
private val DiscordRed = Color(0xFFED4245)

private data class DiscordPrefsUiState(
    val session: DiscordAuthSession? = null,
    val rpcEnabled: Boolean = true,
    val stopOnPause: Boolean = false,
    val showAlbumArt: Boolean = true,
    val button1Enabled: Boolean = true,
    val button2Enabled: Boolean = true,
    val activityType: String = "LISTENING",
    val onlineStatus: String = "online",
    val isLoaded: Boolean = false,
)

@Composable
fun DiscordSettingsScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var uiState by remember { mutableStateOf(DiscordPrefsUiState()) }

    suspend fun refreshStateAsync() {
        uiState = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
            DiscordPrefsUiState(
                session = DiscordOAuthRepository.getStoredSession(context),
                rpcEnabled = prefs.getBoolean("discord_rpc_enabled", true),
                stopOnPause = prefs.getBoolean("discord_stop_on_pause", false),
                showAlbumArt = prefs.getBoolean("discord_show_album_art", true),
                button1Enabled = prefs.getBoolean("discord_button1_enabled", true),
                button2Enabled = prefs.getBoolean("discord_button2_enabled", true),
                activityType = prefs.getString("discord_activity_type", "LISTENING") ?: "LISTENING",
                onlineStatus = prefs.getString("discord_online_status", "online") ?: "online",
                isLoaded = true,
            )
        }
    }

    LaunchedEffect(Unit) {
        refreshStateAsync()
        DiscordAuthCoordinator.authResults.collectLatest { result ->
            when (result) {
                is DiscordAuthResult.Success -> {
                    SnackbarController.showMessage("Connected to Discord as ${result.account?.username ?: "User"}")
                    refreshStateAsync()
                    AudioPlaybackService.currentInstance?.let { service ->
                        coroutineScope.launch {
                            val song = service.currentSong
                            val pos = service.player.currentPosition
                            val playing = service.player.isPlaying
                            if (song != null) {
                                DiscordPresenceManager.updateNow(context, song, pos, !playing, playing)
                            }
                        }
                    }
                }
                is DiscordAuthResult.Failure -> {
                    SnackbarController.showMessage("Discord login error: ${result.message}")
                    refreshStateAsync()
                }
            }
        }
    }

    val isConnected = uiState.session != null

    SettingsScaffold(
        title = "Discord Rich Presence",
        onBack = { navController.popBackStack() },
    ) { paddingValues ->
        if (!uiState.isLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator(color = DiscordBlurple)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp),
            ) {
                item(key = "discord_account_header", contentType = "header") {
                    SettingsHeader(text = "Discord Account")
                }

                if (isConnected) {
                    val account = uiState.session?.account
                    item(key = "discord_connected_card", contentType = "connected_card") {
                        SettingsCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                if (!account?.avatarUrl.isNullOrEmpty()) {
                                    SpatialImage(
                                        model = account?.avatarUrl,
                                        contentDescription = "Discord Avatar",
                                        size = ImageSemanticSize.AvatarSmall,
                                        shape = CircleShape,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(52.dp),
                                    )
                                } else {
                                    Surface(
                                        shape = CircleShape,
                                        color = DiscordBlurple,
                                        modifier = Modifier.size(52.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_discord),
                                                contentDescription = "Discord Logo",
                                                tint = Color.White,
                                                modifier = Modifier.size(28.dp),
                                            )
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = account?.displayName?.ifBlank { account.username } ?: "Discord User",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Connected",
                                            tint = DiscordGreen,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = "@${account?.username ?: "connected"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            withContext(Dispatchers.IO) {
                                                DiscordOAuthRepository.clearSession(context)
                                            }
                                            DiscordPresenceManager.stop()
                                            refreshStateAsync()
                                            SnackbarController.showMessage("Discord disconnected")
                                        }
                                    },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                                        contentDescription = "Disconnect",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Disconnect")
                                }
                            }
                        }
                    }

                    item(key = "rpc_options_header", contentType = "header") {
                        SettingsHeader(text = "Rich Presence Options")
                    }
                    item(key = "rpc_options_group", contentType = "settings_group") {
                        val rpcItems = remember(uiState.rpcEnabled, uiState.stopOnPause, uiState.showAlbumArt) {
                            listOf<@Composable () -> Unit>(
                                {
                                    ListItem(
                                        leadingContent = {
                                            Icon(Icons.Rounded.Headphones, contentDescription = null)
                                        },
                                        headlineContent = {
                                            Text("Enable Rich Presence")
                                        },
                                        supportingContent = {
                                            Text("Broadcast current playback to Discord Gateway")
                                        },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.rpcEnabled,
                                                onCheckedChange = { checked ->
                                                    uiState = uiState.copy(rpcEnabled = checked)
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putBoolean("discord_rpc_enabled", checked) }
                                                    }
                                                    if (checked) {
                                                        AudioPlaybackService.currentInstance?.let { service ->
                                                            coroutineScope.launch {
                                                                val song = service.currentSong
                                                                val pos = service.player.currentPosition
                                                                val playing = service.player.isPlaying
                                                                if (song != null) {
                                                                    DiscordPresenceManager.updateNow(context, song, pos, !playing, playing)
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        coroutineScope.launch {
                                                            DiscordPresenceManager.clearNow(context)
                                                        }
                                                    }
                                                },
                                            )
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    )
                                },
                                {
                                    ListItem(
                                        leadingContent = {
                                            Icon(Icons.Rounded.PauseCircle, contentDescription = null)
                                        },
                                        headlineContent = {
                                            Text("Hide when Paused")
                                        },
                                        supportingContent = {
                                            Text("Immediately remove listening status when paused instead of showing a paused badge")
                                        },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.stopOnPause,
                                                onCheckedChange = { checked ->
                                                    uiState = uiState.copy(stopOnPause = checked)
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putBoolean("discord_stop_on_pause", checked) }
                                                    }
                                                },
                                            )
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    )
                                },
                                {
                                    ListItem(
                                        leadingContent = {
                                            Icon(Icons.Rounded.Image, contentDescription = null)
                                        },
                                        headlineContent = {
                                            Text("Show Album Artwork")
                                        },
                                        supportingContent = {
                                            Text("Display high-res cover art on your Discord profile via Discord asset proxy")
                                        },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.showAlbumArt,
                                                onCheckedChange = { checked ->
                                                    uiState = uiState.copy(showAlbumArt = checked)
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putBoolean("discord_show_album_art", checked) }
                                                    }
                                                },
                                            )
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    )
                                },
                            )
                        }
                        SettingsGroupCard(rpcItems)
                    }

                    item(key = "activity_config_header", contentType = "header") {
                        SettingsHeader(text = "Activity Configuration")
                    }
                    item(key = "activity_config_group", contentType = "settings_group") {
                        val activityItems = remember(uiState.activityType, uiState.onlineStatus) {
                            listOf<@Composable () -> Unit>(
                                {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "Activity Prefix",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            FilterChip(
                                                selected = uiState.activityType == "LISTENING",
                                                onClick = {
                                                    uiState = uiState.copy(activityType = "LISTENING")
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putString("discord_activity_type", "LISTENING") }
                                                    }
                                                },
                                                label = { Text("Listening to") },
                                            )
                                            FilterChip(
                                                selected = uiState.activityType == "PLAYING",
                                                onClick = {
                                                    uiState = uiState.copy(activityType = "PLAYING")
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putString("discord_activity_type", "PLAYING") }
                                                    }
                                                },
                                                label = { Text("Playing") },
                                            )
                                        }
                                    }
                                },
                                {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "Online Status",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            FilterChip(
                                                selected = uiState.onlineStatus == "online",
                                                onClick = {
                                                    uiState = uiState.copy(onlineStatus = "online")
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putString("discord_online_status", "online") }
                                                    }
                                                },
                                                label = { Text("Online") },
                                                leadingIcon = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .background(DiscordGreen, CircleShape),
                                                    )
                                                },
                                            )
                                            FilterChip(
                                                selected = uiState.onlineStatus == "idle",
                                                onClick = {
                                                    uiState = uiState.copy(onlineStatus = "idle")
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putString("discord_online_status", "idle") }
                                                    }
                                                },
                                                label = { Text("Idle") },
                                                leadingIcon = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .background(DiscordYellow, CircleShape),
                                                    )
                                                },
                                            )
                                            FilterChip(
                                                selected = uiState.onlineStatus == "dnd",
                                                onClick = {
                                                    uiState = uiState.copy(onlineStatus = "dnd")
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putString("discord_online_status", "dnd") }
                                                    }
                                                },
                                                label = { Text("Do Not Disturb") },
                                                leadingIcon = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .background(DiscordRed, CircleShape),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        SettingsGroupCard(activityItems)
                    }

                    item(key = "profile_buttons_header", contentType = "header") {
                        SettingsHeader(text = "Profile Action Buttons")
                    }
                    item(key = "profile_buttons_group", contentType = "settings_group") {
                        val buttonItems = remember(uiState.button1Enabled, uiState.button2Enabled) {
                            listOf<@Composable () -> Unit>(
                                {
                                    ListItem(
                                        leadingContent = {
                                            Icon(Icons.Rounded.SmartButton, contentDescription = null)
                                        },
                                        headlineContent = {
                                            Text("YouTube Music Button")
                                        },
                                        supportingContent = {
                                            Text("Add a clickable 'Listen on YouTube Music' button to your presence")
                                        },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.button1Enabled,
                                                onCheckedChange = { checked ->
                                                    uiState = uiState.copy(button1Enabled = checked)
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putBoolean("discord_button1_enabled", checked) }
                                                    }
                                                },
                                            )
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    )
                                },
                                {
                                    ListItem(
                                        leadingContent = {
                                            Icon(Icons.Rounded.SmartButton, contentDescription = null)
                                        },
                                        headlineContent = {
                                            Text("SpatialFlow Project Button")
                                        },
                                        supportingContent = {
                                            Text("Add a clickable 'SpatialFlow' button pointing to GitHub repository")
                                        },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.button2Enabled,
                                                onCheckedChange = { checked ->
                                                    uiState = uiState.copy(button2Enabled = checked)
                                                    coroutineScope.launch(Dispatchers.IO) {
                                                        context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
                                                            .edit { putBoolean("discord_button2_enabled", checked) }
                                                    }
                                                },
                                            )
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    )
                                },
                            )
                        }
                        SettingsGroupCard(buttonItems)
                    }

                    item(key = "force_sync_spacer", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    item(key = "force_sync_button", contentType = "action_button") {
                        FilledTonalButton(
                            onClick = {
                                AudioPlaybackService.currentInstance?.let { service ->
                                    coroutineScope.launch {
                                        val song = service.currentSong
                                        val pos = service.player.currentPosition
                                        val playing = service.player.isPlaying
                                        if (song != null) {
                                            val ok = DiscordPresenceManager.updateNow(context, song, pos, !playing, playing)
                                            if (ok) {
                                                SnackbarController.showMessage("Discord presence updated!")
                                            } else {
                                                SnackbarController.showMessage("Presence update queued")
                                            }
                                        } else {
                                            SnackbarController.showMessage("No track is currently loaded")
                                        }
                                    }
                                } ?: run {
                                    SnackbarController.showMessage("Playback service is idle")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ExpressiveButtonTokens.shapes()) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Force Sync Presence Now")
                        }
                    }
                } else {
                    item(key = "discord_connect_card", contentType = "connect_card") {
                        SettingsCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = DiscordBlurple,
                                        modifier = Modifier.size(52.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_discord),
                                                contentDescription = "Discord Logo",
                                                tint = Color.White,
                                                modifier = Modifier.size(28.dp),
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Connect Discord",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Display your current music in real-time as your Discord Rich Presence status.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        navController.navigate("discord_signin")
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = DiscordBlurple,
                                        contentColor = Color.White,
                                    ),
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Login,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Log In with Discord")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
