@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class
)

package com.codetrio.spatialflow.ui.muzocloud

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.core.content.edit
import com.codetrio.spatialflow.ui.theme.observeKey
import java.text.BreakIterator
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Switch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codetrio.spatialflow.data.innertube.OnlineSong
import com.codetrio.spatialflow.data.innertube.SearchFilter
import com.codetrio.spatialflow.data.innertube.SearchItem
import com.codetrio.spatialflow.data.innertube.YouTubeMusic
import com.codetrio.spatialflow.data.muzocloud.MuzoChatMessage
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudSong
import com.codetrio.spatialflow.data.muzocloud.MuzoPresence
import com.codetrio.spatialflow.data.muzocloud.MuzoPublicUser
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.service.AudioPlaybackService
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.components.damageBoundary
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.settings.getSettingsSegmentedShape
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

data class SharedSongPayload(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationMs: Long = 0L
) {
    fun encode(): String {
        val cleanTitle = title.ifBlank { "Shared Track" }.take(120)
        val cleanArtist = artist.take(100)
        val thumb = thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val q: (String) -> String = { s -> URLEncoder.encode(s, "UTF-8") }
        return buildString {
            append("🎵 ")
            append(cleanTitle)
            if (cleanArtist.isNotBlank()) {
                append(" — ")
                append(cleanArtist)
            }
            append("\nmuzo:song?")
            append("k=").append(q("yt:$videoId"))
            append("&t=").append(q(cleanTitle))
            append("&a=").append(q(cleanArtist))
            append("&th=").append(q(thumb))
            append("&d=").append(durationMs.coerceAtLeast(0L))
            append("&v=0")
        }
    }

    companion object {
        private val muzoSongRegex = Regex("""muzo:song\?([^\s\)\]]+)""")
        private val tagRegex = Regex("""\[song:([A-Za-z0-9_-]{11})\|([^|\]]*)\|([^|\]]*)\|([^\]]*)]""")
        private val ytUrlRegex = Regex("""(?:music\.youtube\.com/watch\?v=|youtube\.com/watch\?v=|youtu\.be/)([A-Za-z0-9_-]{11})""")

        fun parse(text: String): SharedSongPayload? {
            if (!text.contains("muzo:song?") && !text.contains("[song:") && !text.contains("youtu")) {
                return null
            }
            val trimmed = text.trim()
            muzoSongRegex.find(trimmed)?.let { m ->
                val params = m.groupValues[1]
                    .split('&')
                    .mapNotNull { part ->
                        val idx = part.indexOf('=')
                        if (idx <= 0) null
                        else {
                            val key = runCatching { URLDecoder.decode(part.substring(0, idx), "UTF-8") }.getOrNull().orEmpty()
                            val value = runCatching { URLDecoder.decode(part.substring(idx + 1), "UTF-8") }.getOrNull().orEmpty()
                            key to value
                        }
                    }
                    .toMap()
                val rawKey = params["k"].orEmpty()
                val videoId = rawKey.removePrefix("yt:").trim()
                if (videoId.isNotBlank()) {
                    return SharedSongPayload(
                        videoId = videoId,
                        title = params["t"].orEmpty().ifBlank { "Shared Track" },
                        artist = params["a"].orEmpty().ifBlank { "YouTube Music" },
                        thumbnailUrl = params["th"]?.takeIf { it.isNotBlank() }
                            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                        durationMs = params["d"]?.toLongOrNull() ?: 0L
                    )
                }
            }
            tagRegex.find(trimmed)?.let { m ->
                return SharedSongPayload(
                    videoId = m.groupValues[1],
                    title = m.groupValues[2].ifBlank { "Shared Track" },
                    artist = m.groupValues[3].ifBlank { "YouTube Music" },
                    thumbnailUrl = m.groupValues[4].takeIf { it.isNotBlank() }
                        ?: "https://i.ytimg.com/vi/${m.groupValues[1]}/hqdefault.jpg"
                )
            }
            ytUrlRegex.find(trimmed)?.let { m ->
                val vid = m.groupValues[1]
                return SharedSongPayload(
                    videoId = vid,
                    title = "Shared Song",
                    artist = "YouTube Music",
                    thumbnailUrl = "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                )
            }
            return null
        }

        fun previewText(text: String): String =
            parse(text)?.let { "🎵 ${it.title} — ${it.artist}" } ?: text
    }
}

@Stable
private fun muzoPlaceholderKeep() = Unit

@Composable
fun MuzoChatThreadScreen(
    friend: MuzoPublicUser,
    myUserId: Long,
    messages: List<MuzoChatMessage>,
    hasMore: Boolean,
    isLoading: Boolean,
    isUploadingMedia: Boolean = false,
    presence: MuzoPresence?,
    isTyping: Boolean,
    seenUpTo: Long,
    replyingTo: MuzoChatMessage?,
    editingMessage: MuzoChatMessage?,
    recentSongs: List<MuzoCloudSong> = emptyList(),
    onBack: () -> Unit,
    onOpenFriendProfile: () -> Unit,
    onLoadOlder: () -> Unit,
    onInputChanged: (String) -> Unit,
    onSend: (String) -> Unit,
    onSendWithMedia: ((String, StagedChatMedia?, () -> Unit) -> Unit)? = null,
    onStartReply: (MuzoChatMessage) -> Unit,
    onClearReply: () -> Unit,
    onStartEdit: (MuzoChatMessage) -> Unit,
    onClearEdit: () -> Unit,
    onDeleteMessage: (MuzoChatMessage) -> Unit,
    onUnfriend: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) {
        var cur: android.content.Context? = context
        while (cur is android.content.ContextWrapper && cur !is ComponentActivity) {
            cur = cur.baseContext
        }
        cur as? ComponentActivity
    }
    val playerSharedVM: PlayerSharedViewModel? = if (activity != null) {
        viewModel(viewModelStoreOwner = activity)
    } else null
    val isMiniPlayerVisible = playerSharedVM?.isMiniPlayerVisible?.collectAsStateWithLifecycle()?.value ?: false
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val replyThresholdPx = remember(density) { with(density) { 56.dp.toPx() } }
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val miniPlayerBottomClearance by animateDpAsState(
        targetValue = if (isMiniPlayerVisible && !isImeVisible) (88.dp - navBarBottomDp).coerceAtLeast(0.dp) else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "miniPlayerComposerClearance"
    )

    var draft by remember(friend.id) { mutableStateOf("") }
    var stagedMedia by remember(friend.id) { mutableStateOf<StagedChatMedia?>(null) }
    var lightboxMedia by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var showSongPicker by remember { mutableStateOf(false) }
    val receiveContentModifier = rememberChatContentReceiverModifier { incoming ->
        stagedMedia = incoming
    }

    LaunchedEffect(editingMessage?.id) {
        if (editingMessage != null) {
            draft = editingMessage.text
        }
    }

    val listState = rememberLazyListState()
    val currentHasMore by rememberUpdatedState(hasMore)
    val currentIsLoading by rememberUpdatedState(isLoading)
    val currentOnLoadOlder by rememberUpdatedState(onLoadOlder)
    var lastScrolledNewestId by remember(friend.id) { mutableStateOf<String?>(null) }

    val newestMessageId = messages.lastOrNull()?.id
    LaunchedEffect(newestMessageId, isTyping, friend.id) {
        if (messages.isEmpty()) return@LaunchedEffect
        val isInitialLoad = lastScrolledNewestId == null
        val isNewMessage = newestMessageId != null && newestMessageId != lastScrolledNewestId
        val layoutInfo = listState.layoutInfo
        val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        val nearBottom = layoutInfo.totalItemsCount == 0 || lastVisible >= layoutInfo.totalItemsCount - 4
        if (isInitialLoad || (isNewMessage && nearBottom)) {
            if (isInitialLoad) {
                listState.scrollToItem((messages.size - 1).coerceAtLeast(0))
            } else {
                listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
            }
        } else if (isTyping && nearBottom) {
            listState.animateScrollToItem(layoutInfo.totalItemsCount.dec().coerceAtLeast(0))
        }
        lastScrolledNewestId = newestMessageId
    }

    LaunchedEffect(listState, friend.id) {
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.totalItemsCount > 0 && listState.firstVisibleItemIndex <= 2
        }
            .distinctUntilChanged()
            .collect { nearTop ->
                if (nearTop && currentHasMore && !currentIsLoading) {
                    currentOnLoadOlder()
                }
            }
    }

    val lastOwnId = remember(messages, myUserId) {
        messages.lastOrNull { it.from == myUserId && !it.deleted }?.id
    }

    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val bigEmojiEnabled by prefs.observeKey("chat_big_emoji", true)
    val showTimestamps by prefs.observeKey("chat_show_timestamps", true)
    val showSeenIndicator by prefs.observeKey("chat_show_seen", true)
    val chatWallpaper by prefs.observeKey(MuzoChatPrefs.KEY_WALLPAPER, MuzoChatPrefs.WALLPAPER_DEFAULT)
    var isMuted by remember(prefs, friend.id) {
        mutableStateOf(friend.id in MuzoChatPrefs.readMutedFriends(prefs))
    }
    var isSearchMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchCursor by remember { mutableIntStateOf(0) }
    val searchMatches = remember(messages, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) emptyList()
        else messages.mapIndexedNotNull { idx, msg ->
            if (!msg.deleted && msg.text.lowercase(Locale.ROOT).contains(q)) idx else null
        }
    }
    LaunchedEffect(searchMatches.size) {
        if (searchMatches.isNotEmpty()) {
            activeMatchCursor = searchMatches.lastIndex
            listState.animateScrollToItem(searchMatches[activeMatchCursor])
        } else {
            activeMatchCursor = 0
        }
    }
    val showScrollToBottom by remember {
        androidx.compose.runtime.derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 4 && lastVisible < total - 2
        }
    }
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    var showChatSettingsSheet by remember { mutableStateOf(false) }
    var showRemoveFriendConfirm by remember { mutableStateOf(false) }

    if (showChatSettingsSheet) {
        MuzoChatSettingsSheet(
            friend = friend,
            hasMore = hasMore,
            isMuted = isMuted,
            chatWallpaper = chatWallpaper,
            bigEmojiEnabled = bigEmojiEnabled,
            showTimestamps = showTimestamps,
            showSeenIndicator = showSeenIndicator,
            onToggleBigEmoji = { prefs.edit { putBoolean("chat_big_emoji", it) } },
            onToggleTimestamps = { prefs.edit { putBoolean("chat_show_timestamps", it) } },
            onToggleSeen = { prefs.edit { putBoolean("chat_show_seen", it) } },
            onSelectWallpaper = { MuzoChatPrefs.setWallpaper(prefs, it) },
            onToggleMute = {
                val next = !isMuted
                isMuted = next
                MuzoChatPrefs.setMuted(prefs, listOf(friend.id), next)
                SnackbarController.showMessage(if (next) "Notifications muted" else "Notifications unmuted")
            },
            onSearchInChat = {
                showChatSettingsSheet = false
                isSearchMode = true
            },
            onGoToBeginning = {
                showChatSettingsSheet = false
                if (messages.isNotEmpty()) {
                    scope.launch { listState.animateScrollToItem(0) }
                }
            },
            onViewProfile = {
                showChatSettingsSheet = false
                onOpenFriendProfile()
            },
            onShareSong = {
                showChatSettingsSheet = false
                showSongPicker = true
            },
            onCopyUsername = {
                showChatSettingsSheet = false
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Username", "@${friend.username}"))
                SnackbarController.showMessage("Copied @${friend.username}")
            },
            onLoadOlder = {
                showChatSettingsSheet = false
                onLoadOlder()
            },
            onRemoveFriend = if (onUnfriend != null) {
                {
                    showChatSettingsSheet = false
                    showRemoveFriendConfirm = true
                }
            } else null,
            onDismiss = { showChatSettingsSheet = false }
        )
    }

    if (showRemoveFriendConfirm && onUnfriend != null) {
        AlertDialog(
            onDismissRequest = { showRemoveFriendConfirm = false },
            title = { Text("Remove Friend?") },
            text = { Text("Remove ${friend.displayTitle} (@${friend.username}) from your friends?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showRemoveFriendConfirm = false
                        onUnfriend()
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveFriendConfirm = false }, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
            }
        )
    }

    if (lightboxMedia != null) {
        ChatMediaLightboxDialog(
            mediaUrl = lightboxMedia!!.first,
            mediaType = lightboxMedia!!.second,
            onDismiss = { lightboxMedia = null }
        )
    }

    if (showSongPicker) {
        MuzoShareSongSheet(
            recentSongs = recentSongs,
            onDismiss = { showSongPicker = false },
            onSelectSong = { payload ->
                showSongPicker = false
                onSend(payload.encode())
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            if (isSearchMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    navigationIcon = {
                        IconButton(onClick = {
                            isSearchMode = false
                            searchQuery = ""
                        },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close search")
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search in chat...",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    inner()
                                }
                            )
                            if (searchQuery.isNotEmpty()) {
                                Text(
                                    text = if (searchMatches.isEmpty()) "0" else "${activeMatchCursor + 1}/${searchMatches.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            enabled = searchMatches.isNotEmpty(),
                            onClick = {
                                if (searchMatches.isNotEmpty()) {
                                    activeMatchCursor = (activeMatchCursor - 1 + searchMatches.size) % searchMatches.size
                                    scope.launch { listState.animateScrollToItem(searchMatches[activeMatchCursor]) }
                                }
                            },
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(
                            enabled = searchMatches.isNotEmpty(),
                            onClick = {
                                if (searchMatches.isNotEmpty()) {
                                    activeMatchCursor = (activeMatchCursor + 1) % searchMatches.size
                                    scope.launch { listState.animateScrollToItem(searchMatches[activeMatchCursor]) }
                                }
                            },
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                        }
                    }
                )
            } else {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenFriendProfile)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            val avatarUrl = friend.bestAvatar
                            if (!avatarUrl.isNullOrBlank()) {
                                SpatialImage(
                                    model = avatarUrl,
                                    contentDescription = friend.displayTitle,
                                    size = ImageSemanticSize.AvatarSmall,
                                    shape = CircleShape,
                                    innerBorder = null,
                                    showShimmer = false,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(40.dp)
                                )
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = if (presence?.online == true) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = friend.displayTitle.firstOrNull()?.uppercase() ?: "F",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (presence?.online == true) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                            if (presence?.nowPlaying != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .border(1.5.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = "Listening",
                                            tint = MaterialTheme.colorScheme.onTertiary,
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = if (presence?.online == true) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                                    modifier = Modifier
                                        .size(12.dp)
                                        .border(1.5.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                                ) {}
                            }
                        }
                        Column {
                            Text(
                                text = friend.displayTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexTitle),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = when {
                                isTyping -> "Typing..."
                                presence?.nowPlaying != null -> "♪ ${presence.nowPlaying.title}"
                                presence?.online == true -> "Active now • Tap for profile"
                                else -> "@${friend.username} • Tap for profile"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                color = when {
                                    isTyping -> MaterialTheme.colorScheme.primary
                                    presence?.nowPlaying != null -> MaterialTheme.colorScheme.tertiary
                                    presence?.online == true -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showChatSettingsSheet = true }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Chat settings")
                    }
                }
            )
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(bottom = miniPlayerBottomClearance)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val bannerMsg = editingMessage ?: replyingTo
                    AnimatedVisibility(
                        visible = bannerMsg != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        if (bannerMsg != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(2.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(28.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (editingMessage != null) "Editing message" else "Replying",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = ChatMediaHelper.collapseReplyPreview(
                                                text = bannerMsg.text,
                                                mediaUrl = bannerMsg.mediaUrl,
                                                mediaType = bannerMsg.mediaType
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (editingMessage != null) {
                                                onClearEdit()
                                                draft = ""
                                            } else {
                                                onClearReply()
                                            }
                                        },
                                        modifier = Modifier.size(30.dp),
                                        shapes = ExpressiveButtonTokens.iconShapes()
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = stagedMedia != null && editingMessage == null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        stagedMedia?.let { media ->
                            ChatStagedMediaBar(
                                stagedMedia = media,
                                isUploading = isUploadingMedia,
                                onRemove = { stagedMedia = null }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onSendWithMedia != null && editingMessage == null) {
                            ChatMediaAttachButton(
                                enabled = !isUploadingMedia,
                                onMediaPicked = { stagedMedia = it }
                            )
                        }

                        FilledTonalIconButton(
                            onClick = { showSongPicker = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            ),
                            modifier = Modifier.size(48.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = "Share a song")
                        }

                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (draft.isEmpty()) {
                                    Text(
                                        text = "Message ${friend.displayTitle}...",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = draft,
                                    onValueChange = {
                                        draft = it
                                        onInputChanged(it)
                                    },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = GoogleSansFlexBody,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    maxLines = 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (onSendWithMedia != null) receiveContentModifier else Modifier)
                                )
                            }
                        }

                        FilledIconButton(
                            onClick = {
                                val toSend = draft.trim()
                                val pendingMedia = stagedMedia
                                if (pendingMedia != null && onSendWithMedia != null && editingMessage == null) {
                                    onSendWithMedia(toSend, pendingMedia) {
                                        draft = ""
                                        stagedMedia = null
                                    }
                                } else if (toSend.isNotEmpty()) {
                                    draft = ""
                                    onSend(toSend)
                                }
                            },
                            enabled = (draft.isNotBlank() || (stagedMedia != null && editingMessage == null)) && !isUploadingMedia,
                            modifier = Modifier.size(48.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            if (isUploadingMedia) {
                                LoadingIndicator(modifier = Modifier.size(20.dp))
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                            }
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        val wallpaperModifier = when (chatWallpaper) {
            MuzoChatPrefs.WALLPAPER_AMOLED -> Modifier.background(Color.Black)
            MuzoChatPrefs.WALLPAPER_TINT -> Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f))
            MuzoChatPrefs.WALLPAPER_GRADIENT -> Modifier.background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.22f)
                    )
                )
            )
            else -> Modifier
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .then(wallpaperModifier)
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (hasMore) {
                item(key = "load_older", contentType = "load_older") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = onLoadOlder, enabled = !isLoading, shapes = ExpressiveButtonTokens.shapes()) {
                            Text(if (isLoading) "Loading..." else "Load older messages")
                        }
                    }
                }
            }

            if (messages.isEmpty() && !isLoading) {
                item(key = "empty_chat", contentType = "empty_chat") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Text(
                                text = "Say hi or share a track with ${friend.displayTitle}!",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = messages,
                key = { _, msg -> msg.id },
                contentType = { _, msg -> if (msg.deleted) "deleted" else "message" }
            ) { index, msg ->
                val isMine = msg.from == myUserId
                val prevSameSender = index > 0 && messages[index - 1].from == msg.from
                val nextSameSender = index < messages.lastIndex && messages[index + 1].from == msg.from
                val showSeen = showSeenIndicator && isMine && msg.id == lastOwnId && seenUpTo >= msg.sentAt
                val timeText = remember(msg.sentAt, showTimestamps) {
                    if (showTimestamps && msg.sentAt > 0L) timeFormatter.format(Date(msg.sentAt)) else ""
                }

                if (!prevSameSender && index > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                }

                MuzoExpressiveChatBubble(
                    message = msg,
                    isMine = isMine,
                    prevSameSender = prevSameSender,
                    nextSameSender = nextSameSender,
                    timeText = timeText,
                    showSeen = showSeen,
                    bigEmojiEnabled = bigEmojiEnabled,
                    replyThresholdPx = replyThresholdPx,
                    haptic = haptic,
                    onReply = { onStartReply(msg) },
                    onEdit = { onStartEdit(msg) },
                    onDelete = {
                        onDeleteMessage(msg)
                        SnackbarController.showMessage("Message deleted")
                    },
                    onOpenMedia = { url, type -> lightboxMedia = url to type },
                    onPlaySong = { songPayload ->
                        val vm = playerSharedVM
                        if (vm != null) {
                            val songItem = SongItem.createOnlineSong(
                                videoId = songPayload.videoId,
                                title = songPayload.title,
                                artist = songPayload.artist,
                                streamUrl = "innertube://${songPayload.videoId}",
                                durationMs = songPayload.durationMs,
                                thumbnailUrl = songPayload.thumbnailUrl
                            )
                            vm.setSongList(listOf(songItem))
                            vm.playSongAtIndex(0)
                            SnackbarController.showMessage("Playing ${songPayload.title}")
                        } else {
                            SnackbarController.showMessage("Player unavailable right now")
                        }
                    }
                )
            }

            if (isTyping) {
                item(key = "typing_indicator", contentType = "typing_indicator") {
                    Spacer(modifier = Modifier.height(8.dp))
                    MuzoTypingDotsBubble()
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showScrollToBottom,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            SmallFloatingActionButton(
                onClick = {
                    val lastIdx = listState.layoutInfo.totalItemsCount - 1
                    if (lastIdx >= 0) {
                        scope.launch { listState.animateScrollToItem(lastIdx) }
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Scroll to bottom")
            }
        }
        }
    }
}

private val emojiBreakIterator = ThreadLocal.withInitial { BreakIterator.getCharacterInstance() }

internal fun countEmojiOnly(text: String): Int {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.length > 24) return 0
    val it = emojiBreakIterator.get() ?: BreakIterator.getCharacterInstance()
    it.setText(trimmed)
    var start = it.first()
    var end = it.next()
    var count = 0
    while (end != BreakIterator.DONE) {
        val grapheme = trimmed.substring(start, end)
        if (grapheme.isNotBlank()) {
            val hasEmojiChar = grapheme.codePoints().anyMatch { cp ->
                cp in 0x1F000..0x1FAFF ||
                    cp in 0x2600..0x27BF ||
                    cp in 0x2300..0x23FF ||
                    cp == 0x2764 || cp == 0x2665 || cp == 0x2B50
            }
            val hasAlphaNum = grapheme.codePoints().anyMatch { cp ->
                Character.isLetterOrDigit(cp)
            }
            if (!hasEmojiChar || hasAlphaNum) return 0
            count++
            if (count > 3) return 0
        }
        start = end
        end = it.next()
    }
    return count
}

