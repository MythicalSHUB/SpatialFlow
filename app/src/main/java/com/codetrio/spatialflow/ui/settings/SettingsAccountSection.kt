@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.VpnKey
import com.codetrio.spatialflow.service.live.LivePresenceStatus
import com.codetrio.spatialflow.service.live.SpatialFlowLiveManager
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.codetrio.spatialflow.ui.SettingsViewModel
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.explore.AccountSwitcherBottomSheet
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.explore.YouTubeManualCookieBottomSheet
import com.codetrio.spatialflow.ui.muzocloud.MuzoCloudViewModel
import com.codetrio.spatialflow.ui.spotify.SpotifyManualTokenBottomSheet
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.innertube.AccountManager
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient
import com.codetrio.spatialflow.data.spotify.SpotifyPrefs
import com.codetrio.spatialflow.viewmodel.AccountViewModel
import com.codetrio.spatialflow.viewmodel.SpotifyAuthState
import com.codetrio.spatialflow.viewmodel.SpotifyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import com.codetrio.spatialflow.viewmodel.LastFmViewModel

@Composable
fun AccountScreen(
    navController: NavController,
    viewModel: SettingsViewModel,
    accountViewModel: AccountViewModel,
    spotifyViewModel: SpotifyViewModel,
    lastFmViewModel: LastFmViewModel
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        MuzoCloudClient.ensureInitialized(context)
    }

    val hostActivity = remember(context) { context.findComponentActivity() }
    val muzoCloudViewModel: MuzoCloudViewModel? = hostActivity?.let { viewModel(viewModelStoreOwner = it) }

    var showLiveBottomSheet by remember { mutableStateOf(false) }
    var showRegionBottomSheet by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }

    SettingsScaffold(
        title = "Account & Sync",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "header_connected_accounts", contentType = "header") {
                SettingsHeader("Connected Accounts")
            }
            item(key = "group_connected_accounts", contentType = "connected_accounts") {
                val ytCookies by viewModel.ytCookies.collectAsStateWithLifecycle()
                AllConnectorsGroup(
                    onNavigateRoute = { route -> navController.navigate(route) },
                    ytCookies = ytCookies,
                    onYtCookiesChange = { viewModel.setYtCookies(it) },
                    accountViewModel = accountViewModel,
                    spotifyViewModel = spotifyViewModel,
                    lastFmViewModel = lastFmViewModel,
                    middleSlot = { AccountContentRegionRow(onClick = { showRegionBottomSheet = true }) }
                )
            }

            item(key = "header_data_saving", contentType = "header") {
                SettingsHeader("Data Saving")
            }
            item(key = "group_data_saving", contentType = "data_saving") {
                SettingsGroupCard(listOf(
                    {
                        val dataSaver by viewModel.dataSaver.collectAsStateWithLifecycle()
                        DataSaverRow(dataSaver) { viewModel.setDataSaver(it) }
                    }
                ))
            }

            item(key = "header_sync_privacy", contentType = "header") {
                SettingsHeader("Sync & Privacy")
            }
            item(key = "group_sync_privacy", contentType = "sync_privacy") {
                val pauseHistory by viewModel.pauseHistory.collectAsStateWithLifecycle()
                AccountSyncAndPrivacyGroup(
                    pauseHistory = pauseHistory,
                    onPauseHistoryToggle = { viewModel.setPauseHistory(it) },
                    accountViewModel = accountViewModel,
                    muzoCloudViewModel = muzoCloudViewModel,
                    onOpenLiveStatus = { showLiveBottomSheet = true },
                    onOpenDiagnostics = { showDiagnosticsDialog = true }
                )
            }
        }
    }

    if (showLiveBottomSheet) {
        SpatialFlowLiveBottomSheet(
            onDismissRequest = { showLiveBottomSheet = false }
        )
    }

    if (showRegionBottomSheet) {
        YtmRegionSelectorBottomSheet(
            onDismissRequest = { showRegionBottomSheet = false }
        )
    }

    if (showDiagnosticsDialog) {
        AccountDiagnosticsDialog(
            onDismissRequest = { showDiagnosticsDialog = false }
        )
    }
}

