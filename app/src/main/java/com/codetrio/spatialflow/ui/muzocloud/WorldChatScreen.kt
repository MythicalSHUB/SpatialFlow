@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class
)

package com.codetrio.spatialflow.ui.muzocloud

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudSong
import com.codetrio.spatialflow.data.muzocloud.MuzoWorldChatMessage
import com.codetrio.spatialflow.data.muzocloud.WorldChatMemoryInfo
import com.codetrio.spatialflow.data.muzocloud.WsConnectionState
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import com.codetrio.spatialflow.ui.components.damageBoundary
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.ui.theme.SpatialShapes
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val worldChatTimeFormatter = ThreadLocal.withInitial {
    SimpleDateFormat("h:mm a", Locale.getDefault())
}

private class ActiveLightboxMedia(val url: String, val mediaType: String?)
private class PressedWorldMessage(val message: MuzoWorldChatMessage, val anchorBounds: Rect?)
private class BubbleCoordsRef(var coords: LayoutCoordinates? = null)

@Composable
internal fun WorldChatHost(
    viewModel: MuzoCloudViewModel
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val messages by viewModel.worldChatMessages.collectAsStateWithLifecycle()
    val memoryInfo by viewModel.worldChatMeta.collectAsStateWithLifecycle()
    val replyingTo by viewModel.worldChatReplyingTo.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingWorldChat.collectAsStateWithLifecycle()
    val isUploading by viewModel.isUploadingChatMedia.collectAsStateWithLifecycle()
    val cooldownUntilMs by viewModel.worldChatCooldownUntilMs.collectAsStateWithLifecycle()
    val noticeBanner by viewModel.worldChatNoticeBanner.collectAsStateWithLifecycle()
    val wsState by viewModel.wsConnectionState.collectAsStateWithLifecycle()
    val userData by viewModel.userData.collectAsStateWithLifecycle()

    val recentSongs = remember(userData) {
        (userData?.favorites.orEmpty() + userData?.history.orEmpty()).distinctBy { it.videoId }
    }

    WorldChatScreen(
        myUserId = currentUser?.id ?: 0L,
        messages = messages,
        memoryInfo = memoryInfo,
        wsState = wsState,
        isLoading = isLoading,
        isUploading = isUploading,
        cooldownUntilMs = cooldownUntilMs,
        noticeBanner = noticeBanner,
        replyingTo = replyingTo,
        recentSongs = recentSongs,
        onBack = { viewModel.closeWorldChat() },
        onRefresh = { viewModel.refreshWorldChat { SnackbarController.showMessage(it) } },
        onDismissNotice = { viewModel.dismissWorldChatNotice() },
        onOpenProfile = { usernameOrId -> viewModel.loadPublicProfile(usernameOrId) },
        onStartReply = { viewModel.startWorldChatReply(it) },
        onClearReply = { viewModel.clearWorldChatReply() },
        onSend = { text, staged, onSent ->
            viewModel.sendWorldChat(
                rawText = text,
                stagedMedia = staged,
                onSent = onSent,
                onError = { SnackbarController.showMessage(it) }
            )
        },
        onToggleReaction = { messageId, emoji ->
            viewModel.toggleWorldChatReaction(messageId, emoji) { SnackbarController.showMessage(it) }
        }
    )
}

