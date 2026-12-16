@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SignalWifiOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.SettingsViewModel
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.util.SongDownloader
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun DownloadsScreen(
    navController: NavController,
    viewModel: SettingsViewModel,
    onDownloadFolderClick: () -> Unit
) {
    DownloadsScreenImpl(
        navController = navController,
        onDownloadFolderClick = onDownloadFolderClick,
        preferencesTabContent = { storageBytes, hasDownloadedSongs, onClearAllClick ->
            ScopedDownloadsPreferencesList(
                viewModel = viewModel,
                storageBytes = storageBytes,
                hasDownloadedSongs = hasDownloadedSongs,
                onDownloadFolderClick = onDownloadFolderClick,
                onClearAllClick = onClearAllClick
            )
        }
    )
}

@Composable
fun DownloadsScreen(
    navController: NavController,
    wifiOnlyDownload: Boolean,
    onWifiOnlyDownloadChange: (Boolean) -> Unit,
    downloadAudioQuality: String,
    onDownloadAudioQualityChange: (String) -> Unit,
    downloadAudioFormat: String,
    onDownloadAudioFormatChange: (String) -> Unit,
    autoDownloadFavorites: Boolean,
    onAutoDownloadFavoritesChange: (Boolean) -> Unit,
    offlineLyrics: Boolean,
    onOfflineLyricsChange: (Boolean) -> Unit,
    offlineOnlyMode: Boolean,
    onOfflineOnlyModeChange: (Boolean) -> Unit,
    downloadFolder: String?,
    onDownloadFolderClick: () -> Unit
) {
    DownloadsScreenImpl(
        navController = navController,
        onDownloadFolderClick = onDownloadFolderClick,
        preferencesTabContent = { storageBytes, hasDownloadedSongs, onClearAllClick ->
            DownloadsPreferencesListContent(
                wifiOnlyDownload = wifiOnlyDownload,
                onWifiOnlyDownloadChange = onWifiOnlyDownloadChange,
                downloadAudioQuality = downloadAudioQuality,
                onDownloadAudioQualityChange = onDownloadAudioQualityChange,
                downloadAudioFormat = downloadAudioFormat,
                onDownloadAudioFormatChange = onDownloadAudioFormatChange,
                autoDownloadFavorites = autoDownloadFavorites,
                onAutoDownloadFavoritesChange = onAutoDownloadFavoritesChange,
                offlineLyrics = offlineLyrics,
                onOfflineLyricsChange = onOfflineLyricsChange,
                offlineOnlyMode = offlineOnlyMode,
                onOfflineOnlyModeChange = onOfflineOnlyModeChange,
                downloadFolder = downloadFolder,
                storageBytes = storageBytes,
                hasDownloadedSongs = hasDownloadedSongs,
                onDownloadFolderClick = onDownloadFolderClick,
                onClearAllClick = onClearAllClick
            )
        }
    )
}

