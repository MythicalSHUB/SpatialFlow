@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Public
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.data.innertube.AccountManager
import com.codetrio.spatialflow.ui.theme.observeKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ContentRegionRow() {
    var showBottomSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val currentRegion by com.codetrio.spatialflow.data.innertube.YtmRegionManager.currentRegionFlow.collectAsStateWithLifecycle()
    val regionDisplayName = remember(currentRegion) {
        com.codetrio.spatialflow.data.innertube.YtmRegionManager.getRegionDisplayName(context)
    }

    ListItem(
        onClick = { showBottomSheet = true },
        content = {
            Column {
                Text(
                    text = "Content Region",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = regionDisplayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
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

    if (showBottomSheet) {
        YtmRegionSelectorBottomSheet(
            onDismissRequest = { showBottomSheet = false }
        )
    }
}

@Composable
fun ExploreSectionPriorityRow() {
    var showDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val priorityState = prefs.observeKey("explore_section_priority", "yt")
    val priority = priorityState.value
    val subtitle = if (priority == "spotify") "Spotify First" else "YouTube Music First"

    ListItem(
        onClick = { showDialog = true },
        content = {
            Column {
                Text(
                    text = "Explore Section Priority",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = null,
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

    if (showDialog) {
        ExploreSectionPriorityDialog(
            currentPriority = priority,
            onDismiss = { showDialog = false },
            onSelect = { selectedPriority ->
                prefs.edit().putString("explore_section_priority", selectedPriority).apply()
                showDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExploreSectionPriorityDialog(
    currentPriority: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val effectivePriority = if (currentPriority.isBlank()) "yt" else currentPriority

    val options = listOf(
        SelectionOption(
            key = "yt",
            title = "YouTube Music First",
            description = "Prioritize YouTube Music catalog, charts, and new releases",
            icon = Icons.Rounded.PlayCircle
        ),
        SelectionOption(
            key = "spotify",
            title = "Spotify First",
            description = "Prioritize Spotify browse cards, popular playlists, and featured artists",
            icon = Icons.Rounded.GraphicEq
        )
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Explore Section Priority",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Choose the default service priority when browsing and discovering music",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            SegmentedSelectionList(
                options = options,
                selectedKey = effectivePriority,
                onSelect = onSelect
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onDismiss,
                shapes = ExpressiveButtonTokens.shapes(),
                colors = ButtonDefaults.filledTonalButtonColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Explore Priority Selector",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Close",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun DefaultLibraryTabRow() {
    var showDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val defaultTabState = prefs.observeKey("default_library_tab", "")
    val defaultTab = defaultTabState.value
    val subtitle = if (defaultTab.isBlank()) "None (Overview)" else defaultTab

    ListItem(
        onClick = { showDialog = true },
        content = {
            Column {
                Text(
                    text = "Default Library Tab",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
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

    if (showDialog) {
        DefaultLibraryTabDialog(
            currentDefault = defaultTab,
            onDismiss = { showDialog = false },
            onSelect = { selectedTab ->
                prefs.edit().putString("default_library_tab", selectedTab).apply()
                showDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DefaultLibraryTabDialog(
    currentDefault: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var isLoggedIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isLoggedIn = withContext(Dispatchers.IO) {
            AccountManager.isLoggedIn(context)
        }
    }
    val options = remember(isLoggedIn) {
        if (isLoggedIn) {
            listOf(
                SelectionOption("", "None (Overview)", "Default home overview with recents and shortcuts", Icons.Rounded.LibraryMusic),
                SelectionOption("Playlists", "Playlists", "Quick access to created and synced playlists", Icons.AutoMirrored.Rounded.QueueMusic),
                SelectionOption("Spotify", "Spotify", "Spotify saved tracks, albums, and playlists", Icons.Rounded.GraphicEq),
                SelectionOption("Recap", "Recap", "Listening statistics and playback analytics", Icons.Rounded.Analytics),
                SelectionOption("Podcasts", "Podcasts", "Subscribed audio shows and episodes", Icons.Rounded.Podcasts),
                SelectionOption("Songs", "Songs", "Complete list of all tracks in library", Icons.Rounded.MusicNote),
                SelectionOption("Albums", "Albums", "Browsing by release album", Icons.Rounded.Album),
                SelectionOption("Artists", "Artists", "Browsing by musician or group", Icons.Rounded.Person),
                SelectionOption("Device Files", "Device Files", "Locally stored audio files on this device", Icons.Rounded.Folder)
            )
        } else {
            listOf(
                SelectionOption("", "None (Overview)", "Default home overview with recents and shortcuts", Icons.Rounded.LibraryMusic),
                SelectionOption("Playlists", "Playlists", "Quick access to created and synced playlists", Icons.AutoMirrored.Rounded.QueueMusic),
                SelectionOption("Spotify", "Spotify", "Spotify saved tracks, albums, and playlists", Icons.Rounded.GraphicEq),
                SelectionOption("Recap", "Recap", "Listening statistics and playback analytics", Icons.Rounded.Analytics),
                SelectionOption("Device Files", "Device Files", "Locally stored audio files on this device", Icons.Rounded.Folder)
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Default Library Tab",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isLoggedIn) "Select default active tab for logged-in library" else "Select default active tab for logged-out library",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                SegmentedSelectionList(
                    options = options,
                    selectedKey = currentDefault,
                    onSelect = onSelect
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onDismiss,
                shapes = ExpressiveButtonTokens.shapes(),
                colors = ButtonDefaults.filledTonalButtonColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Default Tab Selector",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Close",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
