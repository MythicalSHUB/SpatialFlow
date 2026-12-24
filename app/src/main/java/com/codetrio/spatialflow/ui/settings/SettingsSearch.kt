@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.ui.SettingsRoute
import kotlinx.coroutines.launch

internal data class SettingsSearchEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val categoryTitle: String,
    val route: String,
    val icon: ImageVector,
    val keywords: String = ""
)

internal val SETTINGS_SEARCH_ENTRIES: List<SettingsSearchEntry> = listOf(
    // ── Account & Sync ──
    SettingsSearchEntry("acc_main", "Account & Sync", "Connected services, Live Presence, YT sync & data saver", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.AccountCircle, "profile login sign in accounts"),
    SettingsSearchEntry("acc_live", "SpatialFlow Live Presence", "Share anonymous playback heartbeat with listeners", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.Sensors, "live status community heartbeat"),
    SettingsSearchEntry("acc_yt_sync", "Sync Playlists (YouTube Music)", "Auto-update playlists and library with YouTube Music", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.CloudSync, "yt sync youtube playlist cookie"),
    SettingsSearchEntry("acc_pause_history", "Pause Listening History", "Stop tracking played songs for recommendations", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.History, "privacy tracking"),
    SettingsSearchEntry("acc_data_saver", "Data Saver (Wi-Fi Only)", "Restrict streaming and high-res covers to Wi-Fi", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.DataSaverOn, "mobile data bandwidth"),
    SettingsSearchEntry("acc_region", "Content Region", "Select YouTube Music chart & recommendation country", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.Public, "country locale region ytm"),
    SettingsSearchEntry("acc_diagnostics", "Account Diagnostics Tool", "Inspect active cookies and sync credentials", "Account & Sync", SettingsRoute.Account.route, Icons.Rounded.VpnKey, "token cookie auth signature"),
    SettingsSearchEntry("acc_lastfm", "Last.fm Scrobbling", "Link Last.fm account and scrobbling preferences", "Account & Sync", SettingsRoute.LastFm.route, Icons.Rounded.GraphicEq, "scrobble tracker"),
    SettingsSearchEntry("acc_discord", "Discord Rich Presence", "Show currently playing song on Discord", "Account & Sync", SettingsRoute.DiscordSettings.route, Icons.Rounded.AccountCircle, "rpc discord status"),
    SettingsSearchEntry("acc_telegram", "Telegram Integration", "Browse Telegram audio, bots & channels", "Account & Sync", SettingsRoute.TelegramSettings.route, Icons.Rounded.CloudSync, "tg bot channels"),
    SettingsSearchEntry("acc_tidal", "Tidal Connector", "Configure Tidal lossless streaming account", "Account & Sync", SettingsRoute.TidalSettings.route, Icons.Rounded.HighQuality, "flac hires"),
    SettingsSearchEntry("acc_deezer", "Deezer Connector", "Configure Deezer lossless streaming account", "Account & Sync", SettingsRoute.DeezerSettings.route, Icons.Rounded.HighQuality, "flac arl"),
    SettingsSearchEntry("acc_muzo_cloud", "Muzo Cloud Profile", "Cloud playlists, listening stats & friends", "Account & Sync", SettingsRoute.MuzoCloudAccount.route, Icons.Rounded.AccountCircle, "muzo profile friends social"),
    SettingsSearchEntry("acc_muzo_data", "Muzo Data Connector", "Configure Muzo data provider", "Account & Sync", SettingsRoute.MuzoSettings.route, Icons.Rounded.CloudSync, "muzo canvas"),

    // ── Playback ──
    SettingsSearchEntry("pb_main", "Playback", "Audio behavior, crossfade, audio focus", "Playback", SettingsRoute.Playback.route, Icons.Rounded.PlayCircle, "player sound"),
    SettingsSearchEntry("pb_quality", "Audio Quality & OPUS", "Streaming bitrate and OPUS preference", "Playback", SettingsRoute.Playback.route, Icons.Rounded.HighQuality, "bitrate high low opus"),
    SettingsSearchEntry("pb_norm", "Volume Normalization", "Target LUFS loudness balancing", "Playback", SettingsRoute.Playback.route, Icons.Rounded.Equalizer, "lufs gain replaygain"),
    SettingsSearchEntry("pb_behavior", "Playback Behavior & Bluetooth", "Autoplay, audio focus, disconnect & resume", "Playback", SettingsRoute.Playback.route, Icons.Rounded.Bluetooth, "headset pause focus"),
    SettingsSearchEntry("pb_lyrics", "Lyrics Romanization", "Romanized lyrics and provider preferences", "Playback", SettingsRoute.Playback.route, Icons.Rounded.Lyrics, "translation romanize"),
    SettingsSearchEntry("pb_network", "FastFallback DNS & DoH", "HTTP/2 engine, DoH fallback & cache cleanup", "Playback", SettingsRoute.Playback.route, Icons.Rounded.NetworkCheck, "dns cache network"),
    SettingsSearchEntry("pb_reset", "Reset Playback Settings", "Restore all playback, DAC, and crossmix defaults", "Playback", SettingsRoute.Playback.route, Icons.Rounded.RestartAlt, "default restore"),

    // ── Crossmix & Transitions ──
    SettingsSearchEntry("cm_main", "Crossmix & Crossfade", "Transition mode, crossfade length & DJ AutoMix", "Playback", SettingsRoute.CrossmixSettings.route, Icons.Rounded.Tune, "automix transition dj gapless echo vinyl"),

    // ── Lossless & USB DAC ──
    SettingsSearchEntry("ls_main", "Lossless Audio & USB DAC", "FLAC streaming pool, realtime upgrade & bit-perfect DAC", "Playback", SettingsRoute.LosslessSettings.route, Icons.Rounded.Usb, "flac dac bitperfect usb hi-res upgrade"),
    SettingsSearchEntry("ls_pool", "Source Pool Status", "Inspect lossless source pool health and providers", "Playback", SettingsRoute.SourcePool.route, Icons.Rounded.NetworkCheck, "pool status health"),
    SettingsSearchEntry("ls_addons", "Lossless Addons", "Manage external lossless resolver addons", "Playback", SettingsRoute.LosslessAddons.route, Icons.Rounded.Layers, "extension plugin addon"),

    // ── Music Management ──
    SettingsSearchEntry("mm_main", "Music Management", "Folders, audio filtering, hidden folders & rescan", "Music Management", SettingsRoute.MusicManagement.route, Icons.Rounded.LibraryMusic, "library local songs scan"),
    SettingsSearchEntry("mm_folders", "Library Folders & Hidden Folders", "Choose scanned folders and exclude paths", "Music Management", SettingsRoute.MusicManagement.route, Icons.Rounded.Folder, "directories hide exclude"),
    SettingsSearchEntry("mm_storage", "Storage & Cache", "Manage song cache and image cache size", "Music Management", SettingsRoute.MusicManagement.route, Icons.Rounded.Storage, "clear cache space"),

    // ── Downloads ──
    SettingsSearchEntry("dl_main", "Downloads", "Download manager, offline mode & audio format", "Downloads", SettingsRoute.Downloads.route, Icons.Rounded.Download, "offline save mp3 flac"),

    // ── Appearance ──
    SettingsSearchEntry("ap_main", "Appearance", "Themes, layout, visual styles & fonts", "Appearance", SettingsRoute.Appearance.route, Icons.Rounded.Palette, "dark light amoled"),
    SettingsSearchEntry("ap_theme", "Theme & AMOLED Black", "Dark mode, pure black & dynamic album theme", "Appearance", SettingsRoute.Appearance.route, Icons.Rounded.Palette, "colors dynamic material"),
    SettingsSearchEntry("ap_glass", "Liquid Glass Settings", "Refraction, blur, vibrancy & iOS 27 glass presets", "Appearance", SettingsRoute.LiquidGlassSettings.route, Icons.Rounded.WaterDrop, "glass blur frosted liquid optics"),
    SettingsSearchEntry("ap_player", "Now Playing Screen", "Player theme, seek bar style, Canvas priority & film grain", "Appearance", SettingsRoute.Appearance.route, Icons.Rounded.PlayCircle, "fluid static wavy seekbar canvas transition"),
    SettingsSearchEntry("ap_navbar", "Navigation Bar", "Bar style, hide labels for compact Expressive docked bar & slide on scroll", "Appearance", SettingsRoute.Appearance.route, Icons.Rounded.Layers, "bottom nav floating docked labels expressive"),
    SettingsSearchEntry("ap_refresh", "High Refresh Rate", "Force 90Hz / 120Hz smooth rendering", "Appearance", SettingsRoute.Appearance.route, Icons.Rounded.Speed, "fps 120hz 90hz display"),
    SettingsSearchEntry("ap_fonts", "Fonts & App Icon", "Custom typography and launcher icon styles", "Appearance", SettingsRoute.Appearance.route, Icons.Rounded.AutoAwesome, "font icon launcher"),

    // ── Haptics ──
    SettingsSearchEntry("hp_main", "Haptics", "Music haptics, vibration strength & punch boost", "Haptics", SettingsRoute.Haptics.route, Icons.Rounded.Vibration, "vibrate tactile"),
    SettingsSearchEntry("hp_ui", "UI Touch Feedback", "Play/Pause, slider detents, favorite & queue haptics", "Haptics", SettingsRoute.Haptics.route, Icons.Rounded.Tune, "seek heart favorite queue detent"),
    SettingsSearchEntry("hp_power", "Pause in Background & Battery Saver", "Pause music haptics when backgrounded or power saving", "Haptics", SettingsRoute.Haptics.route, Icons.Rounded.DataSaverOn, "battery saver background"),

    // ── Backup, Diagnostics & About ──
    SettingsSearchEntry("bk_main", "Backup & Restore", "Export, import & schedule automatic settings backups", "Backup & Restore", SettingsRoute.BackupRestore.route, Icons.Rounded.SettingsBackupRestore, "export import json"),
    SettingsSearchEntry("fb_main", "Feedback & Bug Reports", "Report issues, request features & export logs", "Feedback", SettingsRoute.Feedback.route, Icons.Rounded.BugReport, "bug issue support"),
    SettingsSearchEntry("fb_logger", "Developer Logger", "Inspect live internal app logs", "Feedback", SettingsRoute.DeveloperLogger.route, Icons.Rounded.Terminal, "logcat debug logs"),
    SettingsSearchEntry("fb_providers", "Check Provider Status", "Test reachability and latency across backends", "Playback", SettingsRoute.CheckProviders.route, Icons.Rounded.NetworkCheck, "ping latency status"),
    SettingsSearchEntry("ab_whatsnew", "What's New", "Recent release highlights and changelog", "About", SettingsRoute.WhatsNew.route, Icons.Rounded.NewReleases, "changelog updates"),
    SettingsSearchEntry("ab_main", "About", "App version, credits & updates", "About", SettingsRoute.About.route, Icons.Rounded.Info, "version credits update")
)

