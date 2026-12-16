@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.explore

import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material3.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient
import com.codetrio.spatialflow.ui.SettingsViewModel
import androidx.compose.material.icons.filled.SwitchAccount
import com.codetrio.spatialflow.ui.animation.LocalNavController
import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import com.codetrio.spatialflow.ui.components.LiquidGlassActionPill
import com.codetrio.spatialflow.ui.components.LiquidGlassPillIconButton
import com.codetrio.spatialflow.ui.components.rememberThrottledBackdrop
import com.codetrio.spatialflow.ui.components.throttledLayerBackdrop
import com.codetrio.spatialflow.ui.muzocloud.MuzoCloudViewModel
import com.codetrio.spatialflow.ui.settings.AccountContentRegionRow
import com.codetrio.spatialflow.ui.settings.AccountDiagnosticsDialog
import com.codetrio.spatialflow.ui.settings.AccountSyncAndPrivacyGroup
import com.codetrio.spatialflow.ui.settings.AllConnectorsGroup
import com.codetrio.spatialflow.ui.settings.DataSaverRow
import com.codetrio.spatialflow.ui.settings.SettingsGroupCard
import com.codetrio.spatialflow.ui.settings.SpatialFlowLiveBottomSheet
import com.codetrio.spatialflow.ui.settings.YtmRegionSelectorBottomSheet
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.codetrio.spatialflow.ui.theme.stableStatusBars
import com.codetrio.spatialflow.ui.theme.stableStatusBarsPadding
import com.codetrio.spatialflow.data.innertube.AccountManager
import com.codetrio.spatialflow.data.innertube.OnlineSong
import com.codetrio.spatialflow.data.innertube.UserProfile
import com.codetrio.spatialflow.data.spotify.SpotifyPrefs
import com.codetrio.spatialflow.viewmodel.AccountViewModel
import com.codetrio.spatialflow.viewmodel.LastFmViewModel
import com.codetrio.spatialflow.viewmodel.SpotifyAuthState
import com.codetrio.spatialflow.viewmodel.SpotifyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dedicated account portal presenting library details, YouTube Music & Spotify accounts with avatars.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    viewModel: AccountViewModel,
    spotifyViewModel: SpotifyViewModel? = null,
    onBack: () -> Unit,
    onSongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit = { _, _, _ -> },
    onNavigateToSignIn: () -> Unit = {},
    onNavigateToSpotifySignIn: () -> Unit = {}
) {
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        if (AccountManager.isLoggedIn(context)) {
            viewModel.refreshAll()
        }
    }
    
    val surfaceColor = MaterialTheme.colorScheme.surface
    val accountBackdrop = rememberThrottledBackdrop(surfaceColor)
    val topBarPadding = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding() + 68.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .throttledLayerBackdrop(accountBackdrop)
        ) {
            AccountSettingsSection(
                viewModel = viewModel,
                spotifyViewModel = spotifyViewModel,
                userProfile = userProfile,
                history = history,
                onSongClick = onSongClick,
                onClose = onBack,
                onNavigateToSignIn = onNavigateToSignIn,
                onNavigateToSpotifySignIn = onNavigateToSpotifySignIn,
                contentTopPadding = topBarPadding
            )
        }

        // Floating Liquid Glass Action Pill Header (Sibling on top)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .stableStatusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassActionPill(backdrop = accountBackdrop) {
                LiquidGlassPillIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccountSettingsSection(
    viewModel: AccountViewModel,
    spotifyViewModel: SpotifyViewModel? = null,
    userProfile: UserProfile?,
    history: List<OnlineSong> = emptyList(),
    onSongClick: (OnlineSong, List<OnlineSong>, Int) -> Unit = { _, _, _ -> },
    onClose: () -> Unit,
    onNavigateToSignIn: () -> Unit = {},
    onNavigateToSpotifySignIn: () -> Unit = {},
    contentTopPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    val context = LocalContext.current
    val isYtLoggedIn = remember(userProfile) { AccountManager.isLoggedIn(context) }
    val ytAccountName = userProfile?.name ?: AccountManager.getAccountName(context)

    LaunchedEffect(Unit) {
        MuzoCloudClient.ensureInitialized(context)
    }

    // Spotify State
    val spotifyAuthState by (spotifyViewModel?.authState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(SpotifyAuthState.NOT_CONNECTED) })
    val spotifyAccountNameState by (spotifyViewModel?.accountName?.collectAsStateWithLifecycle() ?: remember { mutableStateOf("") })
    val spotifyAccountAvatarUrlState by (spotifyViewModel?.accountAvatarUrl?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) })

    val isSpotifyConnected = spotifyAuthState == SpotifyAuthState.CONNECTED || SpotifyPrefs.isConnected(context)
    val spotifyName = spotifyAccountNameState.ifEmpty { SpotifyPrefs.getAccountName(context).ifEmpty { "Spotify User" } }
    val spotifyAvatarUrl = spotifyAccountAvatarUrlState ?: SpotifyPrefs.getAccountAvatarUrl(context)

    val navController = LocalNavController.current
    val hostActivity = remember(context) {
        var cur: Context? = context
        while (cur is ContextWrapper && cur !is ComponentActivity) {
            cur = cur.baseContext
        }
        cur as? ComponentActivity
    }
    val lastFmViewModel: LastFmViewModel? = hostActivity?.let { viewModel(viewModelStoreOwner = it) }
    val settingsViewModel: SettingsViewModel? = hostActivity?.let { viewModel(viewModelStoreOwner = it) }
    val muzoCloudViewModel: MuzoCloudViewModel? = hostActivity?.let { viewModel(viewModelStoreOwner = it) }

    val ytCookies by (settingsViewModel?.ytCookies?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<String?>(null) })
    val dataSaver by (settingsViewModel?.dataSaver?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) })
    val pauseHistory by (settingsViewModel?.pauseHistory?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) })

    var showAccountSwitcherSheet by remember { mutableStateOf(false) }
    var showLiveBottomSheet by remember { mutableStateOf(false) }
    var showRegionBottomSheet by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }

    var extractedColor by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(userProfile?.avatarUrl) {
        val url = userProfile?.avatarUrl
        if (!url.isNullOrEmpty()) {
            withContext(Dispatchers.IO) {
                try {
                    val loader = context.imageLoader
                    val request = ImageRequest.Builder(context)
                        .data(url.resizeCDN(120))
                        .size(120)
                        .allowHardware(false)
                        .build()
                    val result = loader.execute(request)
                    if (result is SuccessResult) {
                        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                        if (bitmap != null) {
                            val palette = Palette.from(bitmap).generate()
                            val vibrantColor = palette.getVibrantColor(0)
                            val dominantColor = palette.getDominantColor(0)
                            val extractedInt = if (vibrantColor != 0) vibrantColor else dominantColor
                            if (extractedInt != 0) {
                                extractedColor = Color(extractedInt)
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("AccountColor", "Failed to extract color: ${e.message}")
                }
            }
        } else {
            extractedColor = null
        }
    }

    val backdropColor = extractedColor ?: MaterialTheme.colorScheme.primaryContainer
    val animatedBackdropColor by animateColorAsState(
        targetValue = backdropColor,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "backdrop_color"
    )

    val listState = rememberLazyListState()
    androidx.compose.foundation.lazy.LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentTopPadding, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Avatar Hero
        item(key = "account-hero", contentType = "account_hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(250.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MorphingAccountBackdrop(color = animatedBackdropColor.copy(alpha = 0.5f))

                    // Hero circular avatar floating on top; tapping switches/manages YouTube channel when signed in.
                    Box(
                        modifier = Modifier
                            .size(145.dp)
                            .clip(CircleShape)
                            .clickable(
                                enabled = isYtLoggedIn,
                                onClickLabel = if (isYtLoggedIn) "Switch YouTube Account" else null
                            ) {
                                showAccountSwitcherSheet = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isYtLoggedIn && !userProfile?.avatarUrl.isNullOrEmpty()) {
                            SpatialImage(
                                model = userProfile.avatarUrl,
                                contentDescription = "Profile Picture",
                                size = ImageSemanticSize.ThumbnailLarge,
                                shape = CircleShape,
                                innerBorder = null,
                                showShimmer = false,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (isSpotifyConnected && !spotifyAvatarUrl.isNullOrEmpty()) {
                            SpatialImage(
                                model = spotifyAvatarUrl,
                                contentDescription = "Spotify Picture",
                                size = ImageSemanticSize.ThumbnailLarge,
                                shape = CircleShape,
                                innerBorder = null,
                                showShimmer = false,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.PersonOutline,
                                    contentDescription = if (isYtLoggedIn) "Switch YouTube Account" else null,
                                    modifier = Modifier.size(72.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (isYtLoggedIn) ytAccountName else if (isSpotifyConnected) spotifyName else "Guest Mode",
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.5).sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isYtLoggedIn && isSpotifyConnected) "YouTube Music & Spotify Connected"
                           else if (isYtLoggedIn) "YouTube Music Connected"
                           else if (isSpotifyConnected) "Spotify Connected"
                           else "Link your streaming accounts to sync library",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                val savedAccountsCount by produceState(initialValue = 0, context, isYtLoggedIn) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { com.codetrio.spatialflow.data.innertube.AccountManager.getSavedAccounts(context).size }.getOrDefault(0)
                    }
                }
                if (isYtLoggedIn || savedAccountsCount > 0) {
                    Spacer(modifier = Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { showAccountSwitcherSheet = true },
                        shapes = ExpressiveButtonTokens.shapes()
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwitchAccount,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Switch Account / Channel")
                    }
                }
            }
        }

        // Connected Accounts Section (shared across Settings, Muzo Cloud & Explore Account)
        item(key = "connected-accounts", contentType = "connected_accounts") {
            Column {
                Text(
                    text = "Connected Accounts",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                AllConnectorsGroup(
                    onNavigateRoute = { route ->
                        onClose()
                        navController?.navigate(route)
                    },
                    ytCookies = ytCookies,
                    onYtCookiesChange = { settingsViewModel?.setYtCookies(it) },
                    accountViewModel = viewModel,
                    spotifyViewModel = spotifyViewModel,
                    lastFmViewModel = lastFmViewModel,
                    onSignInYouTube = onNavigateToSignIn,
                    onSignInSpotify = onNavigateToSpotifySignIn,
                    middleSlot = { AccountContentRegionRow(onClick = { showRegionBottomSheet = true }) }
                )
            }
        }

        if (history.isNotEmpty()) {
            item(key = "recent-history", contentType = "recent_history") {
                Column {
                    Text(
                        text = "Recent Listening History", 
                        style = MaterialTheme.typography.titleLarge, 
                        fontWeight = FontWeight.Bold, 
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    
                    val historyRowState = rememberLazyListState()
                    androidx.compose.foundation.lazy.LazyRow(
                        state = historyRowState,
                        contentPadding = PaddingValues(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        this.itemsIndexed(
                            items = history,
                            key = { index, song -> "acct_history_${index}_${song.videoId}" },
                            contentType = { _, _ -> "history_song" }
                        ) { index, song ->
                            Column(
                                modifier = Modifier
                                    .width(140.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSongClick(song, history, index) }
                            ) {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    if (!song.thumbnailUrl.isNullOrEmpty()) {
                                        SpatialImage(
                                            model = song.thumbnailUrl,
                                            contentDescription = song.title,
                                            size = ImageSemanticSize.ThumbnailMedium,
                                            shape = RoundedCornerShape(12.dp),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = song.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "data-saving", contentType = "data_saving") {
            Column {
                Text(
                    text = "Data Saving",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                SettingsGroupCard(
                    listOf {
                        DataSaverRow(
                            checked = dataSaver,
                            onToggle = { settingsViewModel?.setDataSaver(it) }
                        )
                    }
                )
            }
        }

        item(key = "account-settings", contentType = "account_settings") {
            Column {
                Text(
                    text = "Sync & Privacy",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                AccountSyncAndPrivacyGroup(
                    pauseHistory = pauseHistory,
                    onPauseHistoryToggle = { settingsViewModel?.setPauseHistory(it) },
                    accountViewModel = viewModel,
                    muzoCloudViewModel = muzoCloudViewModel,
                    onOpenLiveStatus = { showLiveBottomSheet = true },
                    onOpenDiagnostics = { showDiagnosticsDialog = true }
                )
            }
        }
    }

    if (showDiagnosticsDialog) {
        AccountDiagnosticsDialog(
            onDismissRequest = { showDiagnosticsDialog = false }
        )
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

    if (showAccountSwitcherSheet) {
        AccountSwitcherBottomSheet(
            viewModel = viewModel,
            onDismissRequest = { showAccountSwitcherSheet = false },
            onAddAccount = {
                showAccountSwitcherSheet = false
                onNavigateToSignIn()
            }
        )
    }
}

@Composable
private fun MorphingAccountBackdrop(color: Color) {
    val avatarMorphState = rememberExpressiveShapeMorph(
        segmentDurationMillis = 1000,
        rotationDurationMillis = 12000
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(avatarMorphState.morphShape)
            .background(color)
    )
}