@Composable
fun AllConnectorsGroup(
    onNavigateRoute: (String) -> Unit,
    ytCookies: String? = null,
    onYtCookiesChange: ((String?) -> Unit)? = null,
    accountViewModel: AccountViewModel? = null,
    spotifyViewModel: SpotifyViewModel? = null,
    lastFmViewModel: LastFmViewModel? = null,
    onSignInYouTube: () -> Unit = { onNavigateRoute("google_signin") },
    onSignInSpotify: () -> Unit = { onNavigateRoute("spotify_signin") },
    onMuzoCloudClick: () -> Unit = {
        onNavigateRoute(
            if (com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient.isLoggedIn.value) {
                "muzocloud_account"
            } else {
                "muzo_signin"
            }
        )
    },
    middleSlot: (@Composable () -> Unit)? = null
) {
    SettingsGroupCard(
        buildList {
            add {
                AccountYouTubeMusicRow(
                    onSignInClick = onSignInYouTube,
                    ytCookies = ytCookies,
                    onYtCookiesChange = onYtCookiesChange ?: {},
                    accountViewModel = accountViewModel
                )
            }
            if (middleSlot != null) {
                add(middleSlot)
            }
            add {
                AccountSpotifyRow(
                    onSignInClick = onSignInSpotify,
                    spotifyViewModel = spotifyViewModel
                )
            }
            add {
                AccountMuzoDataRow(onNavigateRoute = onNavigateRoute)
            }
            add {
                AccountMuzoCloudRow(onClick = onMuzoCloudClick)
            }
            add {
                AccountLastFmRow(
                    onNavigateRoute = onNavigateRoute,
                    lastFmViewModel = lastFmViewModel
                )
            }
            add {
                AccountDiscordRow(onNavigateRoute = onNavigateRoute)
            }
            add {
                AccountTelegramRow(onNavigateRoute = onNavigateRoute)
            }
            add {
                TidalAccountRow(onClick = { onNavigateRoute("tidal_settings") })
            }
            add {
                DeezerAccountRow(onClick = { onNavigateRoute("deezer_settings") })
            }
        }
    )
}

@Composable
private fun AccountYouTubeMusicRow(
    onSignInClick: () -> Unit,
    ytCookies: String?,
    onYtCookiesChange: (String?) -> Unit,
    accountViewModel: AccountViewModel?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ytProfile by (accountViewModel?.userProfile?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) })
    var storedPrefs by remember { mutableStateOf(false to "YouTube Music") }
    var showSwitcherSheet by remember { mutableStateOf(false) }
    var showManualCookieSheet by remember { mutableStateOf(false) }
    LaunchedEffect(ytCookies, ytProfile) {
        storedPrefs = withContext(Dispatchers.IO) {
            AccountManager.isLoggedIn(context) to AccountManager.getAccountName(context)
        }
    }
    val isYtLoggedIn = ytCookies != null || storedPrefs.first
    val ytName = ytProfile?.name ?: storedPrefs.second
    val ytAvatarUrl = ytProfile?.avatarUrl

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (isYtLoggedIn && accountViewModel != null) {
                    showSwitcherSheet = true
                } else {
                    onSignInClick()
                }
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isYtLoggedIn && !ytAvatarUrl.isNullOrEmpty()) {
            SpatialImage(
                model = ytAvatarUrl,
                contentDescription = "YouTube Avatar",
                size = ImageSemanticSize.AvatarSmall,
                shape = CircleShape,
                innerBorder = null,
                showShimmer = false,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_youtube_music),
                        contentDescription = "YouTube Music",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isYtLoggedIn) ytName else "YouTube Music (Not Linked)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isYtLoggedIn) (ytProfile?.email ?: "YouTube Library & History Synced") else "Tap to sign in to YouTube Music",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isYtLoggedIn) {
            IconButton(
                onClick = {
                    scope.launch {
                        val cookie = withContext(Dispatchers.IO) {
                            AccountManager.getAuthCookie(context).orEmpty()
                        }
                        copySecretToClipboard(
                            context = context,
                            label = "YouTube Music Cookie",
                            secret = cookie,
                            successMessage = "YouTube cookie copied",
                            emptyMessage = "No YouTube cookie found"
                        )
                    }
                },
                shapes = ExpressiveButtonTokens.iconShapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy YouTube Cookie",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = {
                    onYtCookiesChange(null)
                    accountViewModel?.logout()
                },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Log Out", maxLines = 1)
            }
        } else {
            if (accountViewModel != null) {
                IconButton(
                    onClick = { showManualCookieSheet = true },
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VpnKey,
                        contentDescription = "Enter YouTube Cookie Manually",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = onSignInClick,
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Log In", maxLines = 1)
            }
        }
    }

    if (showSwitcherSheet && accountViewModel != null) {
        AccountSwitcherBottomSheet(
            viewModel = accountViewModel,
            onDismissRequest = { showSwitcherSheet = false },
            onAddAccount = {
                showSwitcherSheet = false
                onSignInClick()
            }
        )
    }

    if (showManualCookieSheet && accountViewModel != null) {
        YouTubeManualCookieBottomSheet(
            onDismissRequest = { showManualCookieSheet = false },
            accountViewModel = accountViewModel,
            onLoginSuccess = { name ->
                scope.launch {
                    val cookie = withContext(Dispatchers.IO) {
                        AccountManager.getAuthCookie(context)
                    }
                    onYtCookiesChange(cookie)
                    SnackbarController.showMessage("Signed in to $name")
                }
            }
        )
    }
}