private val QUICK_SUGGESTION_KEYS = setOf(
    "acc_main",
    "acc_live",
    "ls_main",
    "cm_main",
    "ap_glass",
    "hp_main",
    "bk_main"
)

/**
 * Filters and ranks [entries] against [query], prioritizing title prefix matches,
 * then title substrings, then subtitle/category/keyword matches.
 */
internal fun filterSettingsSearchEntries(
    query: String,
    entries: List<SettingsSearchEntry> = SETTINGS_SEARCH_ENTRIES
): List<SettingsSearchEntry> {
    val trimmed = query.trim().lowercase()
    if (trimmed.isEmpty()) return emptyList()

    val ranked = mutableListOf<Pair<Int, SettingsSearchEntry>>()
    for (i in entries.indices) {
        val entry = entries[i]
        val title = entry.title.lowercase()
        val subtitle = entry.subtitle.lowercase()
        val category = entry.categoryTitle.lowercase()
        val keywords = entry.keywords.lowercase()

        val score = when {
            title.startsWith(trimmed) -> 0
            title.contains(trimmed) -> 1
            category.contains(trimmed) || subtitle.contains(trimmed) || keywords.contains(trimmed) -> 2
            else -> continue
        }
        ranked.add(score to entry)
    }
    return ranked.sortedBy { it.first }.map { it.second }
}

