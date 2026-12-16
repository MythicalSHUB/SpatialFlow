@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.muzocloud

import androidx.compose.material3.IconButtonDefaults
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size as CoilSize
import coil.transform.Transformation
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudPlaylist
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudSong
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.components.rememberDefaultLiquidGlassConfig
import com.codetrio.spatialflow.ui.components.rememberLiquidGlassSettings
import com.codetrio.spatialflow.ui.components.rememberSpatialLiquidGlassModifier
import com.codetrio.spatialflow.ui.components.rememberThrottledBackdrop
import com.codetrio.spatialflow.ui.components.throttledLayerBackdrop
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.explore.resizeCDN
import com.codetrio.spatialflow.ui.settings.SettingsGroupCard
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.util.ComposeToImage
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlin.math.roundToInt

internal object MuzoBannerBlurTransformation : Transformation {
    override val cacheKey: String = "MuzoBannerBlurTransformation_v1"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val src = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && input.config == Bitmap.Config.HARDWARE) {
            input.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            input
        }
        val maxEdge = 96f
        val scale = (maxEdge / maxOf(src.width, src.height).coerceAtLeast(1)).coerceAtMost(1f)
        val targetW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (src.height * scale).roundToInt().coerceAtLeast(1)
        val downscaled = if (targetW != src.width || targetH != src.height) {
            Bitmap.createScaledBitmap(src, targetW, targetH, true)
        } else {
            src
        }
        val softwareDownscaled = if (downscaled.config != Bitmap.Config.ARGB_8888) {
            downscaled.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            downscaled
        }
        return ComposeToImage.stackBlur(softwareDownscaled, 14)
    }
}

@Composable
internal fun MuzoBlurredAvatarBannerContent(
    avatarUrl: String?,
    modifier: Modifier = Modifier
) {
    if (avatarUrl.isNullOrBlank()) return
    val context = LocalContext.current.applicationContext
    val request = remember(avatarUrl, context) {
        val resizedUrl = avatarUrl.resizeCDN(ImageSemanticSize.ThumbnailMedium.pxSize)
        ImageRequest.Builder(context)
            .data(resizedUrl)
            .size(192, 192)
            .precision(Precision.INEXACT)
            .allowHardware(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .transformations(MuzoBannerBlurTransformation)
            .crossfade(ImageSemanticSize.ThumbnailMedium.crossfadeDurationMs)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }
    Box(modifier = modifier) {
        SpatialImage(
            model = request,
            contentDescription = null,
            size = ImageSemanticSize.ThumbnailMedium,
            shape = RectangleShape,
            innerBorder = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.18f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
        )
    }
}

@Composable
fun MuzoCloudAccountScreen(
    onNavigateBack: () -> Unit,
    onOpenSocial: () -> Unit,
    viewModel: MuzoCloudViewModel = viewModel()
) {
    val isLoggedIn by viewModel.isLoggedIn.collectAsStateWithLifecycle()

    var showForgotDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (!isLoggedIn) {
        MuzoSignInScreen(
            onSignInSuccess = {},
            onNavigateUp = onNavigateBack,
            viewModel = viewModel
        )
    } else {
        MuzoYopeProfileView(
            viewModel = viewModel,
            onNavigateBack = onNavigateBack,
            onOpenSocial = onOpenSocial,
            onTogglePrivacy = { showStats, shareActivity ->
                viewModel.updatePrivacy(showStats, shareActivity) {
                    SnackbarController.showMessage(it)
                }
            },
            onCreatePlaylist = { name, desc, isPublic, initialSongs, onDone ->
                viewModel.createPlaylist(name, desc, isPublic, initialSongs) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) onDone()
                }
            },
            onImportPlaylist = { code, onDone ->
                viewModel.savePublicPlaylist(code) { msg ->
                    SnackbarController.showMessage(msg)
                    onDone()
                }
            },
            onSyncLibrary = {
                viewModel.syncLocalLibraryToCloud { _, msg ->
                    SnackbarController.showMessage(msg)
                }
            },
            onTogglePlaylistVisibility = { id ->
                viewModel.togglePlaylistVisibility(id) { msg ->
                    SnackbarController.showMessage(msg)
                }
            },
            onAddSongToPlaylist = { playlist, song ->
                viewModel.addSongToPlaylist(playlist, song) { msg ->
                    SnackbarController.showMessage(msg)
                }
            },
            onRenamePlaylist = { id, name, desc, onDone ->
                viewModel.renamePlaylist(id, name, desc) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) onDone()
                }
            },
            onDeletePlaylist = { id, onDone ->
                viewModel.deletePlaylist(id) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) onDone()
                }
            },
            onRemoveSongFromPlaylist = { id, videoId ->
                viewModel.removeSongFromPlaylist(id, videoId) { msg ->
                    SnackbarController.showMessage(msg)
                }
            },
            onDeleteAccount = { showDeleteDialog = true },
            onLogout = {
                viewModel.logout()
                SnackbarController.showMessage("Signed out of Muzo Cloud")
            }
        )
    }

    if (showForgotDialog) {
        MuzoForgotPasswordDialog(
            onDismiss = { showForgotDialog = false },
            onSend = { email ->
                viewModel.forgotPassword(email) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) showForgotDialog = false
                }
            }
        )
    }

    if (showDeleteDialog) {
        val user by viewModel.currentUser.collectAsStateWithLifecycle()
        val deleteSummary by viewModel.deleteSummary.collectAsStateWithLifecycle()
        MuzoDeleteAccountDialog(
            defaultEmail = user?.email.orEmpty(),
            summary = deleteSummary,
            onDismiss = { showDeleteDialog = false },
            onRequestOtp = { email, pass, onNext ->
                viewModel.requestDeleteOtp(email, pass) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) onNext()
                }
            },
            onVerifyOtp = { email, pass, otp, onNext ->
                viewModel.verifyDeleteOtp(email, pass, otp) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) onNext()
                }
            },
            onConfirmDelete = { email, otp ->
                viewModel.confirmDelete(email, otp) { ok, msg ->
                    SnackbarController.showMessage(msg)
                    if (ok) showDeleteDialog = false
                }
            }
        )
    }
}