@Composable
private fun WorldChatScreen(
    myUserId: Long,
    messages: List<MuzoWorldChatMessage>,
    memoryInfo: WorldChatMemoryInfo?,
    wsState: WsConnectionState,
    isLoading: Boolean,
    isUploading: Boolean,
    cooldownUntilMs: Long,
    noticeBanner: String?,
    replyingTo: MuzoWorldChatMessage?,
    recentSongs: List<MuzoCloudSong>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onDismissNotice: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onStartReply: (MuzoWorldChatMessage) -> Unit,
    onClearReply: () -> Unit,
    onSend: (String, StagedChatMedia?, () -> Unit) -> Unit,
    onToggleReaction: (String, String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val replyThresholdPx = remember(density) { with(density) { 56.dp.toPx() } }

    val activity = remember(context) {
        var cur: Context? = context
        while (cur is android.content.ContextWrapper && cur !is ComponentActivity) {
            cur = cur.baseContext
        }
        cur as? ComponentActivity
    }
    val playerSharedVM: PlayerSharedViewModel? = if (activity != null) {
        viewModel(viewModelStoreOwner = activity)
    } else null
    val isMiniPlayerVisible = playerSharedVM?.isMiniPlayerVisible?.collectAsStateWithLifecycle()?.value ?: false
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val miniPlayerBottomClearance by animateDpAsState(
        targetValue = if (isMiniPlayerVisible && !isImeVisible) (88.dp - navBarBottomDp).coerceAtLeast(0.dp) else 0.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "worldChatMiniPlayerClearance"
    )

    var draft by remember { mutableStateOf("") }
    var stagedMedia by remember { mutableStateOf<StagedChatMedia?>(null) }
    var showSongPicker by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var lightboxMedia by remember { mutableStateOf<ActiveLightboxMedia?>(null) }
    var pressedMessage by remember { mutableStateOf<PressedWorldMessage?>(null) }
    val highlightedMessageIdState = remember { mutableStateOf<String?>(null) }
    var unreadWhileScrolled by remember { mutableIntStateOf(0) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val inCooldown = nowMs < cooldownUntilMs
    LaunchedEffect(cooldownUntilMs) {
        if (cooldownUntilMs > System.currentTimeMillis()) {
            nowMs = System.currentTimeMillis()
            val wait = (cooldownUntilMs - nowMs).coerceAtLeast(0L)
            delay(wait + 20L)
            nowMs = System.currentTimeMillis()
        }
    }

    val listState = rememberLazyListState()
    var lastNewestId by remember { mutableStateOf<String?>(null) }
    val newestId = messages.lastOrNull()?.id

    val isNearBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            layout.totalItemsCount <= 1 || lastVisible >= layout.totalItemsCount - 3
        }
    }

    LaunchedEffect(newestId) {
        if (messages.isEmpty()) return@LaunchedEffect
        val isInitial = lastNewestId == null
        val hasNew = newestId != null && newestId != lastNewestId
        if (isInitial) {
            listState.scrollToItem((messages.size - 1).coerceAtLeast(0))
            unreadWhileScrolled = 0
        } else if (hasNew) {
            if (isNearBottom) {
                listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
                unreadWhileScrolled = 0
            } else {
                unreadWhileScrolled++
            }
        }
        lastNewestId = newestId
    }

    LaunchedEffect(isNearBottom) {
        if (isNearBottom && unreadWhileScrolled > 0) unreadWhileScrolled = 0
    }

    val receiveContentModifier = rememberChatContentReceiverModifier { incoming ->
        stagedMedia = incoming
    }

    val highlightColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)

    lightboxMedia?.let { active ->
        ChatMediaLightboxDialog(
            mediaUrl = active.url,
            mediaType = active.mediaType,
            ephemeralOnly = true,
            onDismiss = { lightboxMedia = null }
        )
    }

    if (showSongPicker) {
        MuzoShareSongSheet(
            recentSongs = recentSongs,
            title = "Share Song in World Chat",
            onDismiss = { showSongPicker = false },
            onSelectSong = { payload ->
                showSongPicker = false
                val encoded = ChatMediaHelper.encodeSongPayloadCompact(payload)
                onSend(encoded, null) {}
            }
        )
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("About World Chat") },
            text = {
                val meta = memoryInfo
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Public, strictly in-memory room for signed-in Muzo Cloud listeners. Messages auto-expire after ${meta?.ttlHours ?: 24} hours, are capped at ${ChatMediaHelper.WORLD_CHAT_MAX_MESSAGES} messages, and never send notifications.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody)
                    )
                    if (meta != null && meta.maxMemoryBytes > 0L) {
                        val used = ChatMediaHelper.formatByteSize(meta.memoryBytes)
                        val max = ChatMediaHelper.formatByteSize(meta.maxMemoryBytes)
                        Text(
                            text = "Server memory: $used / $max\nMessages loaded: ${messages.size} / ${ChatMediaHelper.WORLD_CHAT_MAX_MESSAGES}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }, shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Got it")
                }
            }
        )
    }

    pressedMessage?.let { active ->
        val targetMsg = active.message
        val myActiveEmoji = remember(targetMsg.reactions, myUserId) {
            targetMsg.reactions.entries.firstOrNull { myUserId in it.value }?.key
        }
        val actions = buildList {
            add(
                MessageOverlayAction(
                    icon = Icons.AutoMirrored.Rounded.Reply,
                    label = "Reply",
                    onClick = { onStartReply(targetMsg) }
                )
            )
            if (targetMsg.text.isNotBlank()) {
                add(
                    MessageOverlayAction(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy text",
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Message", SharedSongPayload.previewText(targetMsg.text)))
                            SnackbarController.showMessage("Copied message")
                        }
                    )
                )
            }
            if (targetMsg.username.isNotBlank() || targetMsg.userId > 0L) {
                add(
                    MessageOverlayAction(
                        icon = Icons.Rounded.Person,
                        label = "View profile",
                        onClick = {
                            onOpenProfile(targetMsg.username.ifBlank { targetMsg.userId.toString() })
                        }
                    )
                )
            }
        }
        MessageReactionOverlay(
            anchorBounds = active.anchorBounds,
            isMine = targetMsg.userId == myUserId,
            selectedEmoji = myActiveEmoji,
            onSelectEmoji = { emoji ->
                pressedMessage = null
                onToggleReaction(targetMsg.id, emoji)
            },
            onDismiss = { pressedMessage = null },
            actions = actions
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp), shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = when (wsState) {
                                    WsConnectionState.CONNECTED -> Color(0xFF22C55E)
                                    WsConnectionState.CONNECTING -> MaterialTheme.colorScheme.tertiary
                                    WsConnectionState.DISCONNECTED -> Color(0xFF9CA3AF)
                                },
                                modifier = Modifier
                                    .size(12.dp)
                                    .border(1.5.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                            ) {}
                        }
                        Column {
                            Text(
                                text = "World Chat",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexTitle),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when (wsState) {
                                    WsConnectionState.CONNECTED -> "Live • ${memoryInfo?.ttlHours ?: 24}h ephemeral"
                                    WsConnectionState.CONNECTING -> "Connecting…"
                                    WsConnectionState.DISCONNECTED -> "Offline • Tap refresh"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = GoogleSansFlexLabel),
                                color = when (wsState) {
                                    WsConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !isLoading, modifier = Modifier.size(48.dp), shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh messages")
                    }
                    IconButton(onClick = { showInfoDialog = true }, modifier = Modifier.size(48.dp), shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.Info, contentDescription = "World Chat info")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec())
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(bottom = miniPlayerBottomClearance)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedVisibility(visible = replyingTo != null, enter = fadeIn(), exit = fadeOut()) {
                        replyingTo?.let { target ->
                            Surface(
                                shape = SpatialShapes.MediumLarge,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(2.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(3.dp).height(28.dp)
                                    ) {}
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Replying to ${target.bestName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = ChatMediaHelper.collapseReplyPreview(
                                                text = target.text,
                                                mediaUrl = target.mediaUrl,
                                                mediaType = target.mediaType
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = onClearReply,
                                        modifier = Modifier.size(48.dp),
                                        shapes = ExpressiveButtonTokens.iconShapes()
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = stagedMedia != null, enter = fadeIn(), exit = fadeOut()) {
                        stagedMedia?.let { media ->
                            ChatStagedMediaBar(
                                stagedMedia = media,
                                isUploading = isUploading,
                                onRemove = { stagedMedia = null }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChatMediaAttachButton(
                            enabled = !isUploading,
                            onMediaPicked = { stagedMedia = it }
                        )

                        FilledTonalIconButton(
                            enabled = !isUploading,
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (draft.isEmpty()) {
                                        Text(
                                            text = "Message World Chat…",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = draft,
                                        onValueChange = { next ->
                                            if (next.length <= ChatMediaHelper.WORLD_CHAT_MAX_TEXT) {
                                                draft = next
                                            }
                                        },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = GoogleSansFlexBody,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        maxLines = 4,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(receiveContentModifier)
                                    )
                                }
                                if (draft.length >= 400) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${draft.length}/${ChatMediaHelper.WORLD_CHAT_MAX_TEXT}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (draft.length >= ChatMediaHelper.WORLD_CHAT_MAX_TEXT) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }

                        val canSend = (draft.isNotBlank() || stagedMedia != null) && !isUploading && !inCooldown
                        FilledIconButton(
                            enabled = canSend,
                            onClick = {
                                val textToSend = draft
                                val mediaToSend = stagedMedia
                                onSend(textToSend, mediaToSend) {
                                    draft = ""
                                    stagedMedia = null
                                }
                            },
                            modifier = Modifier.size(48.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            if (isUploading) {
                                LoadingIndicator(modifier = Modifier.size(20.dp).damageBoundary())
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                            }
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "24h ephemeral • In-memory only • Max 500 messages • No notifications",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            AnimatedVisibility(visible = !noticeBanner.isNullOrBlank()) {
                noticeBanner?.let { banner ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissNotice,
                                modifier = Modifier.size(48.dp),
                                shapes = ExpressiveButtonTokens.iconShapes()
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Dismiss notice",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isLoading && messages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator(modifier = Modifier.size(36.dp).damageBoundary())
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (messages.isEmpty()) {
                            item(key = "world_chat_empty", contentType = "empty_state") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = SpatialShapes.Large,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Text(
                                            text = "No messages yet. Say hello to everyone!",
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
                            contentType = { _, msg -> if (!msg.mediaUrl.isNullOrBlank()) "media_message" else "text_message" }
                        ) { index, msg ->
                            val isMine = msg.userId == myUserId && myUserId > 0L
                            val prevSameSender = index > 0 && messages[index - 1].userId == msg.userId
                            val nextSameSender = index < messages.lastIndex && messages[index + 1].userId == msg.userId
                            val timeText = remember(msg.sentAt) {
                                if (msg.sentAt > 0L) worldChatTimeFormatter.get()?.format(msg.sentAt).orEmpty() else ""
                            }

                            if (!prevSameSender && index > 0) {
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            WorldChatBubbleRow(
                                message = msg,
                                myUserId = myUserId,
                                isMine = isMine,
                                prevSameSender = prevSameSender,
                                nextSameSender = nextSameSender,
                                timeText = timeText,
                                highlightedIdState = highlightedMessageIdState,
                                highlightColor = highlightColor,
                                replyThresholdPx = replyThresholdPx,
                                haptic = haptic,
                                onOpenProfile = {
                                    onOpenProfile(msg.username.ifBlank { msg.userId.toString() })
                                },
                                onReply = { onStartReply(msg) },
                                onLongPress = { bounds ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    pressedMessage = PressedWorldMessage(msg, bounds)
                                },
                                onToggleReaction = { emoji -> onToggleReaction(msg.id, emoji) },
                                onOpenMedia = { url, type -> lightboxMedia = ActiveLightboxMedia(url, type) },
                                onJumpToReply = { replyId ->
                                    val targetIdx = messages.indexOfFirst { it.id == replyId }
                                    if (targetIdx >= 0) {
                                        scope.launch {
                                            listState.animateScrollToItem(targetIdx)
                                            highlightedMessageIdState.value = replyId
                                            delay(1200L)
                                            if (highlightedMessageIdState.value == replyId) {
                                                highlightedMessageIdState.value = null
                                            }
                                        }
                                    }
                                },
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
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom && messages.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    Box {
                        SmallFloatingActionButton(
                            onClick = {
                                val lastIdx = (messages.size - 1).coerceAtLeast(0)
                                scope.launch { listState.animateScrollToItem(lastIdx) }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Scroll to latest")
                        }
                        if (unreadWhileScrolled > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp)
                            ) {
                                Text(
                                    text = unreadWhileScrolled.coerceAtMost(99).toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldChatBubbleRow(
    message: MuzoWorldChatMessage,
    myUserId: Long,
    isMine: Boolean,
    prevSameSender: Boolean,
    nextSameSender: Boolean,
    timeText: String,
    highlightedIdState: State<String?>,
    highlightColor: Color,
    replyThresholdPx: Float,
    haptic: HapticFeedback,
    onOpenProfile: () -> Unit,
    onReply: () -> Unit,
    onLongPress: (Rect?) -> Unit,
    onToggleReaction: (String) -> Unit,
    onOpenMedia: (String, String?) -> Unit,
    onJumpToReply: (String) -> Unit,
    onPlaySong: (SharedSongPayload) -> Unit
) {
    val scope = rememberCoroutineScope()
    val swipeOffset = remember { Animatable(0f) }
    var triggeredReplyHaptic by remember { mutableStateOf(false) }
    // Non-state coordinate holder updated only on placement (zero scroll-frame state writes or Rect allocations).
    val coordsRef = remember { BubbleCoordsRef() }

    val bubbleShape = remember(isMine, prevSameSender, nextSameSender) {
        RoundedCornerShape(
            topStart = if (!isMine && prevSameSender) 6.dp else 20.dp,
            topEnd = if (isMine && prevSameSender) 6.dp else 20.dp,
            bottomStart = if (!isMine && nextSameSender) 6.dp else if (!isMine) 6.dp else 20.dp,
            bottomEnd = if (isMine && nextSameSender) 6.dp else if (isMine) 6.dp else 20.dp
        )
    }

    val songPayload = remember(message.text) {
        if (message.text.isNotBlank()) SharedSongPayload.parse(message.text) else null
    }
    val mediaUrl = message.mediaUrl
    val hasMedia = !mediaUrl.isNullOrBlank()
    val emojiCount = remember(message.text, message.replyTo, songPayload, hasMedia) {
        if (!hasMedia && message.replyTo == null && songPayload == null) {
            countEmojiOnly(message.text)
        } else 0
    }
    val isBigEmoji = emojiCount > 0

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SpatialShapes.MediumLarge)
            // Highlight state read strictly inside Draw phase — zero recomposition of LazyColumn or rows.
            .drawBehind {
                if (highlightedIdState.value == message.id) {
                    drawRect(highlightColor)
                }
            }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    scope.launch {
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
    ) {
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
                    val s = 0.6f + 0.4f * progress
                    scaleX = s
                    scaleY = s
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(swipeOffset.value.roundToInt(), 0) },
            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            if (!isMine) {
                if (!prevSameSender) {
                    val avatarUrl = message.avatarUrl
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClickLabel = "View ${message.bestName}'s profile", onClick = onOpenProfile)
                    ) {
                        if (!avatarUrl.isNullOrBlank()) {
                            SpatialImage(
                                model = avatarUrl,
                                contentDescription = message.bestName,
                                size = ImageSemanticSize.AvatarSmall,
                                shape = CircleShape,
                                innerBorder = null,
                                showShimmer = false,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(32.dp)
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = message.bestName.firstOrNull()?.uppercase() ?: "L",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(48.dp))
                }
            }

            Column(
                horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                if (!isMine && !prevSameSender) {
                    Text(
                        text = message.bestName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = onOpenProfile)
                            .padding(start = 6.dp, bottom = 2.dp)
                    )
                }

                val readAnchorBounds: () -> Rect? = {
                    coordsRef.coords?.takeIf { it.isAttached }?.boundsInWindow()
                }
                val bubbleModifier = Modifier
                    .onPlaced { coords -> coordsRef.coords = coords }
                    .combinedClickable(
                        onClick = {
                            if (songPayload != null) onPlaySong(songPayload)
                            else if (hasMedia && message.text.isBlank()) onOpenMedia(mediaUrl, message.mediaType)
                            else onLongPress(readAnchorBounds())
                        },
                        onLongClick = { onLongPress(readAnchorBounds()) }
                    )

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
                        modifier = bubbleModifier
                            .clip(SpatialShapes.MediumLarge)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                } else {
                    Surface(
                        shape = bubbleShape,
                        color = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .widthIn(max = 296.dp)
                            .clip(bubbleShape)
                            .then(bubbleModifier)
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = if (hasMedia && message.text.isBlank() && message.replyTo == null) 6.dp else 12.dp,
                                vertical = if (hasMedia && message.text.isBlank() && message.replyTo == null) 6.dp else 10.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            message.replyTo?.let { reply ->
                                Surface(
                                    shape = SpatialShapes.concentricRounded(20.dp, 8.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(SpatialShapes.concentricRounded(20.dp, 8.dp))
                                        .clickable { onJumpToReply(reply.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(2.dp),
                                            color = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.width(3.dp).height(24.dp)
                                        ) {}
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            Text(
                                                text = reply.bestName,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.tertiary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = reply.text.ifBlank { "[GIF]" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (hasMedia) {
                                ChatMediaBubbleContent(
                                    mediaUrl = mediaUrl,
                                    mediaType = message.mediaType,
                                    ephemeralOnly = true,
                                    onClick = { onOpenMedia(mediaUrl, message.mediaType) }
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

                ChatReactionBar(
                    reactions = message.reactions,
                    myUserId = myUserId,
                    isMine = isMine,
                    onToggle = onToggleReaction
                )

                if (timeText.isNotEmpty() && !nextSameSender) {
                    Text(
                        text = timeText,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp)
                    )
                }
            }
        }
    }
}