/**
 * Material 3 SearchBar with ExpandedFullScreenSearchBar for instant settings navigation.
 */
@Composable
fun SettingsSearchBar(
    onNavigateRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchBarState = rememberSearchBarState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val isExpanded = searchBarState.currentValue == SearchBarValue.Expanded

    val results = remember(query) {
        filterSettingsSearchEntries(query)
    }
    val quickSuggestions = remember {
        SETTINGS_SEARCH_ENTRIES.filter { it.key in QUICK_SUGGESTION_KEYS }
    }

    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            query = query,
            onQueryChange = { query = it },
            onSearch = {
                val first = filterSettingsSearchEntries(query).firstOrNull()
                if (first != null) {
                    scope.launch {
                        searchBarState.animateToCollapsed()
                        query = ""
                        onNavigateRoute(first.route)
                    }
                }
            },
            expanded = isExpanded,
            onExpandedChange = { expanded ->
                scope.launch {
                    if (expanded) searchBarState.animateToExpanded()
                    else searchBarState.animateToCollapsed()
                }
            },
            placeholder = {
                Text(
                    text = "Search settings",
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            leadingIcon = {
                if (isExpanded) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                searchBarState.animateToCollapsed()
                                query = ""
                            }
                        },
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                }
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search"
                        )
                    }
                }
            } else {
                null
            }
        )
    }

    SearchBar(
        state = searchBarState,
        inputField = inputField,
        modifier = modifier.fillMaxWidth()
    )

    if (isExpanded) {
        ExpandedFullScreenSearchBar(
            state = searchBarState,
            inputField = inputField
        ) {
            val activeList = if (query.isBlank()) quickSuggestions else results
            if (query.isNotBlank() && activeList.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No settings found for \"$query\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    FilledTonalButton(
                        onClick = { query = "" },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shapes = ExpressiveButtonTokens.shapes()
                    ) {
                        Text("Clear search")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    item(key = "search_section_label", contentType = "header") {
                        Text(
                            text = if (query.isBlank()) "Quick Jump" else "Results (${activeList.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    itemsIndexed(
                        items = activeList,
                        key = { _, entry -> entry.key },
                        contentType = { _, _ -> "settings_search_row" }
                    ) { index, entry ->
                        Surface(
                            shape = getSettingsSegmentedShape(index, activeList.size),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ListItem(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        scope.launch {
                                            searchBarState.animateToCollapsed()
                                            query = ""
                                            onNavigateRoute(entry.route)
                                        }
                                    },
                                leadingContent = {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = entry.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(9.dp)
                                        )
                                    }
                                },
                                headlineContent = {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                supportingContent = {
                                    Column {
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.categoryTitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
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
                    }
                }
            }
        }
    }
}