/**
 * Displays the active YouTube Music content region row and triggers the region selector sheet.
 */
@Composable
fun AccountContentRegionRow(onClick: () -> Unit) {
    val context = LocalContext.current
    val currentRegion by com.codetrio.spatialflow.data.innertube.YtmRegionManager.currentRegionFlow.collectAsStateWithLifecycle()
    val regionDisplayName = remember(currentRegion) {
        com.codetrio.spatialflow.data.innertube.YtmRegionManager.getRegionDisplayName(context)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Content Region",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$regionDisplayName • Tap to change",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
            contentDescription = "Select Region",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun AccountSpotifyRow(
    onSignInClick: () -> Unit,
    spotifyViewModel: SpotifyViewModel?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spotifyAuthState by (spotifyViewModel?.authState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(SpotifyAuthState.NOT_CONNECTED) })
    val spotifyAccountName by (spotifyViewModel?.accountName?.collectAsStateWithLifecycle() ?: remember { mutableStateOf("") })
    val spotifyAvatarUrlState by (spotifyViewModel?.accountAvatarUrl?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) })
    var showManualTokenSheet by remember { mutableStateOf(false) }

    var storedSpotify by remember { mutableStateOf(Triple(false, "", null as String?)) }
    LaunchedEffect(spotifyAuthState) {
        storedSpotify = withContext(Dispatchers.IO) {
            Triple(
                SpotifyPrefs.isConnected(context),
                SpotifyPrefs.getAccountName(context),
                SpotifyPrefs.getAccountAvatarUrl(context)
            )
        }
    }

    val isSpotifyConnected = spotifyAuthState == SpotifyAuthState.CONNECTED || storedSpotify.first
    val spotifyName = spotifyAccountName.ifEmpty { storedSpotify.second.ifEmpty { "Spotify Account" } }
    val spotifyAvatarUrl = spotifyAvatarUrlState ?: storedSpotify.third

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (!isSpotifyConnected) {
                    onSignInClick()
                }
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isSpotifyConnected && !spotifyAvatarUrl.isNullOrEmpty()) {
            SpatialImage(
                model = spotifyAvatarUrl,
                contentDescription = "Spotify Avatar",
                size = ImageSemanticSize.AvatarSmall,
                shape = CircleShape,
                innerBorder = null,
                showShimmer = false,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_spotify_logo),
                        contentDescription = "Spotify Logo",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isSpotifyConnected) spotifyName else "Spotify (Not Linked)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isSpotifyConnected) "Spotify Library & Playlists Synced" else "Tap to sign in to Spotify",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isSpotifyConnected) {
            IconButton(
                onClick = {
                    scope.launch {
                        val token = withContext(Dispatchers.IO) {
                            SpotifyPrefs.getSpDc(context).ifBlank { SpotifyPrefs.getAccessToken(context) }
                        }
                        copySecretToClipboard(
                            context = context,
                            label = "Spotify Token",
                            secret = token,
                            successMessage = "Spotify token copied",
                            emptyMessage = "No Spotify token found"
                        )
                    }
                },
                shapes = ExpressiveButtonTokens.iconShapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy Spotify Token",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = {
                    spotifyViewModel?.logout()
                    SpotifyPrefs.clearAll(context)
                    storedSpotify = Triple(false, "", null)
                },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Log Out", maxLines = 1)
            }
        } else {
            if (spotifyViewModel != null) {
                IconButton(
                    onClick = { showManualTokenSheet = true },
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VpnKey,
                        contentDescription = "Enter Spotify Token Manually",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = onSignInClick,
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Log In", maxLines = 1)
            }
        }
    }

    if (showManualTokenSheet && spotifyViewModel != null) {
        SpotifyManualTokenBottomSheet(
            onDismissRequest = { showManualTokenSheet = false },
            spotifyViewModel = spotifyViewModel,
            onLoginSuccess = { name ->
                storedSpotify = Triple(true, name.ifBlank { "Spotify Account" }, SpotifyPrefs.getAccountAvatarUrl(context))
                SnackbarController.showMessage("Signed in as ${name.ifBlank { "Spotify User" }}")
            }
        )
    }
}

