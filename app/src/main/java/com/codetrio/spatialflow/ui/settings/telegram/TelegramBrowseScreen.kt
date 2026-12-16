@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.telegram

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.os.ConfigurationCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.service.AudioPlaybackService
import com.codetrio.spatialflow.telegram.TelegramChannel
import com.codetrio.spatialflow.telegram.TelegramChannelSync
import com.codetrio.spatialflow.telegram.TelegramClient
import com.codetrio.spatialflow.telegram.TelegramMessageFilter
import com.codetrio.spatialflow.telegram.TelegramTrack
import com.codetrio.spatialflow.telegram.toFormatTag
import com.codetrio.spatialflow.telegram.toSongItem
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val TelegramBlue = Color(0xFF2AABEE)
private val LosslessGreen = Color(0xFF10B981)

/**
 * Material 3 Expressive Telegram Channel & Group Discovery screen.
 * Featuring:
 *  - Floating pill search dock with fluid spring interaction
 *  - Expressive tonal chips with high-contrast active state and shape morphing
 *  - Connected ButtonGroup with pushing neighbor spring physics
 *  - Expandable spring-animated audio drawers with lossless badge telemetry
 *  - Direct playback and queue controls via AudioPlaybackService
 */
@Composable
fun TelegramBrowseScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var losslessOnly by remember { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<TelegramChannel>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        losslessOnly = withContext(Dispatchers.IO) {
            context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
                .getBoolean("telegram_lossless_only", true)
        }
    }

    val presetQueries = remember {
        listOf(
            "FLAC Discographies",
            "Lossless Audio",
            "Hi-Res 24-Bit",
            "Vinyl Rips",
            "Studio Masters",
            "Classical FLAC",
            "Audiophile Vault",
        )
    }

    fun performSearch(searchQuery: String) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty() || searching) return
        searching = true
        searched = true
        keyboardController?.hide()
        coroutineScope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    TelegramClient.searchChannels(trimmed)
                }.getOrElse { e ->
                    SnackbarController.showMessage("Search error: ${e.message}")
                    emptyList()
                }
            }
            results = found
            searching = false
        }
    }

    SettingsScaffold(
        title = "Discover Telegram Audio",
        onBack = { navController.navigateUp() },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
        ) {
            // ── Expressive Search Dock ─────────────────────────────────────────
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = TelegramBlue.copy(alpha = 0.15f),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_telegram),
                                contentDescription = null,
                                tint = TelegramBlue,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                text = "Search channels, @username, or link...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { performSearch(query) }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = TelegramBlue,
                        ),
                        modifier = Modifier.weight(1f),
                    )

                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.size(32.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = { performSearch(query) },
                        modifier = Modifier.size(36.dp),
                        shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = TelegramBlue,
                        )
                    }
                }
            }

            // ── Expressive Filter Strip ────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // High-priority Lossless Toggle Chip
                FilterChip(
                    selected = losslessOnly,
                    onClick = {
                        val next = !losslessOnly
                        losslessOnly = next
                        coroutineScope.launch(Dispatchers.IO) {
                            context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
                                .edit().putBoolean("telegram_lossless_only", next).apply()
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (losslessOnly) Icons.Rounded.Check else Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text("Lossless Only", fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(16.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LosslessGreen.copy(alpha = 0.2f),
                        selectedLabelColor = LosslessGreen,
                        selectedLeadingIconColor = LosslessGreen,
                    ),
                )

                presetQueries.forEach { preset ->
                    val isSelected = query.equals(preset, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            query = preset
                            performSearch(preset)
                        },
                        label = { Text(preset) },
                        shape = RoundedCornerShape(16.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TelegramBlue.copy(alpha = 0.2f),
                            selectedLabelColor = TelegramBlue,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    )
                }
            }

            // ── Content Area: Results / Searching / Zero States ────────────────
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
            ) {
                when {
                    searching -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = TelegramBlue.copy(alpha = 0.12f),
                                    modifier = Modifier.size(64.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        LoadingIndicator(
                                            color = TelegramBlue,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "Searching Telegram MTProto CDN...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    searched && results.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(72.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.SearchOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(36.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "No channels found for \"$query\"",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Try pasting an exact @username (e.g. @flac_lossless) or a full invite link like t.me/+invite.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    !searched -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            item(key = "discover_hero", contentType = "hero_card") {
                                Surface(
                                    shape = RoundedCornerShape(28.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = TelegramBlue.copy(alpha = 0.2f),
                                                modifier = Modifier.size(48.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_telegram),
                                                        contentDescription = null,
                                                        tint = TelegramBlue,
                                                        modifier = Modifier.size(28.dp),
                                                    )
                                                }
                                            }
                                            Column {
                                                Text(
                                                    text = "Bit-Perfect Lossless Archives",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = "Stream original 16/24-bit FLACs directly",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }

                                        Text(
                                            text = "Telegram servers preserve original audio without transcoding. Discover public discographies, vinyl rips, and audiophile groups and sync them straight into your SpatialFlow library.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            item(key = "popular_header", contentType = "section_header") {
                                Text(
                                    text = "Popular Audiophile Searches",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }

                            items(
                                items = presetQueries,
                                key = { it },
                                contentType = { "preset_query" },
                            ) { preset ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable {
                                            query = preset
                                            performSearch(preset)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Headphones,
                                                contentDescription = null,
                                                tint = TelegramBlue,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = preset,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(
                                items = results,
                                key = { it.chatId },
                                contentType = { "channel_card" },
                            ) { channel ->
                                ExpressiveChannelCard(
                                    channel = channel,
                                    losslessOnly = losslessOnly,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Channel Card with connected button controls and
 * spring-expanding audio preview drawer.
 */
@Composable
private fun ExpressiveChannelCard(
    channel: TelegramChannel,
    losslessOnly: Boolean,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isSynced by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(false) }
    var previewTracks by remember { mutableStateOf<List<TelegramTrack>>(emptyList()) }
    var loadingPreview by remember { mutableStateOf(false) }

    fun syncChannel() {
        if (isSyncing) return
        isSyncing = true
        coroutineScope.launch {
            val playlistId = withContext(Dispatchers.IO) {
                runCatching {
                    TelegramChannelSync.ensurePlaylist(context, channel.chatId, channel.title)
                }.getOrNull()
            }

            if (playlistId != null) {
                withContext(Dispatchers.IO) {
                    TelegramChannelSync.syncAsync(context, channel.chatId, channel.title, losslessOnly)
                }
                isSynced = true
                isSyncing = false
                SnackbarController.showMessage("\"${channel.title}\" synced! Indexing in background...")
            } else {
                isSyncing = false
                SnackbarController.showMessage("Could not create playlist for channel")
            }
        }
    }

    fun loadPreview() {
        if (loadingPreview) return
        loadingPreview = true
        coroutineScope.launch {
            val page = withContext(Dispatchers.IO) {
                runCatching {
                    TelegramClient.fetchAudioPage(
                        chatId = channel.chatId,
                        fromMessageId = 0L,
                        limit = 20,
                        filter = TelegramMessageFilter.AUDIO,
                    )
                }.getOrNull()
            }

            previewTracks = page?.tracks?.let { list ->
                if (losslessOnly) list.filter { it.isLossless } else list
            } ?: emptyList()
            loadingPreview = false
        }
    }

    val syncCornerRadius by animateDpAsState(
        targetValue = if (isSynced) 20.dp else 12.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "SyncCornerMorph",
    )

    val chevronRotationState = animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "ChevronRotation",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ── Channel Header ────────────────────────────────────────────────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TelegramChatAvatar(
                    photoMinithumbnail = channel.photoMinithumbnail,
                    photoChatId = channel.chatId,
                    fallbackTitle = channel.title,
                    size = 56.dp,
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Text(
                                text = if (channel.isBroadcastChannel) "Channel" else "Group",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }

                        if (channel.memberCount > 0) {
                            val locale = ConfigurationCompat.getLocales(LocalConfiguration.current).get(0) ?: Locale.US
                            Text(
                                text = String.format(locale, "%,d members", channel.memberCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }

                    if (!channel.username.isNullOrEmpty()) {
                        Text(
                            text = "@${channel.username}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TelegramBlue,
                            maxLines = 1,
                        )
                    }
                }
            }

            // ── Connected Action Controls (Material 3 Expressive) ──────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Primary Sync Button
                Button(
                    onClick = ::syncChannel,
                    enabled = !isSyncing,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(44.dp),
                    shapes = ExpressiveButtonTokens.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSynced) LosslessGreen.copy(alpha = 0.2f) else TelegramBlue,
                        contentColor = if (isSynced) LosslessGreen else Color.White,
                    )) {
                    if (isSyncing) {
                        LoadingIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                        )
                    } else if (isSynced) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Synced to Library", fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync to Playlist", fontWeight = FontWeight.SemiBold)
                    }
                }

                // Secondary Audio Drawer Button
                FilledTonalButton(
                    onClick = {
                        val next = !isExpanded
                        isExpanded = next
                        if (next && previewTracks.isEmpty()) {
                            loadPreview()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shapes = ExpressiveButtonTokens.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )) {
                    Text("Audio", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotationState.value },
                    )
                }
            }

            // ── Expandable Audio Drawer ────────────────────────────────────────
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ) + fadeIn(),
                exit = shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ) + fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            loadingPreview -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LoadingIndicator(
                                        color = TelegramBlue,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }

                            previewTracks.isEmpty() -> {
                                Text(
                                    text = "No compatible audio tracks found in this channel.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }

                            else -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${previewTracks.size} Lossless Tracks",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = TelegramBlue,
                                    )

                                    TextButton(
                                        onClick = {
                                            val songs = previewTracks.map { it.toSongItem(channel.title) }
                                            AudioPlaybackService.currentInstance?.let { service ->
                                                service.setServicePlaylist(songs, 0)
                                                service.playSongAtIndex(0)
                                                SnackbarController.showMessage("Streaming playlist: ${channel.title}")
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        shapes = ExpressiveButtonTokens.shapes()) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play All", style = MaterialTheme.typography.labelMedium)
                                    }
                                }

                                previewTracks.forEach { track ->
                                    ExpressiveTrackRow(
                                        track = track,
                                        channelTitle = channel.title,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Expressive Audio Track Row with lossless bitrate pill and quick play trigger.
 */
@Composable
private fun ExpressiveTrackRow(
    track: TelegramTrack,
    channelTitle: String,
) {
    val context = LocalContext.current
    val sizeMb = if (track.sizeBytes > 0) String.format(Locale.US, "%.1f MB", track.sizeBytes / (1024.0 * 1024.0)) else ""

    var currentArtwork by remember(track) {
        mutableStateOf<Any?>(null)
    }

    LaunchedEffect(track) {
        val initial = withContext(Dispatchers.IO) {
            TelegramClient.getTrackArtworkModel(track)
        }
        if (initial != null) {
            currentArtwork = initial
        }
        if (track.thumbnailFileId > 0) {
            val hqUrl = withContext(Dispatchers.IO) {
                TelegramClient.downloadThumbnailFile(track.thumbnailFileId)
            }
            if (!hqUrl.isNullOrBlank()) {
                currentArtwork = hqUrl
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                val song = track.toSongItem(channelTitle)
                AudioPlaybackService.currentInstance?.let { service ->
                    service.setServicePlaylist(listOf(song), 0)
                    service.playSongAtIndex(0)
                    SnackbarController.showMessage("Streaming: ${song.title}")
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(46.dp),
                contentAlignment = Alignment.Center,
            ) {
                SpatialImage(
                    model = currentArtwork,
                    contentDescription = track.displayTitle,
                    size = ImageSemanticSize.ThumbnailSmall,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxSize(),
                    fallback = painterResource(R.drawable.ic_telegram),
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.35f),
                    modifier = Modifier.size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.lookupMetadata.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (track.isLossless) LosslessGreen.copy(alpha = 0.2f) else TelegramBlue.copy(alpha = 0.15f),
                    ) {
                        Text(
                            text = track.toFormatTag(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (track.isLossless) LosslessGreen else TelegramBlue,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }

                    if (sizeMb.isNotEmpty()) {
                        Text(
                            text = sizeMb,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (track.durationSeconds > 0) {
                val mins = track.durationSeconds / 60
                val secs = track.durationSeconds % 60
                Text(
                    text = "%d:%02d".format(mins, secs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