@Composable
private fun MuzoSocialIconButton(
    viewModel: MuzoCloudViewModel,
    onClick: () -> Unit
) {
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val friendRequests by viewModel.friendRequests.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val unreadCounts by viewModel.unreadCounts.collectAsStateWithLifecycle()

    val socialBadgeCount = remember(conversations, unreadCounts, friendRequests) {
        val convIds = conversations.map { it.friendId }.toSet()
        val unread = conversations.sumOf { maxOf(it.unread, unreadCounts[it.friendId] ?: 0) } +
            unreadCounts.filterKeys { it !in convIds }.values.sum()
        unread + friendRequests.incoming.size
    }
    val hasActiveFriends = remember(friends) {
        friends.any { it.online || it.nowPlaying != null }
    }

    IconButton(onClick = onClick, shapes = ExpressiveButtonTokens.iconShapes()) {
        BadgedBox(
            badge = {
                when {
                    socialBadgeCount > 0 -> {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Text(
                                text = if (socialBadgeCount > 99) "99+" else "$socialBadgeCount",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    hasActiveFriends -> {
                        Badge(containerColor = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        ) {
            Icon(
                imageVector = Icons.Rounded.Group,
                contentDescription = "Friends & Chats",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun MuzoActivityVisibilityStrip(
    viewModel: MuzoCloudViewModel,
    onTogglePrivacy: (Boolean, Boolean) -> Unit
) {
    val privacy by viewModel.privacy.collectAsStateWithLifecycle()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onTogglePrivacy(privacy.showListeningStats, !privacy.shareListeningActivity)
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (privacy.shareListeningActivity) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (privacy.shareListeningActivity) "friends see your live activity" else "live activity hidden from friends",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = GoogleSansFlexLabel),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MuzoSyncLibraryButton(
    viewModel: MuzoCloudViewModel,
    onSyncLibrary: () -> Unit
) {
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    IconButton(
        onClick = onSyncLibrary,
        enabled = !isSyncing,
        shapes = ExpressiveButtonTokens.iconShapes()
    ) {
        if (isSyncing) {
            LoadingIndicator(modifier = Modifier.size(20.dp))
        } else {
            Icon(Icons.Rounded.CloudSync, contentDescription = "Sync local library")
        }
    }
}

@Composable
private fun MuzoShowListeningStatsRow(
    viewModel: MuzoCloudViewModel,
    onTogglePrivacy: (Boolean, Boolean) -> Unit
) {
    val privacy by viewModel.privacy.collectAsStateWithLifecycle()
    ListItem(
        headlineContent = {
            Text("Show Listening Stats", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle))
        },
        trailingContent = {
            Switch(
                checked = privacy.showListeningStats,
                onCheckedChange = { checked ->
                    onTogglePrivacy(checked, privacy.shareListeningActivity)
                }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun MuzoYopeProfileView(
    viewModel: MuzoCloudViewModel,
    onNavigateBack: () -> Unit,
    onOpenSocial: () -> Unit,
    onTogglePrivacy: (Boolean, Boolean) -> Unit,
    onCreatePlaylist: (String, String?, Boolean, List<MuzoCloudSong>, () -> Unit) -> Unit,
    onImportPlaylist: (String, () -> Unit) -> Unit,
    onSyncLibrary: () -> Unit,
    onTogglePlaylistVisibility: (String) -> Unit,
    onAddSongToPlaylist: (MuzoCloudPlaylist, MuzoCloudSong) -> Unit,
    onRenamePlaylist: (String, String, String?, () -> Unit) -> Unit,
    onDeletePlaylist: (String, () -> Unit) -> Unit,
    onRemoveSongFromPlaylist: (String, String) -> Unit,
    onDeleteAccount: () -> Unit,
    onLogout: () -> Unit
) {
    val user by viewModel.currentUser.collectAsStateWithLifecycle()
    val userData by viewModel.userData.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = remember(context) {
        var cur: Context? = context
        while (cur is ContextWrapper && cur !is ComponentActivity) {
            cur = cur.baseContext
        }
        cur as? ComponentActivity
    }
    val playerSharedVM: PlayerSharedViewModel? = if (activity != null) {
        viewModel(viewModelStoreOwner = activity)
    } else null

    val playlists = userData?.playlists.orEmpty()
    val chunkedPlaylists = remember(playlists) { playlists.chunked(2) }
    val recentSongs = remember(userData) {
        (userData?.favorites.orEmpty() + userData?.history.orEmpty()).distinctBy { it.videoId }
    }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showImportPlaylistDialog by remember { mutableStateOf(false) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    val selectedPlaylist = remember(playlists, selectedPlaylistId) {
        playlists.firstOrNull { it.id == selectedPlaylistId }
    }

    if (showCreatePlaylistDialog) {
        MuzoCreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name, desc, isPublic ->
                onCreatePlaylist(name, desc, isPublic, emptyList()) {
                    showCreatePlaylistDialog = false
                }
            }
        )
    }

    if (showImportPlaylistDialog) {
        MuzoImportPlaylistDialog(
            onDismiss = { showImportPlaylistDialog = false },
            onImport = { code ->
                onImportPlaylist(code) {
                    showImportPlaylistDialog = false
                }
            }
        )
    }

    if (selectedPlaylist != null) {
        MuzoPlaylistDetailSheet(
            playlist = selectedPlaylist,
            recentSongs = recentSongs,
            onDismiss = { selectedPlaylistId = null },
            onPlaySongs = { songs, startIndex ->
                val vm = playerSharedVM
                if (vm != null && songs.isNotEmpty()) {
                    val items = songs.map { s ->
                        SongItem.createOnlineSong(
                            videoId = s.videoId,
                            title = s.title,
                            artist = s.channelName ?: "Artist",
                            streamUrl = "innertube://${s.videoId}",
                            durationMs = (s.duration ?: 0) * 1000L,
                            thumbnailUrl = s.thumbnail
                        )
                    }
                    vm.setSongList(items)
                    vm.playSongAtIndex(startIndex.coerceIn(0, items.lastIndex))
                    SnackbarController.showMessage("Playing ${items[startIndex.coerceIn(0, items.lastIndex)].title}")
                } else {
                    SnackbarController.showMessage("No playable songs in this playlist")
                }
            },
            onToggleVisibility = { onTogglePlaylistVisibility(selectedPlaylist.id.toString()) },
            onAddSong = { song -> onAddSongToPlaylist(selectedPlaylist, song) },
            onRename = { name, desc, onDone ->
                onRenamePlaylist(selectedPlaylist.id.toString(), name, desc, onDone)
            },
            onDelete = {
                onDeletePlaylist(selectedPlaylist.id.toString()) {
                    selectedPlaylistId = null
                }
            },
            onRemoveSong = { videoId ->
                onRemoveSongFromPlaylist(selectedPlaylist.id.toString(), videoId)
            }
        )
    }

    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val surfaceColor = MaterialTheme.colorScheme.surface
    val bannerBrush = remember(primaryContainer, tertiaryContainer, surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                primaryContainer,
                tertiaryContainer.copy(alpha = 0.65f),
                surfaceColor
            )
        )
    }
    val cardFallbackBrush = remember(primaryContainer, tertiaryContainer) {
        Brush.linearGradient(listOf(primaryContainer, tertiaryContainer))
    }
    val cardScrimBrush = remember {
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "profile_header", contentType = "profile_header") {
                // 1 + 2. Immersive Top Cover Banner + Overlapping Profile Sheet + Unclipped Avatar
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Top Cover Banner (One-time cached/downscaled Blurred User Avatar when available, fallback to dynamic gradient)
                    val bannerAvatar = user?.bestAvatar
                    val bannerBackdrop = rememberThrottledBackdrop(surfaceColor)
                    val lgSettings = rememberLiquidGlassSettings()
                    val glassConfig = rememberDefaultLiquidGlassConfig()
                    val backGlassModifier = rememberSpatialLiquidGlassModifier(
                        backdrop = bannerBackdrop,
                        hazeState = null,
                        shape = CircleShape,
                        config = glassConfig,
                        settings = lgSettings
                    )
                    val actionsGlassModifier = rememberSpatialLiquidGlassModifier(
                        backdrop = bannerBackdrop,
                        hazeState = null,
                        shape = CircleShape,
                        config = glassConfig,
                        settings = lgSettings
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(224.dp)
                            .background(bannerBrush)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .throttledLayerBackdrop(bannerBackdrop)
                        ) {
                            MuzoBlurredAvatarBannerContent(
                                avatarUrl = bannerAvatar,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .then(backGlassModifier),
                                contentAlignment = Alignment.Center
                            ) {
                                IconButton(onClick = onNavigateBack, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .then(actionsGlassModifier)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MuzoSocialIconButton(
                                        viewModel = viewModel,
                                        onClick = onOpenSocial
                                    )
                                    IconButton(onClick = onLogout, shapes = ExpressiveButtonTokens.iconShapes()) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                                            contentDescription = "Sign Out",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Rounded Surface Sheet (starts at 176.dp, leaving room for larger overlapping avatar above)
                    Surface(
                        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                        color = surfaceColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 176.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 74.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Centered Name & @handle
                            Text(
                                text = user?.displayTitle ?: "Muzo Listener",
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = GoogleSansFlexTitle),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.clickable {
                                    val handle = "@${user?.username.orEmpty()}"
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Username", handle))
                                    SnackbarController.showMessage("Copied $handle")
                                }
                            ) {
                                Text(
                                    text = "@${user?.username?.ifBlank { "listener" } ?: "listener"}",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexBody),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Handle",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // 3. Subtle Visibility Strip
                            MuzoActivityVisibilityStrip(
                                viewModel = viewModel,
                                onTogglePrivacy = onTogglePrivacy
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // 4. Playlists Toolbar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Playlists (${playlists.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexTitle),
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MuzoSyncLibraryButton(
                                        viewModel = viewModel,
                                        onSyncLibrary = onSyncLibrary
                                    )
                                    val importInteraction = remember { MutableInteractionSource() }
                                    val newInteraction = remember { MutableInteractionSource() }
                                    ButtonGroup(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        expandedRatio = 0.18f,
                                        overflowIndicator = {}
                                    ) {
                                        val groupScope = this
                                        customItem(
                                            buttonGroupContent = {
                                                OutlinedButton(
                                                    onClick = { showImportPlaylistDialog = true },
                                                    interactionSource = importInteraction,
                                                    modifier = with(groupScope) { Modifier.animateWidth(importInteraction) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    shapes = ExpressiveButtonTokens.shapes()
                                                ) {
                                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Import")
                                                }
                                            },
                                            menuContent = {}
                                        )
                                        customItem(
                                            buttonGroupContent = {
                                                FilledTonalButton(
                                                    onClick = { showCreatePlaylistDialog = true },
                                                    interactionSource = newInteraction,
                                                    modifier = with(groupScope) { Modifier.animateWidth(newInteraction) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    shapes = ExpressiveButtonTokens.shapes()
                                                ) {
                                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("New")
                                                }
                                            },
                                            menuContent = {}
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Unclipped Centered Overlapping Avatar
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 112.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val avatar = user?.bestAvatar
                        if (!avatar.isNullOrBlank()) {
                            SpatialImage(
                                model = avatar,
                                contentDescription = "Avatar",
                                size = ImageSemanticSize.AvatarSmall,
                                shape = CircleShape,
                                innerBorder = null,
                                showShimmer = false,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(116.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(116.dp)
                                    .clip(CircleShape)
                                    .background(primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (user?.displayTitle?.firstOrNull() ?: 'M').uppercase(),
                                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = GoogleSansFlexTitle),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (chunkedPlaylists.isNotEmpty()) {
                itemsIndexed(
                    items = chunkedPlaylists,
                    key = { idx, row ->
                        if (row.first().id != 0L) {
                            "pl_row_${row.first().id}_${row.getOrNull(1)?.id ?: -1L}"
                        } else {
                            "pl_idx_$idx"
                        }
                    },
                    contentType = { _, _ -> "playlist_row" }
                ) { _, rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { pl ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(cardFallbackBrush)
                                    .clickable {
                                        selectedPlaylistId = pl.id
                                    }
                            ) {
                                if (!pl.cover.isNullOrBlank()) {
                                    SpatialImage(
                                        model = pl.cover,
                                        contentDescription = pl.name,
                                        size = ImageSemanticSize.ThumbnailMedium,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(cardScrimBrush)
                                        .padding(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (pl.isPublic) Icons.Rounded.Public else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(18.dp)
                                    )
                                    Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                        Text(
                                            text = pl.name,
                                            color = Color.White,
                                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = GoogleSansFlexTitle),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pl.songCount} songs",
                                            color = Color.White.copy(alpha = 0.85f),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                        }
                        repeat(2 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                item(key = "empty_playlists", contentType = "empty_playlists") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showCreatePlaylistDialog = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Create your first cloud playlist",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = GoogleSansFlexTitle),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Tap + New or Sync to back up your playlists.",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = GoogleSansFlexBody),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "account_controls", contentType = "account_controls") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsGroupCard(
                        listOf(
                            {
                                MuzoShowListeningStatsRow(
                                    viewModel = viewModel,
                                    onTogglePrivacy = onTogglePrivacy
                                )
                            },
                            {
                                ListItem(
                                    modifier = Modifier.clickable(onClick = onDeleteAccount),
                                    leadingContent = {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    },
                                    headlineContent = {
                                        Text("Delete Account", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexTitle))
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun MuzoForgotPasswordDialog(
    onDismiss: () -> Unit,
    onSend: (String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset Password") },
        text = {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email or username") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { if (email.isNotBlank()) onSend(email.trim()) }, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Send Reset Link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
        }
    )
}

@Composable
private fun MuzoDeleteAccountDialog(
    defaultEmail: String,
    summary: com.codetrio.spatialflow.data.muzocloud.DeleteSummaryData?,
    onDismiss: () -> Unit,
    onRequestOtp: (String, String, () -> Unit) -> Unit,
    onVerifyOtp: (String, String, String, () -> Unit) -> Unit,
    onConfirmDelete: (String, String) -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    var email by remember { mutableStateOf(defaultEmail) }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete Account (Step $step/3)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (step) {
                    1 -> {
                        Text("Enter your email and password to receive a 6-digit verification code.")
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    2 -> {
                        Text("Enter the 6-digit code sent to $email.")
                        OutlinedTextField(value = otp, onValueChange = { otp = it }, label = { Text("6-digit OTP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    3 -> {
                        Text(
                            text = "This permanently deletes ${summary?.playlistsCount ?: 0} playlists, ${summary?.historyCount ?: 0} history items, ${summary?.favoritesCount ?: 0} favorites, and ${summary?.followedCount ?: 0} followed artists.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = if (step == 3) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors(),
                onClick = {
                    when (step) {
                        1 -> onRequestOtp(email, password) { step = 2 }
                        2 -> onVerifyOtp(email, password, otp) { step = 3 }
                        3 -> onConfirmDelete(email, otp)
                    }
                },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text(
                    when (step) {
                        1 -> "Send Code"
                        2 -> "Verify Code"
                        else -> "Delete Permanently"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
        }
    )
}

@Composable
private fun MuzoCreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String?, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Cloud Playlist", fontFamily = GoogleSansFlexTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Public playlist", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onCreate(name, description.takeIf { it.isNotBlank() }, isPublic) },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
        }
    )
}

@Composable
private fun MuzoImportPlaylistDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var code by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Playlist", fontFamily = GoogleSansFlexTitle, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Share code or playlist ID") },
                placeholder = { Text("e.g. DRIVE88") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = code.isNotBlank(),
                onClick = { onImport(code.trim()) },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
        }
    )
}

@Composable
private fun MuzoPlaylistDetailSheet(
    playlist: MuzoCloudPlaylist,
    recentSongs: List<MuzoCloudSong>,
    onDismiss: () -> Unit,
    onPlaySongs: (List<MuzoCloudSong>, Int) -> Unit,
    onToggleVisibility: () -> Unit,
    onAddSong: (MuzoCloudSong) -> Unit,
    onRename: (String, String?, () -> Unit) -> Unit,
    onDelete: () -> Unit,
    onRemoveSong: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAddSongPicker by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showAddSongPicker) {
        MuzoShareSongSheet(
            recentSongs = recentSongs,
            title = "Add Song to ${playlist.name}",
            onDismiss = { showAddSongPicker = false },
            onSelectSong = { payload ->
                showAddSongPicker = false
                onAddSong(
                    MuzoCloudSong(
                        videoId = payload.videoId,
                        title = payload.title,
                        channelName = payload.artist,
                        thumbnail = payload.thumbnailUrl,
                        duration = (payload.durationMs / 1000L).toInt().takeIf { it > 0 }
                    )
                )
            }
        )
    }

    if (showRenameDialog) {
        var newName by remember(playlist.id) { mutableStateOf(playlist.name) }
        var newDesc by remember(playlist.id) { mutableStateOf(playlist.description.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it },
                        label = { Text("Description") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onRename(newName, newDesc) { showRenameDialog = false }
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        val isOwner = playlist.isOwner
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (isOwner) "Delete Playlist?" else "Remove Playlist?") },
            text = {
                Text(
                    if (isOwner) "Delete \"${playlist.name}\" from Muzo Cloud? This cannot be undone."
                    else "Remove \"${playlist.name}\" from your profile?"
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text(if (isOwner) "Delete" else "Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.tertiaryContainer
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (!playlist.cover.isNullOrBlank()) {
                        SpatialImage(
                            model = playlist.cover,
                            contentDescription = playlist.name,
                            size = ImageSemanticSize.ThumbnailSmall,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val status = if (playlist.isPublic) "Public" else "Private"
                    Text(
                        text = "$status • ${playlist.songs.size.coerceAtLeast(playlist.songCount)} songs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    playlist.shareCode?.takeIf { it.isNotBlank() }?.let { code ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clickable {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Share Code", code))
                                    SnackbarController.showMessage("Copied code $code")
                                }
                        ) {
                            Text(
                                text = "Code: $code",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }

            // Operations Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onPlaySongs(playlist.songs, 0) },
                    enabled = playlist.songs.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Play All")
                }
                if (playlist.isOwner) {
                    FilledTonalButton(
                        onClick = { showAddSongPicker = true },
                        modifier = Modifier.weight(1f),
                        shapes = ExpressiveButtonTokens.shapes()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Song")
                    }
                } else {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.weight(1f),
                        shapes = ExpressiveButtonTokens.shapes()
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (playlist.isOwner) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onToggleVisibility,
                        modifier = Modifier.weight(1f),
                        shapes = ExpressiveButtonTokens.shapes()
                    ) {
                        Icon(
                            if (playlist.isPublic) Icons.Rounded.Lock else Icons.Rounded.Public,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (playlist.isPublic) "Make Private" else "Make Public")
                    }
                    IconButton(onClick = { showRenameDialog = true }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename playlist")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (playlist.songs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (playlist.isOwner) "No songs yet. Tap Add Song above!" else "This playlist has no songs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = playlist.songs,
                        key = { idx, s -> "${idx}_${s.videoId}" },
                        contentType = { _, _ -> "playlist_song" }
                    ) { idx, song ->
                        ListItem(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPlaySongs(playlist.songs, idx) },
                            leadingContent = {
                                SpatialImage(
                                    model = song.thumbnail,
                                    contentDescription = song.title,
                                    size = ImageSemanticSize.ThumbnailSmall,
                                    shape = RoundedCornerShape(10.dp),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp)
                                )
                            },
                            headlineContent = {
                                Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(song.channelName ?: "Artist", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                if (playlist.isOwner) {
                                    IconButton(onClick = { onRemoveSong(song.videoId) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove song", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }
        }
    }
}
