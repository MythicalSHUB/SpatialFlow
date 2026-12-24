@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.muzocloud

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import com.codetrio.spatialflow.ui.components.SegmentedRow
import androidx.compose.material3.IconButtonDefaults
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codetrio.spatialflow.data.muzocloud.MuzoChatConversation
import com.codetrio.spatialflow.data.muzocloud.MuzoFriendItem
import com.codetrio.spatialflow.data.muzocloud.MuzoFriendRequestEntry
import com.codetrio.spatialflow.data.muzocloud.MuzoPresence
import com.codetrio.spatialflow.data.muzocloud.MuzoPublicProfile
import com.codetrio.spatialflow.data.muzocloud.MuzoPublicUser
import com.codetrio.spatialflow.data.muzocloud.WsConnectionState
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.settings.SettingsHeader
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import com.codetrio.spatialflow.ui.settings.getSettingsSegmentedShape
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.ui.theme.SpatialShapes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Unified Friends & Realtime Chat screen (Public Playlists now live inside My Profile).
 */
@Composable
fun MuzoSocialScreen(
    onNavigateBack: () -> Unit,
    viewModel: MuzoCloudViewModel = viewModel()
) {
    val isLoggedIn by viewModel.isLoggedIn.collectAsStateWithLifecycle()
    val activeChatFriend by viewModel.activeChatFriend.collectAsStateWithLifecycle()
    val isWorldChatOpen by viewModel.isWorldChatOpen.collectAsStateWithLifecycle()
    val selectedProfile by viewModel.selectedProfile.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    var mutedFriendIds by remember(prefs) { mutableStateOf(MuzoChatPrefs.readMutedFriends(prefs)) }
    var pinnedFriendIds by remember(prefs) { mutableStateOf(MuzoChatPrefs.readPinnedFriends(prefs)) }
    var selectedFriendIds by remember { mutableStateOf(emptySet<Long>()) }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var showRemoveSelectedConfirm by remember { mutableStateOf(false) }

    var userQuery by remember { mutableStateOf("") }

    val openFriend = activeChatFriend

    // Sync muted/pinned sets when returning from a chat thread.
    LaunchedEffect(openFriend) {
        if (openFriend == null) {
            mutedFriendIds = MuzoChatPrefs.readMutedFriends(prefs)
            pinnedFriendIds = MuzoChatPrefs.readPinnedFriends(prefs)
        }
    }

    // Drop any selected IDs that are no longer in the friends list.
    LaunchedEffect(friends) {
        val validIds = friends.mapTo(mutableSetOf()) { it.user.id }
        val filtered = selectedFriendIds.intersect(validIds)
        if (filtered.size != selectedFriendIds.size) {
            selectedFriendIds = filtered
        }
    }

    BackHandler(enabled = openFriend == null && selectedFriendIds.isNotEmpty()) {
        selectedFriendIds = emptySet()
    }

    if (showRemoveSelectedConfirm) {
        val targets = friends.filter { it.user.id in selectedFriendIds }
        val titleText = if (targets.size == 1) "Remove Friend?" else "Remove ${targets.size} Friends?"
        val bodyText = if (targets.size == 1) {
            val f = targets.first()
            "Remove ${f.user.displayTitle} (@${f.user.username}) from your friends?"
        } else {
            "Remove ${targets.size} selected friends from your list?"
        }
        AlertDialog(
            onDismissRequest = { showRemoveSelectedConfirm = false },
            title = { Text(titleText) },
            text = { Text(bodyText) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showRemoveSelectedConfirm = false
                        val toRemove = targets.map { it.user.id }
                        selectedFriendIds = emptySet()
                        toRemove.forEach { id ->
                            viewModel.unfriend(id) { SnackbarController.showMessage(it) }
                        }
                    },
                    shapes = ExpressiveButtonTokens.shapes()
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveSelectedConfirm = false }, shapes = ExpressiveButtonTokens.shapes()) { Text("Cancel") }
            }
        )
    }

    if (isWorldChatOpen) {
        WorldChatHost(viewModel = viewModel)
    } else if (openFriend != null) {
        MuzoSocialChatHost(
            friend = openFriend,
            viewModel = viewModel
        )
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            SettingsScaffold(
                title = "Friends",
                onBack = onNavigateBack
            ) { paddingValues ->
                if (!isLoggedIn) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                    ) {
                        Text(
                            text = "Sign in to Muzo Cloud to add friends, chat, and see live listening activity.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    MuzoFriendsListContent(
                        userQuery = userQuery,
                        onQueryChange = {
                            userQuery = it
                            viewModel.searchUsers(it)
                        },
                        pinnedFriendIds = pinnedFriendIds,
                        mutedFriendIds = mutedFriendIds,
                        selectedFriendIds = selectedFriendIds,
                        onToggleSelect = { id ->
                            selectedFriendIds = if (id in selectedFriendIds) {
                                selectedFriendIds - id
                            } else {
                                selectedFriendIds + id
                            }
                        },
                        paddingValues = paddingValues,
                        viewModel = viewModel
                    )
                }
            }

            AnimatedVisibility(
                visible = selectedFriendIds.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                val allSelectedPinned = selectedFriendIds.isNotEmpty() && selectedFriendIds.all { it in pinnedFriendIds }
                val allSelectedMuted = selectedFriendIds.isNotEmpty() && selectedFriendIds.all { it in mutedFriendIds }
                val singleSelectedFriend = if (selectedFriendIds.size == 1) {
                    friends.firstOrNull { it.user.id == selectedFriendIds.first() }
                } else {
                    null
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        navigationIcon = {
                            IconButton(onClick = { selectedFriendIds = emptySet() }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                            }
                        },
                        title = {
                            Text(
                                text = selectedFriendIds.size.toString(),
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        actions = {
                            IconButton(onClick = {
                                val nextPinned = !allSelectedPinned
                                MuzoChatPrefs.setPinned(prefs, selectedFriendIds, nextPinned)
                                pinnedFriendIds = MuzoChatPrefs.readPinnedFriends(prefs)
                                SnackbarController.showMessage(if (nextPinned) "Pinned" else "Unpinned")
                                selectedFriendIds = emptySet()
                            },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = if (allSelectedPinned) "Unpin" else "Pin",
                                    tint = if (allSelectedPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(onClick = {
                                val nextMuted = !allSelectedMuted
                                MuzoChatPrefs.setMuted(prefs, selectedFriendIds, nextMuted)
                                mutedFriendIds = MuzoChatPrefs.readMutedFriends(prefs)
                                SnackbarController.showMessage(if (nextMuted) "Notifications muted" else "Notifications unmuted")
                                selectedFriendIds = emptySet()
                            },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                                Icon(
                                    imageVector = if (allSelectedMuted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                                    contentDescription = if (allSelectedMuted) "Unmute" else "Mute"
                                )
                            }
                            Box {
                                IconButton(onClick = { showSelectionMenu = true }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                                }
                                DropdownMenu(
                                    expanded = showSelectionMenu,
                                    onDismissRequest = { showSelectionMenu = false }
                                ) {
                                    if (selectedFriendIds.size < friends.size) {
                                        DropdownMenuItem(
                                            text = { Text("Select All") },
                                            leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                            onClick = {
                                                showSelectionMenu = false
                                                selectedFriendIds = friends.mapTo(mutableSetOf()) { it.user.id }
                                            }
                                        )
                                    }
                                    if (singleSelectedFriend != null) {
                                        DropdownMenuItem(
                                            text = { Text("View Profile") },
                                            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                            onClick = {
                                                showSelectionMenu = false
                                                selectedFriendIds = emptySet()
                                                viewModel.loadPublicProfile(singleSelectedFriend.user.username)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Copy @${singleSelectedFriend.user.username}") },
                                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                            onClick = {
                                                showSelectionMenu = false
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(
                                                    ClipData.newPlainText("Username", "@${singleSelectedFriend.user.username}")
                                                )
                                                SnackbarController.showMessage("Copied @${singleSelectedFriend.user.username}")
                                                selectedFriendIds = emptySet()
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (selectedFriendIds.size == 1) "Remove Friend" else "Remove Friends",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.PersonRemove,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showSelectionMenu = false
                                            showRemoveSelectedConfirm = true
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = selectedProfile != null,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        selectedProfile?.let { profile ->
            MuzoFriendProfileScreen(
                profile = profile,
                isLoggedIn = isLoggedIn,
                onDismiss = { viewModel.clearSelectedProfile() },
                onMessage = {
                    viewModel.clearSelectedProfile()
                    viewModel.openChat(
                        MuzoPublicUser(
                            id = profile.id,
                            username = profile.username,
                            name = profile.name,
                            avatarUrl = profile.bestAvatar
                        )
                    )
                },
                onSavePlaylist = { id ->
                    viewModel.savePublicPlaylist(id) { SnackbarController.showMessage(it) }
                },
                onToggleFollow = {
                    viewModel.toggleFollow(profile.username, profile.isFollowing == true) {
                        SnackbarController.showMessage(it)
                    }
                }
            )
        }
    }
}

@Composable
private fun MuzoSocialChatHost(
    friend: MuzoPublicUser,
    viewModel: MuzoCloudViewModel
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val messages by remember(friend.id, viewModel) {
        viewModel.messagesFlowFor(friend.id)
    }.collectAsStateWithLifecycle()
    val hasMore by remember(friend.id, viewModel) {
        viewModel.chatHasMore.map { it[friend.id] == true }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.chatHasMore.value[friend.id] == true)
    val isLoadingChat by viewModel.isLoadingChat.collectAsStateWithLifecycle()
    val presence by remember(friend.id, viewModel) {
        viewModel.friendPresence.map { it[friend.id] }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.friendPresence.value[friend.id])
    val isTyping by remember(friend.id, viewModel) {
        viewModel.typingByFriend.map { it.containsKey(friend.id) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.typingByFriend.value.containsKey(friend.id))
    val seenUpTo by remember(friend.id, viewModel) {
        viewModel.seenByFriend.map { it[friend.id] ?: 0L }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.seenByFriend.value[friend.id] ?: 0L)
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val isUploadingMedia by viewModel.isUploadingChatMedia.collectAsStateWithLifecycle()
    val userData by viewModel.userData.collectAsStateWithLifecycle()

    val recentSongs = remember(userData) {
        (userData?.favorites.orEmpty() + userData?.history.orEmpty()).distinctBy { it.videoId }
    }

    MuzoChatThreadScreen(
        friend = friend,
        myUserId = currentUser?.id ?: 0L,
        messages = messages,
        hasMore = hasMore,
        isLoading = isLoadingChat,
        isUploadingMedia = isUploadingMedia,
        presence = presence,
        isTyping = isTyping,
        seenUpTo = seenUpTo,
        replyingTo = replyingTo,
        editingMessage = editingMessage,
        recentSongs = recentSongs,
        onBack = { viewModel.closeChat() },
        onOpenFriendProfile = {
            viewModel.loadPublicProfile(friend.username.ifBlank { friend.id.toString() })
        },
        onLoadOlder = { viewModel.loadOlderMessages(friend.id) },
        onInputChanged = { viewModel.onChatInputChanged(friend.id, it) },
        onSend = { text ->
            viewModel.sendChatText(friend.id, text) { SnackbarController.showMessage(it) }
        },
        onSendWithMedia = { text, staged, onSent ->
            viewModel.sendChatWithMedia(
                friendId = friend.id,
                rawText = text,
                stagedMedia = staged,
                onSent = onSent,
                onError = { SnackbarController.showMessage(it) }
            )
        },
        onStartReply = { viewModel.startReply(it) },
        onClearReply = { viewModel.clearReply() },
        onStartEdit = { viewModel.startEditing(it) },
        onClearEdit = { viewModel.clearEditing() },
        onDeleteMessage = { msg ->
            viewModel.deleteChatMessage(friend.id, msg.id) { SnackbarController.showMessage(it) }
        },
        onUnfriend = {
            viewModel.unfriend(friend.id) {
                SnackbarController.showMessage(it)
                viewModel.closeChat()
            }
        }
    )
}

@Composable
private fun MuzoExpressiveUserSearchBar(
    userQuery: String,
    userResults: List<MuzoPublicUser>,
    onQueryChange: (String) -> Unit,
    onOpenProfile: (MuzoPublicUser) -> Unit,
    onAddFriend: (MuzoPublicUser) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchBarState = rememberSearchBarState()
    val scope = rememberCoroutineScope()
    val isExpanded = searchBarState.currentValue == SearchBarValue.Expanded ||
        searchBarState.targetValue == SearchBarValue.Expanded

    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            query = userQuery,
            onQueryChange = onQueryChange,
            onSearch = {
                scope.launch { searchBarState.animateToCollapsed() }
            },
            expanded = isExpanded,
            onExpandedChange = { expand ->
                scope.launch {
                    if (expand) searchBarState.animateToExpanded()
                    else searchBarState.animateToCollapsed()
                }
            },
            placeholder = { Text("Search users by @username") },
            leadingIcon = {
                if (isExpanded) {
                    IconButton(onClick = {
                        onQueryChange("")
                        scope.launch { searchBarState.animateToCollapsed() }
                    },
    shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close search"
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                }
            },
            trailingIcon = if (userQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }, shapes = ExpressiveButtonTokens.iconShapes()) {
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
            if (userQuery.isNotBlank() && userResults.isEmpty()) {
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
                        text = "No users found",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    itemsIndexed(
                        items = userResults,
                        key = { _, u -> "search_${u.id}_${u.username}" },
                        contentType = { _, _ -> "search_result_row" }
                    ) { index, u ->
                        MuzoSearchResultRow(
                            user = u,
                            index = index,
                            totalCount = userResults.size,
                            onOpenProfile = {
                                scope.launch { searchBarState.animateToCollapsed() }
                                onOpenProfile(u)
                            },
                            onAddFriend = { onAddFriend(u) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MuzoSearchResultRow(
    user: MuzoPublicUser,
    index: Int,
    totalCount: Int,
    onOpenProfile: () -> Unit,
    onAddFriend: () -> Unit
) {
    Surface(
        shape = getSettingsSegmentedShape(index, totalCount),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (index == 0) 4.dp else 0.dp,
                bottom = if (index == totalCount - 1) 16.dp else ListItemDefaults.SegmentedGap
            )
    ) {
        ListItem(
            modifier = Modifier.clickable(onClick = onOpenProfile),
            headlineContent = { Text(user.displayTitle, fontWeight = FontWeight.SemiBold) },
            supportingContent = { Text("@${user.username}") },
            trailingContent = {
                if (user.relationship == "none") {
                    FilledTonalButton(
                        onClick = onAddFriend,
                        shapes = ExpressiveButtonTokens.shapes()) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                } else {
                    Text(
                        text = user.relationship.orEmpty().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@Composable
private fun MuzoFriendRequestRow(
    req: MuzoFriendRequestEntry,
    index: Int,
    totalCount: Int,
    onOpenProfile: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Surface(
        shape = getSettingsSegmentedShape(index, totalCount),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (index == 0) 4.dp else 0.dp,
                bottom = if (index == totalCount - 1) 16.dp else ListItemDefaults.SegmentedGap
            )
    ) {
        ListItem(
            modifier = Modifier.clickable(onClick = onOpenProfile),
            headlineContent = { Text(req.user.displayTitle, fontWeight = FontWeight.SemiBold) },
            supportingContent = { Text("@${req.user.username}") },
            trailingContent = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onAccept, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.Check, contentDescription = "Accept", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onDecline, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.Close, contentDescription = "Decline", tint = MaterialTheme.colorScheme.error)
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MuzoFriendRow(
    friend: MuzoFriendItem,
    livePresence: MuzoPresence?,
    conv: MuzoChatConversation?,
    unread: Int,
    isTyping: Boolean,
    isPinned: Boolean,
    isMuted: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    index: Int,
    totalCount: Int,
    onOpenChat: () -> Unit,
    onOpenProfile: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val isOnline = livePresence?.online ?: friend.online
    val nowPlaying = livePresence?.nowPlaying ?: friend.nowPlaying
    val lastMsg = conv?.last
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = getSettingsSegmentedShape(index, totalCount),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (index == 0) 4.dp else 0.dp,
                bottom = if (index == totalCount - 1) 16.dp else ListItemDefaults.SegmentedGap
            )
    ) {
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = {
                    if (isSelectionMode) onToggleSelect() else onOpenChat()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleSelect()
                }
            ),
            leadingContent = {
                val avatarUrl = friend.user.bestAvatar
                Box(contentAlignment = Alignment.BottomEnd) {
                    Surface(
                        shape = CircleShape,
                        color = if (isOnline) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (isSelectionMode) onToggleSelect() else onOpenProfile()
                            }
                    ) {
                        if (!avatarUrl.isNullOrBlank()) {
                            SpatialImage(
                                model = avatarUrl,
                                contentDescription = friend.user.displayTitle,
                                size = ImageSemanticSize.AvatarSmall,
                                shape = CircleShape,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = friend.user.displayTitle.firstOrNull()?.uppercase() ?: "F",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    if (isSelected) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(20.dp)
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    } else if (nowPlaying != null) {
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
                            color = if (isOnline) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                            modifier = Modifier
                                .size(12.dp)
                                .border(2.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                        ) {}
                    }
                }
            },
            headlineContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = friend.user.displayTitle,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isMuted) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = "Muted",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            },
            supportingContent = {
                val subtitle = when {
                    isTyping -> "Typing..."
                    lastMsg?.deleted == true -> "Message deleted"
                    lastMsg != null -> SharedSongPayload.previewText(lastMsg.text)
                    nowPlaying != null -> "♪ ${nowPlaying.title} • ${nowPlaying.artist}"
                    isOnline -> "Online • Tap to chat"
                    else -> "@${friend.user.username}"
                }
                Text(
                    text = subtitle,
                    color = when {
                        isTyping -> MaterialTheme.colorScheme.primary
                        nowPlaying != null && lastMsg == null -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            trailingContent = if (unread > 0 || isPinned) {
                {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(45f)
                            )
                        }
                        if (unread > 0) {
                            Surface(
                                shape = CircleShape,
                                color = if (isMuted) {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            ) {
                                Text(
                                    text = unread.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isMuted) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onPrimary
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                null
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@Composable
private fun MuzoFriendsListContent(
    userQuery: String,
    onQueryChange: (String) -> Unit,
    pinnedFriendIds: Set<Long>,
    mutedFriendIds: Set<Long>,
    selectedFriendIds: Set<Long>,
    onToggleSelect: (Long) -> Unit,
    paddingValues: PaddingValues,
    viewModel: MuzoCloudViewModel
) {
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val requests by viewModel.friendRequests.collectAsStateWithLifecycle()
    val userResults by viewModel.userSearchResults.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val friendPresence by viewModel.friendPresence.collectAsStateWithLifecycle()
    val unreadCounts by viewModel.unreadCounts.collectAsStateWithLifecycle()
    val typingByFriend by viewModel.typingByFriend.collectAsStateWithLifecycle()
    val wsState by viewModel.wsConnectionState.collectAsStateWithLifecycle()
    val worldChatCount by viewModel.worldChatMessageCount.collectAsStateWithLifecycle()

    val convByFriend = remember(conversations) { conversations.associateBy { it.friendId } }
    val sortedFriends = remember(friends, pinnedFriendIds) {
        friends.sortedByDescending { it.user.id in pinnedFriendIds }
    }
    val isSelectionMode = selectedFriendIds.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .imePadding()
    ) {
        MuzoExpressiveUserSearchBar(
            userQuery = userQuery,
            userResults = userResults,
            onQueryChange = onQueryChange,
            onOpenProfile = { u -> viewModel.loadPublicProfile(u.username) },
            onAddFriend = { u ->
                viewModel.sendFriendRequest(u.username) { msg ->
                    SnackbarController.showMessage(msg)
                }
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
        ) {
            item(key = "world_chat_entry", contentType = "world_chat_entry") {
                SegmentedRow(
                    title = {
                        Text(
                            text = "World Chat",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    subtitle = {
                        Text(
                            text = if (worldChatCount > 0) "Public • $worldChatCount live • 24h ephemeral" else "Public • 24h ephemeral • In-memory",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            Surface(
                                shape = CircleShape,
                                color = when (wsState) {
                                    WsConnectionState.CONNECTED -> Color(0xFF22C55E)
                                    WsConnectionState.CONNECTING -> MaterialTheme.colorScheme.tertiary
                                    WsConnectionState.DISCONNECTED -> Color(0xFF9CA3AF)
                                },
                                modifier = Modifier
                                    .size(10.dp)
                                    .border(1.5.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape)
                            ) {}
                        }
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                            contentDescription = "Open World Chat",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    },
                    leadingBackground = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = SpatialShapes.Large,
                    onClick = { viewModel.openWorldChat() },
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
            }

            if (requests.incoming.isNotEmpty()) {
                item(key = "friend_requests_header", contentType = "section_header") {
                    SettingsHeader("Friend Requests")
                }
                itemsIndexed(
                    items = requests.incoming,
                    key = { _, req -> "req_${req.user.id}" },
                    contentType = { _, _ -> "friend_request_row" }
                ) { index, req ->
                    MuzoFriendRequestRow(
                        req = req,
                        index = index,
                        totalCount = requests.incoming.size,
                        onOpenProfile = { viewModel.loadPublicProfile(req.user.username) },
                        onAccept = {
                            viewModel.acceptFriendRequest(req.user.id) { SnackbarController.showMessage(it) }
                        },
                        onDecline = {
                            viewModel.declineFriendRequest(req.user.id) { SnackbarController.showMessage(it) }
                        }
                    )
                }
            }

            item(key = "friends_header", contentType = "friends_header") {
                SettingsHeader("Friends & Chats (${sortedFriends.size})")
            }

            if (sortedFriends.isEmpty()) {
                item(key = "friends_empty", contentType = "empty_state") {
                    Text(
                        text = "No friends yet. Search by @username above to connect and chat.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                itemsIndexed(
                    items = sortedFriends,
                    key = { _, f -> "friend_${f.user.id}" },
                    contentType = { _, _ -> "friend_row" }
                ) { index, f ->
                    val conv = convByFriend[f.user.id]
                    MuzoFriendRow(
                        friend = f,
                        livePresence = friendPresence[f.user.id],
                        conv = conv,
                        unread = maxOf(conv?.unread ?: 0, unreadCounts[f.user.id] ?: 0),
                        isTyping = typingByFriend.containsKey(f.user.id),
                        isPinned = f.user.id in pinnedFriendIds,
                        isMuted = f.user.id in mutedFriendIds,
                        isSelected = f.user.id in selectedFriendIds,
                        isSelectionMode = isSelectionMode,
                        index = index,
                        totalCount = sortedFriends.size,
                        onOpenChat = { viewModel.openChat(f.user) },
                        onOpenProfile = { viewModel.loadPublicProfile(f.user.username) },
                        onToggleSelect = { onToggleSelect(f.user.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MuzoFriendProfileScreen(
    profile: MuzoPublicProfile,
    isLoggedIn: Boolean,
    onDismiss: () -> Unit,
    onMessage: () -> Unit,
    onSavePlaylist: (String) -> Unit,
    onToggleFollow: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val chunkedPlaylists = remember(profile.playlists) { profile.playlists.chunked(2) }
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
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)))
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
            contentPadding = PaddingValues(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "friend_profile_header", contentType = "friend_profile_header") {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Top Cover Banner (One-time cached/downscaled Blurred Friend Avatar when available, fallback to dynamic gradient)
                    val bannerAvatar = profile.bestAvatar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(224.dp)
                            .background(bannerBrush)
                    ) {
                        MuzoBlurredAvatarBannerContent(
                            avatarUrl = bannerAvatar,
                            modifier = Modifier.fillMaxSize()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                IconButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    if (profile.nowPlaying != null) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = "Listening",
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Listening",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (profile.online) Color(0xFF22C55E) else Color(0xFF9CA3AF))
                                        )
                                        Text(
                                            text = if (profile.online) "Online" else "Offline",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Rounded Surface Sheet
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
                            Text(
                                text = profile.displayTitle,
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = GoogleSansFlexTitle),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "@${profile.username}",
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = GoogleSansFlexBody),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "${profile.counts.followers} Followers • ${profile.counts.following} Following • ${profile.counts.friends} Friends",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            profile.nowPlaying?.let { np ->
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Listening: ${np.title} — ${np.artist}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = GoogleSansFlexLabel),
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (isLoggedIn && profile.relationship != "self") {
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (profile.relationship == "friend") {
                                        FilledTonalButton(
                                            onClick = onMessage,
                                            modifier = Modifier.weight(1f),
                                            shapes = ExpressiveButtonTokens.shapes()) {
                                            Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Message", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (profile.isFollowing == true) {
                                        OutlinedButton(
                                            onClick = onToggleFollow,
                                            modifier = Modifier.weight(1f),
                                            shapes = ExpressiveButtonTokens.shapes()) {
                                            Text("Following", fontWeight = FontWeight.SemiBold)
                                        }
                                    } else {
                                        Button(
                                            onClick = onToggleFollow,
                                            modifier = Modifier.weight(1f),
                                            shapes = ExpressiveButtonTokens.shapes()) {
                                            Text("Follow", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            if (profile.playlists.isNotEmpty()) {
                                Text(
                                    text = "Public Playlists (${profile.playlists.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = GoogleSansFlexTitle),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                )
                            }
                        }
                    }

                    // Unclipped Centered Overlapping Avatar + Dynamic Tertiary Pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 112.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val avatar = profile.bestAvatar
                        Box(contentAlignment = Alignment.BottomEnd) {
                            if (!avatar.isNullOrBlank()) {
                                SpatialImage(
                                    model = avatar,
                                    contentDescription = profile.displayTitle,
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
                                        text = (profile.displayTitle.firstOrNull() ?: 'M').uppercase(),
                                        style = MaterialTheme.typography.displaySmall.copy(fontFamily = GoogleSansFlexTitle),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            if (profile.nowPlaying != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier
                                        .offset(x = (-4).dp, y = (-6).dp)
                                        .size(28.dp)
                                        .border(2.5.dp, surfaceColor, CircleShape)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = "Listening",
                                            tint = MaterialTheme.colorScheme.onTertiary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = if (profile.online) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                                    modifier = Modifier
                                        .offset(x = (-6).dp, y = (-8).dp)
                                        .size(20.dp)
                                        .border(3.dp, surfaceColor, CircleShape)
                                ) {}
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
                            "fpl_row_${row.first().id}_${row.getOrNull(1)?.id ?: -1L}"
                        } else {
                            "fpl_idx_$idx"
                        }
                    },
                    contentType = { _, _ -> "friend_playlist_row" }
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
                                    .clickable(enabled = isLoggedIn) {
                                        val id = pl.shareCode?.takeIf { it.isNotBlank() } ?: pl.id.toString()
                                        onSavePlaylist(id)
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
                                        imageVector = if (isLoggedIn) Icons.Rounded.BookmarkAdd else Icons.Rounded.Public,
                                        contentDescription = if (isLoggedIn) "Save playlist" else null,
                                        tint = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(20.dp)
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
                item(key = "no_public_playlists", contentType = "empty_playlists") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                    ) {
                        Text(
                            text = "No public playlists shared yet.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            }
        }
    }
}