@Composable
private fun AccountLastFmRow(
    onNavigateRoute: (String) -> Unit,
    lastFmViewModel: LastFmViewModel?
) {
    val context = LocalContext.current
    val vmLoggedIn = lastFmViewModel?.isLoggedIn?.collectAsStateWithLifecycle()?.value
    val vmUsername = lastFmViewModel?.username?.collectAsStateWithLifecycle()?.value
    val vmAvatar = lastFmViewModel?.avatarUrl?.collectAsStateWithLifecycle()?.value
    val vmCount = lastFmViewModel?.scrobbleCount?.collectAsStateWithLifecycle()?.value

    var fallback by remember { mutableStateOf(Triple(false, "", null as String?) to 0L) }
    LaunchedEffect(lastFmViewModel == null) {
        if (lastFmViewModel == null) {
            fallback = withContext(Dispatchers.IO) {
                Triple(
                    com.codetrio.spatialflow.data.lastfm.LastFmPrefs.isLoggedIn(context),
                    com.codetrio.spatialflow.data.lastfm.LastFmPrefs.getUsername(context),
                    com.codetrio.spatialflow.data.lastfm.LastFmPrefs.getAvatarUrl(context)
                ) to com.codetrio.spatialflow.data.lastfm.LastFmPrefs.getScrobbleCount(context)
            }
        }
    }

    val lastFmLoggedIn = vmLoggedIn ?: fallback.first.first
    val lastFmUsername = vmUsername ?: fallback.first.second
    val lastFmAvatar = vmAvatar ?: fallback.first.third
    val lastFmScrobbleCount = vmCount ?: fallback.second

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (lastFmLoggedIn && !lastFmAvatar.isNullOrEmpty()) {
            SpatialImage(
                model = lastFmAvatar,
                contentDescription = "Last.fm Avatar",
                size = ImageSemanticSize.AvatarSmall,
                shape = CircleShape,
                innerBorder = null,
                showShimmer = false,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lastfm),
                        contentDescription = "Last.fm",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (lastFmLoggedIn) lastFmUsername else "Last.fm (Not Linked)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (lastFmLoggedIn) {
                    if (lastFmScrobbleCount > 0) "$lastFmScrobbleCount scrobbles • Tap for settings" else "Scrobbler Active • Tap for settings"
                } else {
                    "Tap to connect Last.fm scrobbler"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (lastFmLoggedIn) {
            FilledTonalButton(
                onClick = { onNavigateRoute("lastfm_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Settings")
            }
        } else {
            Button(
                onClick = { onNavigateRoute("lastfm_signin") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Log In")
            }
        }
    }
}

@Composable
private fun AccountDiscordRow(onNavigateRoute: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var discordSession by remember { mutableStateOf<com.codetrio.spatialflow.discord.DiscordAuthSession?>(null) }

    LaunchedEffect(Unit) {
        discordSession = withContext(Dispatchers.IO) {
            com.codetrio.spatialflow.discord.DiscordOAuthRepository.getStoredSession(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    discordSession = withContext(Dispatchers.IO) {
                        com.codetrio.spatialflow.discord.DiscordOAuthRepository.getStoredSession(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isDiscordConnected = discordSession != null
    val discordName = discordSession?.account?.displayName?.ifBlank { discordSession?.account?.username } ?: "Discord User"
    val discordAvatar = discordSession?.account?.avatarUrl

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isDiscordConnected && !discordAvatar.isNullOrEmpty()) {
            SpatialImage(
                model = discordAvatar,
                contentDescription = "Discord Avatar",
                size = ImageSemanticSize.AvatarSmall,
                shape = CircleShape,
                innerBorder = null,
                showShimmer = false,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Surface(
                shape = CircleShape,
                color = Color(0xFF5865F2),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_discord),
                        contentDescription = "Discord",
                        tint = Color.White,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isDiscordConnected) discordName else "Discord",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isDiscordConnected) "Rich Presence Active • Tap for settings" else "Display current music as Discord status",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isDiscordConnected) {
            FilledTonalButton(
                onClick = { onNavigateRoute("discord_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Settings")
            }
        } else {
            Button(
                onClick = { onNavigateRoute("discord_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Connect")
            }
        }
    }
}

@Composable
private fun AccountTelegramRow(onNavigateRoute: (String) -> Unit) {
    val tgAuthState by com.codetrio.spatialflow.telegram.TelegramClient.authState.collectAsStateWithLifecycle()
    val isTgConnected = tgAuthState is com.codetrio.spatialflow.telegram.TelegramAuthState.Ready
    val tgAccount = com.codetrio.spatialflow.telegram.TelegramClient.account
    val tgName = tgAccount?.let {
        listOfNotNull(it.firstName, it.lastName).filter { s -> s.isNotBlank() }.joinToString(" ")
    }?.ifBlank { null } ?: "Telegram User"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xFF2AABEE),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_telegram),
                    contentDescription = "Telegram",
                    tint = Color.White,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isTgConnected) tgName else "Telegram",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isTgConnected) "Lossless Channels & Bots Connected" else "Stream FLAC/ALAC from channels & bots",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isTgConnected) {
            FilledTonalButton(
                onClick = { onNavigateRoute("telegram_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Settings")
            }
        } else {
            Button(
                onClick = { onNavigateRoute("telegram_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Connect")
            }
        }
    }
}

@Composable
private fun AccountMuzoDataRow(onNavigateRoute: (String) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        com.codetrio.spatialflow.data.muzo.MuzoAccountManager.ensureInitialized(context)
    }
    val isMuzoConnected by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.isConfigured.collectAsStateWithLifecycle()
    val muzoAccount by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.userAccount.collectAsStateWithLifecycle()
    val muzoRemaining by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.quotaRemaining.collectAsStateWithLifecycle()
    val muzoLimit by com.codetrio.spatialflow.data.muzo.MuzoAccountManager.quotaLimit.collectAsStateWithLifecycle()
    val muzoDisplayName = muzoAccount?.name?.takeIf { it.isNotBlank() }
        ?: muzoAccount?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
        ?: muzoAccount?.email?.takeIf { it.isNotBlank() }
        ?: "Muzo Data"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onNavigateRoute("muzo_settings") }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_muzo),
                    contentDescription = "Muzo Data",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isMuzoConnected) muzoDisplayName else "Muzo Data (Not Linked)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isMuzoConnected) {
                    "$muzoRemaining/$muzoLimit reqs left today • Unlimited FLAC"
                } else {
                    "Connect for lossless FLAC, canvas & lyrics"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isMuzoConnected) {
            FilledTonalButton(
                onClick = { onNavigateRoute("muzo_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Dashboard")
            }
        } else {
            Button(
                onClick = { onNavigateRoute("muzo_settings") },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Connect")
            }
        }
    }
}