@Composable
private fun DownloadsScreenImpl(
    navController: NavController,
    onDownloadFolderClick: () -> Unit,
    preferencesTabContent: @Composable (storageBytes: Long, hasDownloadedSongs: Boolean, onClearAllClick: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val activity = remember(context) { context.findActivity() }
    val playerSharedViewModel = remember(activity) {
        activity?.let { ViewModelProvider(it)[PlayerSharedViewModel::class.java] }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var downloadedSongs by remember { mutableStateOf(emptyList<SongItem>()) }
    var storageBytes by remember { mutableLongStateOf(0L) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var pendingDeleteSongs by remember { mutableStateOf(emptyList<SongItem>()) }
    val downloadProgressMap by SongDownloader.downloadProgress.collectAsStateWithLifecycle()

    fun refreshData() {
        scope.launch(Dispatchers.IO) {
            val songs = SongDownloader.getAllDownloadedSongs(context)
            val bytes = SongDownloader.getDownloadedStorageBytes(context)
            withContext(Dispatchers.Main) {
                downloadedSongs = songs
                storageBytes = bytes
            }
        }
    }

    val deletePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingDeleteSongs
        pendingDeleteSongs = emptyList()
        if (result.resultCode == Activity.RESULT_OK && pending.isNotEmpty()) {
            val pendingIds = pending.map { it.id }.toSet()
            downloadedSongs = downloadedSongs.filterNot { it.id in pendingIds }
            pending.forEach { SongDownloader.downloadEvents.tryEmit(SongDownloader.DownloadEvent.Deleted(it)) }
            refreshData()
            scope.launch {
                val msg = if (pending.size == 1) "Deleted '${pending.first().title}'" else "Deleted ${pending.size} tracks"
                snackbarHostState.showSnackbar(message = msg, withDismissAction = true)
            }
        } else {
            refreshData()
        }
    }

    fun deleteSong(target: SongItem) {
        scope.launch(Dispatchers.IO) {
            when (val res = SongDownloader.deleteDownloadedSongWithResult(context, target)) {
                is SongDownloader.DeletionResult.Deleted -> {
                    withContext(Dispatchers.Main) {
                        downloadedSongs = downloadedSongs.filter {
                            it.id != target.id && (target.videoId.isNullOrEmpty() || it.videoId != target.videoId)
                        }
                    }
                    val bytes = SongDownloader.getDownloadedStorageBytes(context)
                    withContext(Dispatchers.Main) {
                        storageBytes = bytes
                        snackbarHostState.showSnackbar("Deleted '${target.title}'", withDismissAction = true)
                    }
                }
                is SongDownloader.DeletionResult.NeedsPermission -> {
                    withContext(Dispatchers.Main) {
                        pendingDeleteSongs = listOf(target)
                        deletePermissionLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                    }
                }
                is SongDownloader.DeletionResult.Failed -> {
                    withContext(Dispatchers.Main) {
                        refreshData()
                        snackbarHostState.showSnackbar("Could not delete '${target.title}'", withDismissAction = true)
                    }
                }
            }
        }
    }

    fun clearAllSongs() {
        val snapshot = downloadedSongs
        if (snapshot.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val remaining = mutableListOf<SongItem>()
            var deletedCount = 0
            snapshot.forEach { song ->
                if (SongDownloader.deleteDownloadedSongWithResult(context, song) is SongDownloader.DeletionResult.Deleted) {
                    deletedCount++
                } else {
                    remaining.add(song)
                }
            }
            if (remaining.isNotEmpty()) {
                val sender = SongDownloader.createBatchDeleteIntentSender(context, remaining)
                if (sender != null) {
                    withContext(Dispatchers.Main) {
                        pendingDeleteSongs = remaining
                        deletePermissionLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                    return@launch
                }
            }
            val bytes = SongDownloader.getDownloadedStorageBytes(context)
            withContext(Dispatchers.Main) {
                downloadedSongs = SongDownloader.getAllDownloadedSongs(context)
                storageBytes = bytes
                snackbarHostState.showSnackbar("Deleted $deletedCount tracks", withDismissAction = true)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshData()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Clear All Offline Songs?") },
            text = {
                val sizeText = Formatter.formatShortFileSize(context, storageBytes)
                Text("This will permanently remove ${downloadedSongs.size} tracks ($sizeText) from your device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        clearAllSongs()
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Delete All", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Downloads") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (downloadedSongs.isNotEmpty()) {
                        IconButton(onClick = { showClearConfirmDialog = true }, shapes = ExpressiveButtonTokens.iconShapes()) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear all downloads")
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // M3 Expressive Connected ButtonGroup tab switcher
            ButtonGroup(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                overflowIndicator = {}
            ) {
                customItem(
                    buttonGroupContent = {
                        val interaction = remember { MutableInteractionSource() }
                        ToggleButton(
                            checked = selectedTab == 0,
                            onCheckedChange = {
                                selectedTab = 0
                                refreshData()
                            },
                            interactionSource = interaction,
                            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                            modifier = Modifier
                                .animateWidth(interaction)
                                .weight(1f)
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tracks (${downloadedSongs.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    menuContent = {}
                )
                customItem(
                    buttonGroupContent = {
                        val interaction = remember { MutableInteractionSource() }
                        ToggleButton(
                            checked = selectedTab == 1,
                            onCheckedChange = { selectedTab = 1 },
                            interactionSource = interaction,
                            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                            modifier = Modifier
                                .animateWidth(interaction)
                                .weight(1f)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preferences", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    menuContent = {}
                )
            }

            if (selectedTab == 0) {
                DownloadsTracksTab(
                    downloadedSongs = downloadedSongs,
                    storageBytes = storageBytes,
                    downloadProgressMap = downloadProgressMap,
                    playerSharedViewModel = playerSharedViewModel,
                    onDeleteSong = ::deleteSong
                )
            } else {
                preferencesTabContent(
                    storageBytes,
                    downloadedSongs.isNotEmpty()
                ) { showClearConfirmDialog = true }
            }
        }
    }
}

@Composable
private fun DownloadsTracksTab(
    downloadedSongs: List<SongItem>,
    storageBytes: Long,
    downloadProgressMap: Map<String, Int>,
    playerSharedViewModel: PlayerSharedViewModel?,
    onDeleteSong: (SongItem) -> Unit
) {
    val context = LocalContext.current
    val activeDownloads = remember(downloadProgressMap) { downloadProgressMap.entries.toList() }
    val storageFormatted = remember(storageBytes, context) { Formatter.formatShortFileSize(context, storageBytes) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "storage_summary", contentType = "summary") {
            ElevatedCard(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${downloadedSongs.size} Offline Tracks",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$storageFormatted used on device",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (activeDownloads.isNotEmpty()) {
                            ContainedLoadingIndicator(modifier = Modifier.size(48.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    if (downloadedSongs.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        SplitButtonLayout(
                            leadingButton = {
                                Button(
                                    onClick = {
                                        playerSharedViewModel?.setSongList(downloadedSongs)
                                        playerSharedViewModel?.playSong(downloadedSongs.first())
                                    },
                                    shapes = ExpressiveButtonTokens.shapes()
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Play All Offline")
                                }
                            },
                            trailingButton = {
                                FilledTonalIconButton(
                                    onClick = {
                                        val shuffled = downloadedSongs.shuffled()
                                        playerSharedViewModel?.setSongList(shuffled)
                                        playerSharedViewModel?.playSong(shuffled.first())
                                    },
                                    shapes = ExpressiveButtonTokens.iconShapes()
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle play offline")
                                }
                            }
                        )
                    }
                }
            }
        }

        if (activeDownloads.isNotEmpty()) {
            item(key = "active_header", contentType = "header") {
                Text(
                    text = "Active Downloads (${activeDownloads.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(
                items = activeDownloads,
                key = { "active_${it.key}" },
                contentType = { "active_download" }
            ) { (videoId, progress) ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text("Downloading audio stream…") },
                        supportingContent = {
                            Column {
                                Spacer(Modifier.height(6.dp))
                                LinearWavyProgressIndicator(
                                    progress = { (progress / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(4.dp))
                                Text("$progress%", style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { SongDownloader.pauseDownload(videoId) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                                }
                                IconButton(onClick = { SongDownloader.cancelDownload(context, videoId) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    )
                }
            }
        }

        if (downloadedSongs.isEmpty()) {
            item(key = "empty_state", contentType = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadForOffline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("No offline tracks saved", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Downloaded songs appear here for offline playback",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item(key = "saved_header", contentType = "header") {
                Text(
                    text = "Saved Tracks (${downloadedSongs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            itemsIndexed(
                items = downloadedSongs,
                key = { _, it -> "song_${it.id}_${it.videoId.orEmpty()}" },
                contentType = { _, _ -> "saved_song" }
            ) { index, song ->
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (value == SwipeToDismissBoxValue.EndToStart || value == SwipeToDismissBoxValue.StartToEnd) {
                            onDeleteSong(song)
                            false
                        } else false
                    }
                )
                val itemShape = getSettingsSegmentedShape(index, downloadedSongs.size)
                SwipeToDismissBox(
                    state = dismissState,
                    backgroundContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(itemShape)
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                ) {
                    Surface(
                        onClick = {
                            playerSharedViewModel?.setSongList(downloadedSongs)
                            playerSharedViewModel?.playSong(song)
                        },
                        shape = itemShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                SpatialImage(
                                    model = song,
                                    contentDescription = null,
                                    size = ImageSemanticSize.ThumbnailSmall,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(MaterialTheme.shapes.small),
                                    error = painterResource(id = R.drawable.default_album_art)
                                )
                            },
                            headlineContent = {
                                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                val ext = song.path?.substringAfterLast('.', "")?.uppercase()?.takeIf { it.isNotEmpty() }
                                val sub = if (ext != null) "${song.artist} • $ext" else song.artist
                                Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                IconButton(onClick = { onDeleteSong(song) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete ${song.title}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopedDownloadsPreferencesList(
    viewModel: SettingsViewModel,
    storageBytes: Long,
    hasDownloadedSongs: Boolean,
    onDownloadFolderClick: () -> Unit,
    onClearAllClick: () -> Unit
) {
    val context = LocalContext.current
    val storageFormatted = remember(storageBytes, context) { Formatter.formatShortFileSize(context, storageBytes) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "pref_format_quality", contentType = "group_card") {
            val downloadAudioFormat by viewModel.downloadAudioFormat.collectAsStateWithLifecycle()
            val downloadAudioQuality by viewModel.downloadAudioQuality.collectAsStateWithLifecycle()
            DownloadsFormatQualityCard(
                downloadAudioFormat = downloadAudioFormat,
                onDownloadAudioFormatChange = { viewModel.setDownloadAudioFormat(it) },
                downloadAudioQuality = downloadAudioQuality,
                onDownloadAudioQualityChange = { viewModel.setDownloadAudioQuality(it) }
            )
        }

        item(key = "pref_network", contentType = "switch_card") {
            val offlineOnlyMode by viewModel.offlineOnlyMode.collectAsStateWithLifecycle()
            val wifiOnlyDownload by viewModel.wifiOnlyDownload.collectAsStateWithLifecycle()
            val autoDownloadFavorites by viewModel.autoDownloadFavorites.collectAsStateWithLifecycle()
            val offlineLyrics by viewModel.offlineLyrics.collectAsStateWithLifecycle()
            DownloadsNetworkCard(
                offlineOnlyMode = offlineOnlyMode,
                onOfflineOnlyModeChange = { viewModel.setOfflineOnlyMode(it) },
                wifiOnlyDownload = wifiOnlyDownload,
                onWifiOnlyDownloadChange = { viewModel.setWifiOnlyDownload(it) },
                autoDownloadFavorites = autoDownloadFavorites,
                onAutoDownloadFavoritesChange = { viewModel.setAutoDownloadFavorites(it) },
                offlineLyrics = offlineLyrics,
                onOfflineLyricsChange = { viewModel.setOfflineLyrics(it) }
            )
        }

        item(key = "pref_storage", contentType = "storage_card") {
            val downloadFolder by viewModel.downloadFolder.collectAsStateWithLifecycle()
            DownloadsStorageCard(
                downloadFolder = downloadFolder,
                storageFormatted = storageFormatted,
                hasDownloadedSongs = hasDownloadedSongs,
                onDownloadFolderClick = onDownloadFolderClick,
                onClearAllClick = onClearAllClick
            )
        }
    }
}

@Composable
private fun DownloadsPreferencesListContent(
    wifiOnlyDownload: Boolean,
    onWifiOnlyDownloadChange: (Boolean) -> Unit,
    downloadAudioQuality: String,
    onDownloadAudioQualityChange: (String) -> Unit,
    downloadAudioFormat: String,
    onDownloadAudioFormatChange: (String) -> Unit,
    autoDownloadFavorites: Boolean,
    onAutoDownloadFavoritesChange: (Boolean) -> Unit,
    offlineLyrics: Boolean,
    onOfflineLyricsChange: (Boolean) -> Unit,
    offlineOnlyMode: Boolean,
    onOfflineOnlyModeChange: (Boolean) -> Unit,
    downloadFolder: String?,
    storageBytes: Long,
    hasDownloadedSongs: Boolean,
    onDownloadFolderClick: () -> Unit,
    onClearAllClick: () -> Unit
) {
    val context = LocalContext.current
    val storageFormatted = remember(storageBytes, context) { Formatter.formatShortFileSize(context, storageBytes) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "pref_format_quality", contentType = "group_card") {
            DownloadsFormatQualityCard(
                downloadAudioFormat = downloadAudioFormat,
                onDownloadAudioFormatChange = onDownloadAudioFormatChange,
                downloadAudioQuality = downloadAudioQuality,
                onDownloadAudioQualityChange = onDownloadAudioQualityChange
            )
        }

        item(key = "pref_network", contentType = "switch_card") {
            DownloadsNetworkCard(
                offlineOnlyMode = offlineOnlyMode,
                onOfflineOnlyModeChange = onOfflineOnlyModeChange,
                wifiOnlyDownload = wifiOnlyDownload,
                onWifiOnlyDownloadChange = onWifiOnlyDownloadChange,
                autoDownloadFavorites = autoDownloadFavorites,
                onAutoDownloadFavoritesChange = onAutoDownloadFavoritesChange,
                offlineLyrics = offlineLyrics,
                onOfflineLyricsChange = onOfflineLyricsChange
            )
        }

        item(key = "pref_storage", contentType = "storage_card") {
            DownloadsStorageCard(
                downloadFolder = downloadFolder,
                storageFormatted = storageFormatted,
                hasDownloadedSongs = hasDownloadedSongs,
                onDownloadFolderClick = onDownloadFolderClick,
                onClearAllClick = onClearAllClick
            )
        }
    }
}

@Composable
private fun DownloadsFormatQualityCard(
    downloadAudioFormat: String,
    onDownloadAudioFormatChange: (String) -> Unit,
    downloadAudioQuality: String,
    onDownloadAudioQualityChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Audio Format & Quality",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        SettingsGroupCard(
            items = listOf(
                {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Container Format", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(10.dp))
                        val formats = remember { listOf("flac", "m4a", "opus", "mp3") }
                        ConnectedToggleRow(
                            items = formats,
                            selectedIndex = formats.indexOfFirst { it.equals(downloadAudioFormat, ignoreCase = true) }.coerceAtLeast(0),
                            labelFor = { it.uppercase() },
                            onSelect = { onDownloadAudioFormatChange(formats[it]) }
                        )
                    }
                },
                {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Target Bitrate", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(10.dp))
                        val qualities = remember { listOf("High" to "320k", "Medium" to "160k", "Low" to "96k") }
                        ConnectedToggleRow(
                            items = qualities,
                            selectedIndex = qualities.indexOfFirst { it.first.equals(downloadAudioQuality, ignoreCase = true) }.coerceAtLeast(0),
                            labelFor = { "${it.first} (${it.second})" },
                            onSelect = { onDownloadAudioQualityChange(qualities[it].first) }
                        )
                    }
                }
            )
        )
    }
}

@Composable
private fun DownloadsNetworkCard(
    offlineOnlyMode: Boolean,
    onOfflineOnlyModeChange: (Boolean) -> Unit,
    wifiOnlyDownload: Boolean,
    onWifiOnlyDownloadChange: (Boolean) -> Unit,
    autoDownloadFavorites: Boolean,
    onAutoDownloadFavoritesChange: (Boolean) -> Unit,
    offlineLyrics: Boolean,
    onOfflineLyricsChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Offline & Network",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        SettingsGroupCard(
            items = listOf(
                {
                    NativeSwitchItem(
                        title = "Offline Only Mode",
                        subtitle = "Hide remote streams and prioritize local downloads",
                        icon = Icons.Rounded.DownloadForOffline,
                        checked = offlineOnlyMode,
                        onCheckedChange = onOfflineOnlyModeChange
                    )
                },
                {
                    NativeSwitchItem(
                        title = "Download over Wi-Fi Only",
                        subtitle = "Prevent downloading songs on mobile data",
                        icon = if (wifiOnlyDownload) Icons.Rounded.Wifi else Icons.Rounded.SignalWifiOff,
                        checked = wifiOnlyDownload,
                        onCheckedChange = onWifiOnlyDownloadChange
                    )
                },
                {
                    NativeSwitchItem(
                        title = "Auto-Download Favorites",
                        subtitle = "Automatically download tracks when favorited",
                        icon = Icons.Rounded.MusicNote,
                        checked = autoDownloadFavorites,
                        onCheckedChange = onAutoDownloadFavoritesChange
                    )
                },
                {
                    NativeSwitchItem(
                        title = "Download Synchronized Lyrics",
                        subtitle = "Cache lyrics alongside offline tracks",
                        icon = Icons.Rounded.Lyrics,
                        checked = offlineLyrics,
                        onCheckedChange = onOfflineLyricsChange
                    )
                }
            )
        )
    }
}

@Composable
private fun DownloadsStorageCard(
    downloadFolder: String?,
    storageFormatted: String,
    hasDownloadedSongs: Boolean,
    onDownloadFolderClick: () -> Unit,
    onClearAllClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Storage",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        SettingsGroupCard(
            items = listOf(
                {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(onClick = onDownloadFolderClick),
                        leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                        headlineContent = { Text("Download Directory") },
                        supportingContent = { Text(downloadFolder ?: "Default: /Downloads/SpatialFlow/Songs") }
                    )
                },
                {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(enabled = hasDownloadedSongs, onClick = onClearAllClick),
                        leadingContent = {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        headlineContent = {
                            Text("Clear All Downloads", color = MaterialTheme.colorScheme.error)
                        },
                        supportingContent = { Text("Free up $storageFormatted") }
                    )
                }
            )
        )
    }
}

@Composable
internal fun <T> ConnectedToggleRow(
    items: List<T>,
    selectedIndex: Int,
    labelFor: (T) -> String,
    onSelect: (Int) -> Unit
) {
    ButtonGroup(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        overflowIndicator = {}
    ) {
        items.forEachIndexed { index, item ->
            customItem(
                buttonGroupContent = {
                    val interaction = remember { MutableInteractionSource() }
                    val shapes = when {
                        items.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }
                    ToggleButton(
                        checked = selectedIndex == index,
                        onCheckedChange = { if (selectedIndex != index) onSelect(index) },
                        interactionSource = interaction,
                        shapes = shapes,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .animateWidth(interaction)
                            .weight(1f)
                    ) {
                        Text(labelFor(item), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                menuContent = {}
            )
        }
    }
}

@Composable
private fun NativeSwitchItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { onCheckedChange(!checked) },
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    )
}