@Composable
private fun MuzoTypingDotsBubble() {
    val infiniteTransition = rememberInfiniteTransition(label = "typingDots")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "typingPhase"
    )
    Surface(
        shape = RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = 6.dp,
            bottomEnd = 20.dp
        ),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.damageBoundary()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { i ->
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer {
                            val angle = (phase * 2f * kotlin.math.PI + i * 0.9f).toFloat()
                            val wave = ((kotlin.math.sin(angle) + 1f) * 0.5f)
                            translationY = -wave * 5.dp.toPx()
                            alpha = 0.35f + wave * 0.65f
                            val scale = 0.85f + wave * 0.25f
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
    }
}

@Composable
private fun MuzoChatSettingsSheet(
    friend: MuzoPublicUser,
    hasMore: Boolean,
    isMuted: Boolean,
    chatWallpaper: String,
    bigEmojiEnabled: Boolean,
    showTimestamps: Boolean,
    showSeenIndicator: Boolean,
    onToggleBigEmoji: (Boolean) -> Unit,
    onToggleTimestamps: (Boolean) -> Unit,
    onToggleSeen: (Boolean) -> Unit,
    onSelectWallpaper: (String) -> Unit,
    onToggleMute: () -> Unit,
    onSearchInChat: () -> Unit,
    onGoToBeginning: () -> Unit,
    onViewProfile: () -> Unit,
    onShareSong: () -> Unit,
    onCopyUsername: () -> Unit,
    onLoadOlder: () -> Unit,
    onRemoveFriend: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = "Chat Settings",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexTitle),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
            )

            // Quick Actions — compact 4-tile connected row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val quickActions = listOf(
                    Triple(Icons.Rounded.Search, "Search", onSearchInChat),
                    Triple(
                        if (isMuted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                        if (isMuted) "Unmute" else "Mute",
                        onToggleMute
                    ),
                    Triple(Icons.Rounded.VerticalAlignTop, "Top", onGoToBeginning),
                    Triple(Icons.Rounded.MusicNote, "Share", onShareSong)
                )
                quickActions.forEachIndexed { idx, (icon, label, action) ->
                    val shape = when (idx) {
                        0 -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                        quickActions.lastIndex -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp)
                        else -> RoundedCornerShape(6.dp)
                    }
                    Surface(
                        shape = shape,
                        color = if (idx == 1 && isMuted) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .clickable(onClick = action)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (idx == 1 && isMuted) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (idx == 1 && isMuted) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Wallpaper — compact connected pill selector
            Text(
                text = "Wallpaper",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val options = MuzoChatPrefs.wallpaperOptions
                options.forEachIndexed { idx, (key, label) ->
                    val selected = chatWallpaper == key
                    val shape = when (idx) {
                        0 -> RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 5.dp, bottomEnd = 5.dp)
                        options.lastIndex -> RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 14.dp, bottomEnd = 14.dp)
                        else -> RoundedCornerShape(5.dp)
                    }
                    Surface(
                        shape = shape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .clickable { onSelectWallpaper(key) }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                text = if (key == MuzoChatPrefs.WALLPAPER_TINT) "Tint" else label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Display — compact segmented connected list
            Text(
                text = "Display",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )
            val toggleItems = listOf(
                Triple("Big Emojis", bigEmojiEnabled, onToggleBigEmoji),
                Triple("Show Timestamps", showTimestamps, onToggleTimestamps),
                Triple("Seen Indicator", showSeenIndicator, onToggleSeen)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                toggleItems.forEachIndexed { idx, (label, checked, onChange) ->
                    Surface(
                        shape = getSettingsSegmentedShape(idx, toggleItems.size),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChange(!checked) }
                                .padding(horizontal = 14.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Switch(
                                checked = checked,
                                onCheckedChange = onChange,
                                modifier = Modifier.scale(0.82f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Actions — compact segmented connected list
            data class SheetAction(
                val icon: ImageVector,
                val label: String,
                val isDestructive: Boolean = false,
                val onClick: () -> Unit
            )
            val actionItems = buildList {
                add(SheetAction(Icons.Rounded.Person, "View Profile", onClick = onViewProfile))
                add(SheetAction(Icons.Rounded.ContentCopy, "Copy @${friend.username}", onClick = onCopyUsername))
                if (hasMore) {
                    add(SheetAction(Icons.Rounded.History, "Load Older Messages", onClick = onLoadOlder))
                }
                if (onRemoveFriend != null) {
                    add(SheetAction(Icons.Rounded.PersonRemove, "Remove Friend", isDestructive = true, onClick = onRemoveFriend))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                actionItems.forEachIndexed { idx, item ->
                    val tint = if (item.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    Surface(
                        shape = getSettingsSegmentedShape(idx, actionItems.size),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = item.onClick)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MuzoExpressiveChatBubble(
    message: MuzoChatMessage,
    isMine: Boolean,
    prevSameSender: Boolean,
    nextSameSender: Boolean,
    timeText: String,
    showSeen: Boolean,
    bigEmojiEnabled: Boolean,
    replyThresholdPx: Float,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenMedia: (String, String?) -> Unit = { _, _ -> },
    onPlaySong: (SharedSongPayload) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val swipeOffset = remember { Animatable(0f) }
    var triggeredReplyHaptic by remember { mutableStateOf(false) }

    val bubbleShape = remember(isMine, prevSameSender, nextSameSender) {
        RoundedCornerShape(
            topStart = if (!isMine && prevSameSender) 6.dp else 20.dp,
            topEnd = if (isMine && prevSameSender) 6.dp else 20.dp,
            bottomStart = if (!isMine && nextSameSender) 6.dp else if (!isMine) 6.dp else 20.dp,
            bottomEnd = if (isMine && nextSameSender) 6.dp else if (isMine) 6.dp else 20.dp
        )
    }

    val hasMedia = !message.deleted && !message.mediaUrl.isNullOrBlank()
    val songPayload = remember(message.text, message.deleted) {
        if (message.deleted || message.text.isBlank()) null else SharedSongPayload.parse(message.text)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!message.deleted) {
                    Modifier.draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                // Own messages swipe LEFT only; friend messages swipe RIGHT only
                                val minOffset = if (isMine) -replyThresholdPx * 1.25f else 0f
                                val maxOffset = if (isMine) 0f else replyThresholdPx * 1.25f
                                val next = (swipeOffset.value + delta).coerceIn(minOffset, maxOffset)
                                swipeOffset.snapTo(next)
                                val reached = abs(next) >= replyThresholdPx
                                if (reached && !triggeredReplyHaptic) {
                                    triggeredReplyHaptic = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else if (!reached) {
                                    triggeredReplyHaptic = false
                                }
                            }
                        },
                        onDragStopped = {
                            val shouldReply = abs(swipeOffset.value) >= replyThresholdPx
                            triggeredReplyHaptic = false
                            scope.launch {
                                swipeOffset.animateTo(
                                    0f,
                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                                )
                            }
                            if (shouldReply) onReply()
                        }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        if (!message.deleted) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .align(if (isMine) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 8.dp)
                    .size(32.dp)
                    .graphicsLayer {
                        val progress = (abs(swipeOffset.value) / replyThresholdPx).coerceIn(0f, 1f)
                        alpha = if (progress > 0.05f) progress else 0f
                        val replyScale = 0.6f + 0.4f * progress
                        scaleX = replyScale
                        scaleY = replyScale
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(swipeOffset.value.roundToInt(), 0) },
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            val emojiCount = remember(message.text, message.deleted, message.replyTo, songPayload, hasMedia, bigEmojiEnabled) {
                if (bigEmojiEnabled && !message.deleted && !hasMedia && message.replyTo == null && songPayload == null) {
                    countEmojiOnly(message.text)
                } else 0
            }
            val isBigEmoji = emojiCount > 0

            Box {
                if (isBigEmoji) {
                    val emojiSize = when (emojiCount) {
                        1 -> 52.sp
                        2 -> 40.sp
                        else -> 32.sp
                    }
                    Text(
                        text = message.text.trim(),
                        fontSize = emojiSize,
                        lineHeight = emojiSize * 1.15f,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = { menuExpanded = true },
                                onLongClick = { menuExpanded = true }
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                } else {
                Surface(
                    shape = bubbleShape,
                    color = when {
                        message.deleted -> MaterialTheme.colorScheme.surfaceContainerLow
                        isMine -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .widthIn(max = 296.dp)
                        .combinedClickable(
                            enabled = !message.deleted,
                            onClick = {
                                val mediaUrl = message.mediaUrl
                                if (songPayload != null) onPlaySong(songPayload)
                                else if (hasMedia && !mediaUrl.isNullOrBlank()) onOpenMedia(mediaUrl, message.mediaType)
                                else menuExpanded = true
                            },
                            onLongClick = { menuExpanded = true }
                        )
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        val reply = message.replyTo
                        if (reply != null && !message.deleted) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(2.dp),
                                        color = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(18.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (reply.deleted) "Original message deleted" else ChatMediaHelper.collapseReplyPreview(
                                            text = reply.text,
                                            mediaUrl = reply.mediaUrl,
                                            mediaType = reply.mediaType
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (message.deleted) {
                            Text(
                                text = "Message deleted",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = GoogleSansFlexBody,
                                    fontStyle = FontStyle.Italic
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val mediaUrl = message.mediaUrl
                            if (hasMedia && !mediaUrl.isNullOrBlank()) {
                                ChatMediaBubbleContent(
                                    mediaUrl = mediaUrl,
                                    mediaType = message.mediaType,
                                    ephemeralOnly = false,
                                    onClick = { onOpenMedia(mediaUrl, message.mediaType) },
                                    modifier = Modifier.padding(bottom = if (message.text.isNotBlank() || songPayload != null) 6.dp else 0.dp)
                                )
                            }
                            if (songPayload != null) {
                                ChatSongCardContent(
                                    songPayload = songPayload,
                                    isMine = isMine
                                )
                            } else if (message.text.isNotBlank()) {
                                Text(
                                    text = message.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                                    color = if (isMine) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Reply") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onReply()
                        }
                    )
                    if (isMine && songPayload == null && (!hasMedia || message.text.isNotBlank())) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                    }
                    if (isMine) {
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            val metaParts = buildList {
                if (timeText.isNotEmpty()) add(timeText)
                if (message.editedAt != null && !message.deleted) add("edited")
                if (showSeen) add("Seen")
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" • "),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.padding(top = 3.dp, start = 6.dp, end = 6.dp)
                )
            }
        }
    }
}

@Composable
internal fun MuzoShareSongSheet(
    recentSongs: List<MuzoCloudSong>,
    title: String = "Share a Song",
    onDismiss: () -> Unit,
    onSelectSong: (SharedSongPayload) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    val nowPlayingSong = remember { AudioPlaybackService.currentInstance?.currentSong }

    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length < 2) {
            searchResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(300L)
        YouTubeMusic.search(clean, SearchFilter.SONGS)
            .onSuccess { res ->
                searchResults = res.items.filterIsInstance<SearchItem.Song>().map { it.song }.take(15)
            }
        isSearching = false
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
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = GoogleSansFlexTitle),
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search any song on YouTube Music") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (isSearching) {
                Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                }
            }

            val recentSongsLimited = remember(recentSongs) { recentSongs.take(12) }
            LazyColumn(
                modifier = Modifier.height(280.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val vid = nowPlayingSong?.videoId?.takeIf { it.length == 11 }
                if (query.isBlank() && nowPlayingSong != null && vid != null) {
                    item(key = "now_playing", contentType = "now_playing_song") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onSelectSong(
                                        SharedSongPayload(
                                            videoId = vid,
                                            title = nowPlayingSong.title,
                                            artist = nowPlayingSong.artist,
                                            thumbnailUrl = nowPlayingSong.thumbnailUrl,
                                            durationMs = nowPlayingSong.duration
                                        )
                                    )
                                }
                        ) {
                            ListItem(
                                leadingContent = {
                                    SpatialImage(
                                        model = nowPlayingSong.thumbnailUrl,
                                        contentDescription = null,
                                        size = ImageSemanticSize.ThumbnailSmall,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.size(44.dp)
                                    )
                                },
                                overlineContent = {
                                    Text("NOW PLAYING", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                },
                                headlineContent = {
                                    Text(nowPlayingSong.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text(nowPlayingSong.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                }

                if (searchResults.isNotEmpty()) {
                    itemsIndexed(
                        items = searchResults,
                        key = { idx, s -> "sr_${idx}_${s.videoId}" },
                        contentType = { _, _ -> "search_song_row" }
                    ) { _, s ->
                        ListItem(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectSong(
                                        SharedSongPayload(
                                            videoId = s.videoId,
                                            title = s.title,
                                            artist = s.artist,
                                            thumbnailUrl = s.thumbnailUrl,
                                            durationMs = s.durationMs
                                        )
                                    )
                                },
                            leadingContent = {
                                SpatialImage(
                                    model = s.thumbnailUrl,
                                    contentDescription = null,
                                    size = ImageSemanticSize.ThumbnailSmall,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(44.dp)
                                )
                            },
                            headlineContent = {
                                Text(s.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                } else if (query.isBlank() && recentSongsLimited.isNotEmpty()) {
                    itemsIndexed(
                        items = recentSongsLimited,
                        key = { idx, s -> "rec_${idx}_${s.videoId}" },
                        contentType = { _, _ -> "recent_song_row" }
                    ) { _, s ->
                        if (s.videoId.length == 11) {
                            ListItem(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onSelectSong(
                                            SharedSongPayload(
                                                videoId = s.videoId,
                                                title = s.title,
                                                artist = s.channelName ?: "Artist",
                                                thumbnailUrl = s.thumbnail,
                                                durationMs = (s.duration ?: 0) * 1000L
                                            )
                                        )
                                    },
                                leadingContent = {
                                    SpatialImage(
                                        model = s.thumbnail,
                                        contentDescription = null,
                                        size = ImageSemanticSize.ThumbnailSmall,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.size(44.dp)
                                    )
                                },
                                headlineContent = {
                                    Text(s.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text(s.channelName ?: "Artist", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