@Composable
private fun AccountMuzoCloudRow(onClick: () -> Unit) {
    val isMuzoCloudLoggedIn by com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient.isLoggedIn.collectAsStateWithLifecycle()
    val muzoCloudUser by com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient.currentUser.collectAsStateWithLifecycle()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_muzo),
                    contentDescription = "Muzo Cloud",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isMuzoCloudLoggedIn) (muzoCloudUser?.displayTitle ?: "Muzo Cloud") else "Muzo Cloud (Not Signed In)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (isMuzoCloudLoggedIn) {
                    "@${muzoCloudUser?.username.orEmpty()} • Library Sync & Friends"
                } else {
                    "Cloud sync, friends & public playlists"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isMuzoCloudLoggedIn) {
            FilledTonalButton(
                onClick = onClick,
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Manage")
            }
        } else {
            Button(
                onClick = onClick,
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Sign In")
            }
        }
    }
}

@Composable
private fun AccountLivePresenceToggleRow() {
    val context = LocalContext.current
    var isLiveEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isLiveEnabled = withContext(Dispatchers.IO) {
            SpatialFlowLiveManager.isPresenceEnabled(context)
        }
    }
    SpatialFlowLivePrivacyRow(
        checked = isLiveEnabled,
        onToggle = { enabled ->
            isLiveEnabled = enabled
            SpatialFlowLiveManager.setPresenceEnabled(context, enabled)
        }
    )
}

