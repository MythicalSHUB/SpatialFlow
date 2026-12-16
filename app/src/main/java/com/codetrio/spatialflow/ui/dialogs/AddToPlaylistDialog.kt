@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.dialogs

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.db.PlaylistEntity
import com.codetrio.spatialflow.data.innertube.OnlinePlaylist
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.theme.concentricInner

enum class PlaylistDestinationTab { LOCAL, YOUTUBE }

/**
 * Material 3 Expressive Modal Bottom Sheet for adding songs or queues to Local & YouTube Music playlists.
 * Features:
 * - Song / Queue preview header with cover art thumbnail
 * - Expressive connected ButtonGroup with morphing corner radii and spring physics
 * - Real-time playlist title search filter
 * - High-contrast hero "Create New Playlist" card
 * - Expressive squircle playlist cards with concentric artwork and TalkBack-compliant 48dp touch targets
 */
@Composable
fun AddToPlaylistBottomSheet(
    song: SongItem? = null,
    songs: List<SongItem>? = null,
    songsFromCurrentIndex: List<SongItem>? = null,
    localPlaylists: List<PlaylistEntity>,
    onlinePlaylists: List<OnlinePlaylist>,
    isLoggedIn: Boolean,
    onCreateNewLocal: () -> Unit = {},
    onCreateNewOnline: () -> Unit = {},
    onSelectLocalPlaylist: (PlaylistEntity) -> Unit = {},
    onSelectOnlinePlaylist: (OnlinePlaylist) -> Unit = {},
    onCreateNewLocalWithSongs: ((List<SongItem>) -> Unit)? = null,
    onCreateNewOnlineWithSongs: ((List<SongItem>) -> Unit)? = null,
    onSelectLocalPlaylistWithSongs: ((PlaylistEntity, List<SongItem>) -> Unit)? = null,
    onSelectOnlinePlaylistWithSongs: ((OnlinePlaylist, List<SongItem>) -> Unit)? = null,
    onDeleteLocalPlaylist: ((PlaylistEntity) -> Unit)? = null,
    onRenameLocalPlaylist: ((PlaylistEntity, String) -> Unit)? = null,
    onDeleteOnlinePlaylist: ((OnlinePlaylist) -> Unit)? = null,
    onRenameOnlinePlaylist: ((OnlinePlaylist, String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Local, 1 = YouTube Music
    var scopeIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = All Queue, 1 = From Current
    var playlistToRenameLocal by remember { mutableStateOf<PlaylistEntity?>(null) }
    var playlistToRenameOnline by remember { mutableStateOf<OnlinePlaylist?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val allQueueSongs = remember(song, songs) { songs ?: listOfNotNull(song) }
    val effectiveSongs = remember(allQueueSongs, songsFromCurrentIndex, scopeIndex) {
        if (scopeIndex == 1 && songsFromCurrentIndex != null) songsFromCurrentIndex else allQueueSongs
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            // ── 1. Target Track / Queue Header Card ──
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val targetSong = song ?: songs?.firstOrNull()
                    if (targetSong != null && !targetSong.thumbnailUrl.isNullOrEmpty()) {
                        SpatialImage(
                            model = targetSong.thumbnailUrl,
                            contentDescription = targetSong.title,
                            size = ImageSemanticSize.AvatarSmall,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(48.dp),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (songs != null && songs.size > 1) "Save Queue to Playlist" else targetSong?.title ?: "Add to Playlist",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (songs != null && songs.size > 1) {
                                "${effectiveSongs.size} tracks selected"
                            } else {
                                targetSong?.artist ?: "Select playlist destination"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // ── 2. Queue Scope Selector (When Saving Multiple Tracks) ──
            if (songsFromCurrentIndex != null && songs != null && songs.size > 1 && songsFromCurrentIndex.size != songs.size) {
                ButtonGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    expandedRatio = 0.25f,
                    overflowIndicator = {}
                ) {
                    val groupScope = this
                    val scopeOptions = listOf(
                        "All Queue (${songs.size})" to 0,
                        "From Current (${songsFromCurrentIndex.size})" to 1
                    )
                    scopeOptions.forEachIndexed { index, (label, idx) ->
                        val checked = scopeIndex == idx
                        customItem(
                            buttonGroupContent = {
                                val interactionSource = remember { MutableInteractionSource() }
                                val shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes()

                                ToggleButton(
                                    checked = checked,
                                    onCheckedChange = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scopeIndex = idx
                                    },
                                    modifier = with(groupScope) {
                                        Modifier
                                            .animateWidth(interactionSource)
                                            .weight(1f)
                                            .height(44.dp)
                                    },
                                    interactionSource = interactionSource,
                                    shapes = shapes,
                                    colors = ToggleButtonDefaults.toggleButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            },
                            menuContent = {}
                        )
                    }
                }
            }

            // ── 3. Destination Native Expressive Connected Buttons (Local vs YouTube Music) ──
            if (isLoggedIn) {
                ButtonGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    expandedRatio = 0.25f,
                    overflowIndicator = {}
                ) {
                    val groupScope = this
                    val destOptions = listOf(
                        Triple("Local Library", R.drawable.ic_library_music, 0),
                        Triple("YouTube Music", R.drawable.ic_youtube_music, 1)
                    )
                    destOptions.forEachIndexed { index, (label, iconRes, tabIdx) ->
                        val checked = selectedTab == tabIdx
                        customItem(
                            buttonGroupContent = {
                                val interactionSource = remember { MutableInteractionSource() }
                                val shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes()

                                ToggleButton(
                                    checked = checked,
                                    onCheckedChange = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedTab = tabIdx
                                    },
                                    modifier = with(groupScope) {
                                        Modifier
                                            .animateWidth(interactionSource)
                                            .weight(1f)
                                            .height(46.dp)
                                    },
                                    interactionSource = interactionSource,
                                    shapes = shapes,
                                    colors = ToggleButtonDefaults.toggleButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = if (tabIdx == 1) Color.Unspecified else (if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            },
                            menuContent = {}
                        )
                    }
                }
            }

            // ── 4. Playlist Filter Bar ──
            val totalPlaylistsCount = if (selectedTab == 0 || !isLoggedIn) localPlaylists.size else onlinePlaylists.size
            if (totalPlaylistsCount > 4 || searchQuery.isNotBlank()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter playlists...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                )
            }

            // ── 5. Big Grid Playlist Collection with Expressive Motion ──
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
            ) {
                AnimatedContent(
                    targetState = if (selectedTab == 0 || !isLoggedIn) PlaylistDestinationTab.LOCAL else PlaylistDestinationTab.YOUTUBE,
                    transitionSpec = {
                        (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                slideInHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { if (targetState == PlaylistDestinationTab.YOUTUBE) it / 4 else -it / 4 })
                            .togetherWith(
                                fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                        slideOutHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { if (targetState == PlaylistDestinationTab.YOUTUBE) -it / 4 else it / 4 }
                            )
                    },
                    label = "PlaylistTabTransition"
                ) { tab ->
                    if (tab == PlaylistDestinationTab.LOCAL) {
                        val filteredLocal = remember(localPlaylists, searchQuery) {
                            if (searchQuery.isBlank()) localPlaylists
                            else localPlaylists.filter { it.title.contains(searchQuery, ignoreCase = true) }
                        }
                        LocalPlaylistList(
                            playlists = filteredLocal,
                            searchQuery = searchQuery,
                            onCreateNew = {
                                if (onCreateNewLocalWithSongs != null) {
                                    onCreateNewLocalWithSongs(effectiveSongs)
                                } else {
                                    onCreateNewLocal()
                                }
                            },
                            onPlaylistSelected = { playlist ->
                                if (onSelectLocalPlaylistWithSongs != null) {
                                    onSelectLocalPlaylistWithSongs(playlist, effectiveSongs)
                                } else {
                                    onSelectLocalPlaylist(playlist)
                                }
                            }
                        )
                    } else {
                        val filteredOnline = remember(onlinePlaylists, searchQuery) {
                            if (searchQuery.isBlank()) onlinePlaylists
                            else onlinePlaylists.filter { it.title.contains(searchQuery, ignoreCase = true) }
                        }
                        OnlinePlaylistList(
                            playlists = filteredOnline,
                            searchQuery = searchQuery,
                            onCreateNew = {
                                if (onCreateNewOnlineWithSongs != null) {
                                    onCreateNewOnlineWithSongs(effectiveSongs)
                                } else {
                                    onCreateNewOnline()
                                }
                            },
                            onPlaylistSelected = { playlist ->
                                if (onSelectOnlinePlaylistWithSongs != null) {
                                    onSelectOnlinePlaylistWithSongs(playlist, effectiveSongs)
                                } else {
                                    onSelectOnlinePlaylist(playlist)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Backward compatible alias mapping AddToPlaylistDialog callers to AddToPlaylistBottomSheet.
 */
@Composable
fun AddToPlaylistDialog(
    song: SongItem?,
    localPlaylists: List<PlaylistEntity>,
    onlinePlaylists: List<OnlinePlaylist>,
    isLoggedIn: Boolean,
    onCreateNewLocal: () -> Unit,
    onCreateNewOnline: () -> Unit,
    onSelectLocalPlaylist: (PlaylistEntity) -> Unit,
    onSelectOnlinePlaylist: (OnlinePlaylist) -> Unit,
    onDeleteLocalPlaylist: ((PlaylistEntity) -> Unit)? = null,
    onRenameLocalPlaylist: ((PlaylistEntity, String) -> Unit)? = null,
    onDeleteOnlinePlaylist: ((OnlinePlaylist) -> Unit)? = null,
    onRenameOnlinePlaylist: ((OnlinePlaylist, String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AddToPlaylistBottomSheet(
        song = song,
        localPlaylists = localPlaylists,
        onlinePlaylists = onlinePlaylists,
        isLoggedIn = isLoggedIn,
        onCreateNewLocal = onCreateNewLocal,
        onCreateNewOnline = onCreateNewOnline,
        onSelectLocalPlaylist = onSelectLocalPlaylist,
        onSelectOnlinePlaylist = onSelectOnlinePlaylist,
        onDeleteLocalPlaylist = onDeleteLocalPlaylist,
        onRenameLocalPlaylist = onRenameLocalPlaylist,
        onDeleteOnlinePlaylist = onDeleteOnlinePlaylist,
        onRenameOnlinePlaylist = onRenameOnlinePlaylist,
        onDismiss = onDismiss
    )
}

@Composable
private fun LocalPlaylistList(
    playlists: List<PlaylistEntity>,
    searchQuery: String,
    onCreateNew: () -> Unit,
    onPlaylistSelected: (PlaylistEntity) -> Unit,
    onDelete: ((PlaylistEntity) -> Unit)? = null,
    onRename: ((PlaylistEntity) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current

    if (playlists.isEmpty() && searchQuery.isNotBlank()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No playlists matching \"$searchQuery\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyVerticalGrid(
            columns = rememberDialogGridCells(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // First item: Hero "Create New Playlist" Big Grid Card
            item(key = "create_new_local_playlist", contentType = "create_card") {
                val itemInteractionSource = remember { MutableInteractionSource() }
                val isPressed by itemInteractionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "CreateCardScale"
                )

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCreateNew()
                    },
                    interactionSource = itemInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "New Playlist",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Create fresh",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                }
            }

            // Playlist Cards in 2-Column Grid (No three-dots options)
            items(
                items = playlists,
                key = { "pl_${it.id}" },
                contentType = { "playlist_card" }
            ) { playlist ->
                val itemInteractionSource = remember { MutableInteractionSource() }
                val isPressed by itemInteractionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "CardPressScale"
                )

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPlaylistSelected(playlist)
                    },
                    interactionSource = itemInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!playlist.thumbnailUrl.isNullOrEmpty()) {
                                SpatialImage(
                                    model = playlist.thumbnailUrl,
                                    contentDescription = playlist.title,
                                    size = ImageSemanticSize.ThumbnailMedium,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_library_music),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = playlist.title,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Local Playlist",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlinePlaylistList(
    playlists: List<OnlinePlaylist>,
    searchQuery: String,
    onCreateNew: () -> Unit,
    onPlaylistSelected: (OnlinePlaylist) -> Unit,
    onDelete: ((OnlinePlaylist) -> Unit)? = null,
    onRename: ((OnlinePlaylist) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current

    if (playlists.isEmpty() && searchQuery.isNotBlank()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No playlists matching \"$searchQuery\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyVerticalGrid(
            columns = rememberDialogGridCells(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // First item: Hero "Create YouTube Music Playlist" Big Grid Card
            item(key = "create_new_online_playlist", contentType = "create_card") {
                val itemInteractionSource = remember { MutableInteractionSource() }
                val isPressed by itemInteractionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "OnlineCreateCardScale"
                )

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCreateNew()
                    },
                    interactionSource = itemInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_youtube_music),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "New YT Playlist",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Syncs with Google",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                }
            }

            // Playlist Cards in 2-Column Grid (No three-dots options)
            items(
                items = playlists,
                key = { "yt_${it.playlistId}" },
                contentType = { "online_playlist_card" }
            ) { playlist ->
                val itemInteractionSource = remember { MutableInteractionSource() }
                val isPressed by itemInteractionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "OnlineCardPressScale"
                )

                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPlaylistSelected(playlist)
                    },
                    interactionSource = itemInteractionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!playlist.thumbnailUrl.isNullOrEmpty()) {
                                SpatialImage(
                                    model = playlist.thumbnailUrl,
                                    contentDescription = playlist.title,
                                    size = ImageSemanticSize.ThumbnailMedium,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_youtube_music),
                                            contentDescription = null,
                                            tint = Color.Unspecified,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = playlist.title,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = playlist.songCount ?: "YouTube Playlist",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CreatePlaylistDialog(
    isOnline: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOnline) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_youtube_music),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = Color.Unspecified
                    )
                    Spacer(Modifier.width(10.dp))
                } else {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_library_music),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = if (isOnline) "New YouTube Music Playlist" else "New Local Playlist",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist Title") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim())
                    }
                },
                enabled = name.isNotBlank(),
                shapes = ExpressiveButtonTokens.shapes()) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun RenamePlaylistDialog(
    initialTitle: String,
    isOnline: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (isOnline) "Rename YouTube Playlist" else "Rename Local Playlist",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("New Title") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && name.trim() != initialTitle) {
                        onConfirm(name.trim())
                    }
                },
                enabled = name.isNotBlank() && name.trim() != initialTitle,
                shapes = ExpressiveButtonTokens.shapes()) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun rememberDialogGridCells(): GridCells {
    val density = LocalDensity.current
    val widthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    return remember(widthDp) {
        if (widthDp >= 600.dp) GridCells.Adaptive(minSize = 156.dp) else GridCells.Fixed(2)
    }
}