@Composable
private fun AccountLivePresenceStatusRow(onClick: () -> Unit) {
    val liveStatus by SpatialFlowLiveManager.liveStatus.collectAsStateWithLifecycle()
    SpatialFlowLiveStatusRow(
        status = liveStatus,
        onClick = onClick
    )
}

@Composable
fun DataSaverRow(checked: Boolean, onToggle: (Boolean) -> Unit) {
    ListItem(
        onClick = { onToggle(!checked) },
        content = {
            Column {
                Text(
                    text = "Data Saver (Wi-Fi Only)",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Restrict streaming and high-res cover art downloads to Wi-Fi only",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onToggle
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun PauseHistoryRow(checked: Boolean, onToggle: (Boolean) -> Unit) {
    ListItem(
        onClick = { onToggle(!checked) },
        content = {
            Column {
                Text(
                    text = "Pause Listening History",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Stop tracking played songs for recommendations",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onToggle
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

/**
 * Shared Sync & Privacy grouped card rendered in both Settings -> Account & Sync and the Explore Account screen.
 */
@Composable
fun AccountSyncAndPrivacyGroup(
    pauseHistory: Boolean,
    onPauseHistoryToggle: (Boolean) -> Unit,
    accountViewModel: AccountViewModel? = null,
    muzoCloudViewModel: MuzoCloudViewModel? = null,
    onOpenLiveStatus: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val context = LocalContext.current
    var syncEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        syncEnabled = withContext(Dispatchers.IO) {
            AccountManager.isSyncEnabled(context)
        }
    }

    SettingsGroupCard(
        listOf(
            {
                AccountLivePresenceToggleRow()
            },
            {
                AccountLivePresenceStatusRow(onClick = onOpenLiveStatus)
            },
            {
                SyncPlaylistsRow(
                    checked = syncEnabled,
                    onToggle = { next ->
                        syncEnabled = next
                        if (accountViewModel != null) {
                            accountViewModel.toggleSync(next)
                        } else {
                            AccountManager.setSyncEnabled(context, next)
                        }
                    }
                )
            },
            {
                PauseHistoryRow(pauseHistory, onPauseHistoryToggle)
            },
            {
                ManualSyncRow(
                    accountViewModel = accountViewModel,
                    muzoCloudViewModel = muzoCloudViewModel
                )
            },
            {
                DiagnosticsToolRow(onClick = onOpenDiagnostics)
            }
        )
    )
}

/**
 * Toggle row controlling automatic YouTube playlist & library synchronization.
 */
@Composable
fun SyncPlaylistsRow(
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    ListItem(
        onClick = { onToggle(!checked) },
        leadingContent = {
            Icon(
                imageVector = Icons.Default.CloudSync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        content = {
            Column {
                Text(
                    text = "Sync Playlists",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Auto-update library states with YouTube Music",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onToggle
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

/**
 * Row opening active account credential and sync diagnostics.
 */
@Composable
fun DiagnosticsToolRow(onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = Icons.Default.VpnKey,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        },
        content = {
            Column {
                Text(
                    text = "Diagnostics Tool",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Inspect active YouTube & cloud sync credentials",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = "Open Diagnostics",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

/**
 * Modal dialog summarizing current authentication tokens and sync configuration.
 */
@Composable
fun AccountDiagnosticsDialog(onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    var summary by remember { mutableStateOf("Loading authentication diagnostics...") }
    var rawYtCookie by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val ytCookie = AccountManager.getAuthCookie(context).orEmpty()
            val ytLoggedIn = AccountManager.isLoggedIn(context)
            val ytSync = AccountManager.isSyncEnabled(context)
            val spotifyConnected = SpotifyPrefs.isConnected(context)
            val muzoLoggedIn = MuzoCloudClient.isLoggedIn.value
            val summaryText = buildString {
                appendLine("YouTube Music: ${if (ytLoggedIn) "Linked" else "Not linked"} (Auto-Sync: ${if (ytSync) "ON" else "OFF"})")
                appendLine("Spotify Connector: ${if (spotifyConnected) "Connected" else "Not connected"}")
                appendLine("Muzo Cloud: ${if (muzoLoggedIn) "Signed in" else "Signed out"}")
                appendLine()
                append("YouTube Auth Cookie:\n")
                append(ytCookie.ifBlank { "No persistent credentials detected" })
            }
            summaryText to ytCookie
        }
        summary = loaded.first
        rawYtCookie = loaded.second
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Authentication Signature") },
        text = {
            Text(
                text = summary,
                fontSize = 11.sp,
                style = MaterialTheme.typography.labelSmall
            )
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Done")
            }
        },
        dismissButton = if (rawYtCookie.isNotBlank()) {
            {
                TextButton(
                    onClick = {
                        copySecretToClipboard(
                            context = context,
                            label = "YouTube Music Cookie",
                            secret = rawYtCookie,
                            successMessage = "YouTube cookie copied",
                            emptyMessage = "No YouTube cookie found"
                        )
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Copy YT Cookie")
                }
            }
        } else {
            null
        }
    )
}

/**
 * Triggers a manual library and cloud sync refresh for active linked accounts.
 */
@Composable
fun ManualSyncRow(
    accountViewModel: AccountViewModel? = null,
    muzoCloudViewModel: MuzoCloudViewModel? = null
) {
    var isSyncing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ListItem(
        onClick = {
            if (!isSyncing) {
                isSyncing = true
                scope.launch {
                    try {
                        accountViewModel?.refreshAll()
                        if (MuzoCloudClient.isLoggedIn.value) {
                            muzoCloudViewModel?.refreshAll()
                        }
                        delay(900)
                        SnackbarController.showMessage("Library sync complete")
                    } catch (e: Exception) {
                        SnackbarController.showMessage("Sync failed: ${e.message ?: "Unknown error"}")
                    } finally {
                        isSyncing = false
                    }
                }
            }
        },
        content = {
            Column {
                Text(text = "Manual Sync", style = MaterialTheme.typography.bodyLarge)
                Text(text = "Sync playlists and favorites with server", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingContent = {
            if (isSyncing) {
                LoadingIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Sync Now",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var cur: Context? = this
    while (cur is ContextWrapper && cur !is ComponentActivity) {
        cur = cur.baseContext
    }
    return cur as? ComponentActivity
}

private fun copySecretToClipboard(
    context: Context,
    label: String,
    secret: String,
    successMessage: String,
    emptyMessage: String
) {
    if (secret.isBlank()) {
        SnackbarController.showMessage(emptyMessage)
        return
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = ClipData.newPlainText(label, secret).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
    }
    clipboard?.setPrimaryClip(clip)
    SnackbarController.showMessage(successMessage)
}

@Composable
fun SpatialFlowLivePrivacyRow(checked: Boolean, onToggle: (Boolean) -> Unit) {
    ListItem(
        onClick = { onToggle(!checked) },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Sensors,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        },
        content = {
            Column {
                Text(
                    text = "SpatialFlow Live Presence",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Share anonymous playback heartbeat with the global listener community",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onToggle
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun SpatialFlowLiveStatusRow(status: LivePresenceStatus, onClick: () -> Unit) {
    val (statusIcon, statusColor, statusText) = when (status) {
        LivePresenceStatus.ACTIVE -> Triple(
            Icons.Rounded.GraphicEq,
            MaterialTheme.colorScheme.primary,
            "Active - Heartbeat sending - Tap to view"
        )
        LivePresenceStatus.IDLE -> Triple(
            Icons.Rounded.Headphones,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Idle - Playback paused - Tap to view"
        )
        LivePresenceStatus.DISABLED -> Triple(
            Icons.Rounded.SensorsOff,
            MaterialTheme.colorScheme.outline,
            "Disabled - Tap to configure"
        )
    }

    ListItem(
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(24.dp)
            )
        },
        content = {
            Column {
                Text(
                    text = "Live Community Status",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = "View Live Community",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}
