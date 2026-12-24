package com.codetrio.spatialflow.ui.muzocloud

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codetrio.spatialflow.data.db.MusicDatabase
import com.codetrio.spatialflow.data.muzocloud.DeleteSummaryData
import com.codetrio.spatialflow.data.muzocloud.MuzoBulkPlaylistInput
import com.codetrio.spatialflow.data.muzocloud.MuzoChatConversation
import com.codetrio.spatialflow.data.muzocloud.MuzoChatMessage
import com.codetrio.spatialflow.data.muzocloud.MuzoChatNotificationManager
import com.codetrio.spatialflow.data.muzocloud.MuzoChatReplyTo
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudPlaylist
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudSong
import com.codetrio.spatialflow.data.muzocloud.MuzoCloudUser
import com.codetrio.spatialflow.data.muzocloud.MuzoFriendItem
import com.codetrio.spatialflow.data.muzocloud.MuzoFriendRequestsResponse
import com.codetrio.spatialflow.data.muzocloud.MuzoPresence
import com.codetrio.spatialflow.data.muzocloud.MuzoPrivacySettings
import com.codetrio.spatialflow.data.muzocloud.MuzoPublicPlaylistResult
import com.codetrio.spatialflow.data.muzocloud.MuzoPublicProfile
import com.codetrio.spatialflow.data.muzocloud.MuzoPublicUser
import com.codetrio.spatialflow.data.muzocloud.MuzoRealtimeClient
import com.codetrio.spatialflow.data.muzocloud.MuzoUserDataBundle
import com.codetrio.spatialflow.data.muzocloud.MuzoWorkos
import com.codetrio.spatialflow.data.muzocloud.MuzoWorldChatMessage
import com.codetrio.spatialflow.data.muzocloud.RealtimeChatEvent
import com.codetrio.spatialflow.data.muzocloud.RealtimeWorldChatEvent
import com.codetrio.spatialflow.data.muzocloud.WorkosCallbackResult
import com.codetrio.spatialflow.data.muzocloud.WorkosPanelState
import com.codetrio.spatialflow.data.muzocloud.WorldChatMemoryInfo
import com.codetrio.spatialflow.data.muzocloud.WsConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MuzoCloudViewModel(application: Application) : AndroidViewModel(application) {

    val isLoggedIn: StateFlow<Boolean> = MuzoCloudClient.isLoggedIn
    val currentUser: StateFlow<MuzoCloudUser?> = MuzoCloudClient.currentUser
    val workosPanelState: StateFlow<WorkosPanelState> = MuzoWorkos.panelState

    private val _userData = MutableStateFlow<MuzoUserDataBundle?>(null)
    val userData: StateFlow<MuzoUserDataBundle?> = _userData.asStateFlow()

    private val _privacy = MutableStateFlow(MuzoPrivacySettings())
    val privacy: StateFlow<MuzoPrivacySettings> = _privacy.asStateFlow()

    private val _friends = MutableStateFlow<List<MuzoFriendItem>>(emptyList())
    val friends: StateFlow<List<MuzoFriendItem>> = _friends.asStateFlow()

    private val _friendRequests = MutableStateFlow(MuzoFriendRequestsResponse())
    val friendRequests: StateFlow<MuzoFriendRequestsResponse> = _friendRequests.asStateFlow()

    private val _userSearchResults = MutableStateFlow<List<MuzoPublicUser>>(emptyList())
    val userSearchResults: StateFlow<List<MuzoPublicUser>> = _userSearchResults.asStateFlow()

    private val _playlistSearchResults = MutableStateFlow<List<MuzoPublicPlaylistResult>>(emptyList())
    val playlistSearchResults: StateFlow<List<MuzoPublicPlaylistResult>> = _playlistSearchResults.asStateFlow()

    private val _selectedProfile = MutableStateFlow<MuzoPublicProfile?>(null)
    val selectedProfile: StateFlow<MuzoPublicProfile?> = _selectedProfile.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _deleteSummary = MutableStateFlow<DeleteSummaryData?>(null)
    val deleteSummary: StateFlow<DeleteSummaryData?> = _deleteSummary.asStateFlow()

    val wsConnectionState: StateFlow<WsConnectionState> = MuzoRealtimeClient.connectionState
    val friendPresence: StateFlow<Map<Long, MuzoPresence>> = MuzoRealtimeClient.friendPresence
    val unreadCounts: StateFlow<Map<Long, Int>> = MuzoRealtimeClient.unreadCounts
    val typingByFriend: StateFlow<Map<Long, Long>> = MuzoRealtimeClient.typingByFriend
    val seenByFriend: StateFlow<Map<Long, Long>> = MuzoRealtimeClient.seenByFriend

    private val _conversations = MutableStateFlow<List<MuzoChatConversation>>(emptyList())
    val conversations: StateFlow<List<MuzoChatConversation>> = _conversations.asStateFlow()

    private val _activeChatFriend = MutableStateFlow<MuzoPublicUser?>(null)
    val activeChatFriend: StateFlow<MuzoPublicUser?> = _activeChatFriend.asStateFlow()

    private val _chatMessages = MutableStateFlow<Map<Long, List<MuzoChatMessage>>>(emptyMap())
    val chatMessages: StateFlow<Map<Long, List<MuzoChatMessage>>> = _chatMessages.asStateFlow()

    private val perFriendMessageFlows = java.util.concurrent.ConcurrentHashMap<Long, MutableStateFlow<List<MuzoChatMessage>>>()

    fun messagesFlowFor(friendId: Long): StateFlow<List<MuzoChatMessage>> =
        perFriendMessageFlows.computeIfAbsent(friendId) {
            MutableStateFlow(_chatMessages.value[friendId].orEmpty())
        }.asStateFlow()

    private fun setFriendMessages(friendId: Long, messages: List<MuzoChatMessage>) {
        perFriendMessageFlows[friendId]?.value = messages
        _chatMessages.value = _chatMessages.value.toMutableMap().apply {
            this[friendId] = messages
        }
    }

    private val _chatHasMore = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val chatHasMore: StateFlow<Map<Long, Boolean>> = _chatHasMore.asStateFlow()

    private val _isLoadingChat = MutableStateFlow(false)
    val isLoadingChat: StateFlow<Boolean> = _isLoadingChat.asStateFlow()

    private val _replyingTo = MutableStateFlow<MuzoChatMessage?>(null)
    val replyingTo: StateFlow<MuzoChatMessage?> = _replyingTo.asStateFlow()

    private val _editingMessage = MutableStateFlow<MuzoChatMessage?>(null)
    val editingMessage: StateFlow<MuzoChatMessage?> = _editingMessage.asStateFlow()

    // Strictly in-memory ephemeral World Chat state (zero persistence, zero notifications)
    private val _isWorldChatOpen = MutableStateFlow(false)
    val isWorldChatOpen: StateFlow<Boolean> = _isWorldChatOpen.asStateFlow()

    private val _worldChatMessages = MutableStateFlow<List<MuzoWorldChatMessage>>(emptyList())
    val worldChatMessages: StateFlow<List<MuzoWorldChatMessage>> = _worldChatMessages.asStateFlow()

    private val _worldChatMessageCount = MutableStateFlow(0)
    val worldChatMessageCount: StateFlow<Int> = _worldChatMessageCount.asStateFlow()

    private fun setWorldChatMessages(list: List<MuzoWorldChatMessage>) {
        _worldChatMessages.value = list
        _worldChatMessageCount.value = list.size
    }

    private val _worldChatMeta = MutableStateFlow<WorldChatMemoryInfo?>(null)
    val worldChatMeta: StateFlow<WorldChatMemoryInfo?> = _worldChatMeta.asStateFlow()

    private val _worldChatReplyingTo = MutableStateFlow<MuzoWorldChatMessage?>(null)
    val worldChatReplyingTo: StateFlow<MuzoWorldChatMessage?> = _worldChatReplyingTo.asStateFlow()

    private val _isLoadingWorldChat = MutableStateFlow(false)
    val isLoadingWorldChat: StateFlow<Boolean> = _isLoadingWorldChat.asStateFlow()

    private val _isUploadingChatMedia = MutableStateFlow(false)
    val isUploadingChatMedia: StateFlow<Boolean> = _isUploadingChatMedia.asStateFlow()

    private val _worldChatCooldownUntilMs = MutableStateFlow(0L)
    val worldChatCooldownUntilMs: StateFlow<Long> = _worldChatCooldownUntilMs.asStateFlow()

    private val _worldChatNoticeBanner = MutableStateFlow<String?>(null)
    val worldChatNoticeBanner: StateFlow<String?> = _worldChatNoticeBanner.asStateFlow()

    init {
        viewModelScope.launch {
            MuzoCloudClient.ensureInitialized(getApplication())
            if (MuzoCloudClient.isLoggedIn.value) {
                MuzoRealtimeClient.connectIfAuthenticated()
                refreshAll()
            }
        }
        viewModelScope.launch {
            MuzoRealtimeClient.chatEvents.collect { event ->
                handleRealtimeEvent(event)
            }
        }
        viewModelScope.launch {
            MuzoRealtimeClient.worldChatEvents.collect { event ->
                handleWorldChatRealtimeEvent(event)
            }
        }
    }

    fun refreshAll() {
        if (!MuzoCloudClient.isLoggedIn.value) return
        MuzoRealtimeClient.connectIfAuthenticated()
        viewModelScope.launch {
            _isLoading.value = true
            val dataDeferred = async { MuzoCloudClient.getUserData() }
            val privacyDeferred = async { MuzoCloudClient.getPrivacy() }
            val friendsDeferred = async { MuzoCloudClient.getFriends() }
            val reqsDeferred = async { MuzoCloudClient.getFriendRequests() }
            val convsDeferred = async { MuzoCloudClient.getConversations() }

            dataDeferred.await()
                .onSuccess { _userData.value = it }
                .onFailure { err ->
                    val msg = err.message.orEmpty()
                    if (msg.contains("401") || msg.contains("403") ||
                        msg.contains("invalid", ignoreCase = true) ||
                        msg.contains("expired", ignoreCase = true)
                    ) {
                        val refreshed = MuzoWorkos.refreshSession()
                        if (refreshed.isSuccess) {
                            MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                        } else {
                            logout()
                            MuzoWorkos.setProblem("Session invalid or expired. Please sign in with Muzo.")
                        }
                    }
                }
            privacyDeferred.await().onSuccess { _privacy.value = it }
            friendsDeferred.await().onSuccess { _friends.value = it }
            reqsDeferred.await().onSuccess { _friendRequests.value = it }
            convsDeferred.await().onSuccess { _conversations.value = it.conversations }
            _isLoading.value = false
        }
    }

    fun completeWorkosSignIn(result: WorkosCallbackResult, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = MuzoWorkos.completeSignIn(result)
            _isLoading.value = false
            res.onSuccess { user ->
                refreshAll()
                onResult(true, "Signed in as ${user.displayTitle}")
            }.onFailure { err ->
                onResult(false, err.message ?: "Muzo sign-in failed")
            }
        }
    }

    fun login(emailOrUsername: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = MuzoCloudClient.login(emailOrUsername, password)
            _isLoading.value = false
            res.onSuccess {
                refreshAll()
                onResult(true, "Signed in as ${it.user?.displayTitle ?: emailOrUsername}")
            }.onFailure {
                onResult(false, it.message ?: "Sign in failed")
            }
        }
    }

    fun forgotPassword(email: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = MuzoCloudClient.forgotPassword(email)
            _isLoading.value = false
            res.onSuccess { onResult(true, it) }
                .onFailure { onResult(false, it.message ?: "Failed to send reset link") }
        }
    }

    fun updatePrivacy(showStats: Boolean, shareActivity: Boolean, onError: (String) -> Unit) {
        val previous = _privacy.value
        _privacy.value = MuzoPrivacySettings(showStats, shareActivity)
        viewModelScope.launch {
            MuzoCloudClient.updatePrivacy(showStats, shareActivity)
                .onSuccess { _privacy.value = it }
                .onFailure {
                    _privacy.value = previous
                    onError(it.message ?: "Could not save privacy settings")
                }
        }
    }

    fun syncLocalLibraryToCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val (localHistory, bulkPlaylists) = withContext(Dispatchers.IO) {
                    val dao = MusicDatabase.getDatabase(getApplication()).playlistDao()
                    val history = dao.getAllHistoryEventsSync()
                        .filter { it.songId.isNotBlank() && it.title.isNotBlank() }
                        .map {
                            MuzoCloudSong(
                                videoId = it.songId,
                                title = it.title,
                                channelName = it.artist.takeIf { a -> a.isNotBlank() },
                                thumbnail = it.thumbnailUrl,
                                duration = (it.duration / 1000L).toInt().takeIf { d -> d > 0 }
                            )
                        }

                    val localPlaylists = dao.getAllPlaylists().first()
                    val playlists = localPlaylists.mapNotNull { pl ->
                        if (pl.title.isBlank()) return@mapNotNull null
                        val songs = dao.getSongsForPlaylist(pl.id).first()
                            .filter { it.songId.isNotBlank() && it.title.isNotBlank() }
                            .map { s ->
                                MuzoCloudSong(
                                    videoId = s.songId,
                                    title = s.title,
                                    channelName = s.artist.takeIf { a -> a.isNotBlank() },
                                    thumbnail = s.thumbnailUrl,
                                    duration = (s.duration / 1000L).toInt().takeIf { d -> d > 0 },
                                    albumName = s.album.takeIf { al -> al.isNotBlank() }
                                )
                            }
                        MuzoBulkPlaylistInput(
                            name = pl.title,
                            cover = pl.thumbnailUrl,
                            isPublic = false,
                            songs = songs
                        )
                    }
                    history to playlists
                }

                val hCount = if (localHistory.isNotEmpty()) {
                    MuzoCloudClient.bulkSyncHistory(localHistory).getOrThrow()
                } else 0
                val pCount = if (bulkPlaylists.isNotEmpty()) {
                    MuzoCloudClient.bulkSyncPlaylists(bulkPlaylists).getOrThrow()
                } else 0

                MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                _isSyncing.value = false
                onResult(true, "Synced $hCount plays and $pCount playlists to Muzo Cloud")
            } catch (e: Exception) {
                _isSyncing.value = false
                onResult(false, e.message ?: "Cloud sync failed")
            }
        }
    }

    fun togglePlaylistVisibility(identifier: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.togglePlaylistVisibility(identifier)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    onResult(msg)
                }
                .onFailure { onResult(it.message ?: "Failed to update visibility") }
        }
    }

    fun createPlaylist(
        name: String,
        description: String?,
        isPublic: Boolean,
        initialSongs: List<MuzoCloudSong> = emptyList(),
        onResult: (Boolean, String) -> Unit
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            onResult(false, "Please enter a playlist name")
            return
        }
        viewModelScope.launch {
            _isLoading.value = true
            MuzoCloudClient.createPlaylist(cleanName, description, isPublic, initialSongs)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    _isLoading.value = false
                    onResult(true, msg)
                }
                .onFailure {
                    _isLoading.value = false
                    onResult(false, it.message ?: "Could not create playlist")
                }
        }
    }

    fun addSongToPlaylist(
        playlist: MuzoCloudPlaylist,
        song: MuzoCloudSong,
        onResult: (String) -> Unit
    ) {
        viewModelScope.launch {
            MuzoCloudClient.addSongToPlaylist(playlist, song)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    onResult(msg)
                }
                .onFailure { onResult(it.message ?: "Could not add song") }
        }
    }

    fun renamePlaylist(
        identifier: String,
        name: String,
        description: String?,
        onResult: (Boolean, String) -> Unit
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            onResult(false, "Playlist name cannot be empty")
            return
        }
        viewModelScope.launch {
            MuzoCloudClient.renamePlaylist(identifier, cleanName, description)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    onResult(true, msg)
                }
                .onFailure { onResult(false, it.message ?: "Could not rename playlist") }
        }
    }

    fun deletePlaylist(identifier: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.deletePlaylist(identifier)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    onResult(true, msg)
                }
                .onFailure { onResult(false, it.message ?: "Could not delete playlist") }
        }
    }

    fun removeSongFromPlaylist(identifier: String, videoId: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.removeSongFromPlaylist(identifier, videoId)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    onResult(msg)
                }
                .onFailure { onResult(it.message ?: "Could not remove song") }
        }
    }

    fun searchUsers(query: String) {
        val clean = query.trim()
        if (clean.length < 2) {
            _userSearchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            MuzoCloudClient.searchUsers(clean)
                .onSuccess { _userSearchResults.value = it }
        }
    }

    fun searchPublicPlaylists(query: String, sort: String = "relevance") {
        viewModelScope.launch {
            _isLoading.value = true
            MuzoCloudClient.searchPublicPlaylists(query, sort)
                .onSuccess { _playlistSearchResults.value = it.results }
            _isLoading.value = false
        }
    }

    fun savePublicPlaylist(identifier: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.savePublicPlaylist(identifier)
                .onSuccess { msg ->
                    MuzoCloudClient.getUserData().onSuccess { _userData.value = it }
                    onResult(msg)
                }
                .onFailure { onResult(it.message ?: "Could not save playlist") }
        }
    }

    fun sendFriendRequest(usernameOrId: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.sendFriendRequest(usernameOrId)
                .onSuccess { status ->
                    refreshAll()
                    onResult(if (status == "friend") "You are now friends!" else "Friend request sent")
                }
                .onFailure { onResult(it.message ?: "Could not send request") }
        }
    }

    fun acceptFriendRequest(fromId: Long, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.acceptFriendRequest(fromId)
                .onSuccess {
                    refreshAll()
                    onResult("Friend request accepted")
                }
                .onFailure { onResult(it.message ?: "Failed to accept") }
        }
    }

    fun declineFriendRequest(fromId: Long, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.declineFriendRequest(fromId)
                .onSuccess {
                    refreshAll()
                    onResult("Request declined")
                }
                .onFailure { onResult(it.message ?: "Failed to decline") }
        }
    }

    fun unfriend(friendId: Long, onResult: (String) -> Unit) {
        viewModelScope.launch {
            MuzoCloudClient.unfriend(friendId)
                .onSuccess {
                    refreshAll()
                    onResult("Removed friend")
                }
                .onFailure { onResult(it.message ?: "Failed to remove friend") }
        }
    }

    fun loadPublicProfile(identifier: String) {
        viewModelScope.launch {
            MuzoCloudClient.getPublicProfile(identifier)
                .onSuccess { _selectedProfile.value = it }
        }
    }

    fun clearSelectedProfile() {
        _selectedProfile.value = null
    }

    fun toggleFollow(username: String, currentlyFollowing: Boolean, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val res = if (currentlyFollowing) MuzoCloudClient.unfollowUser(username) else MuzoCloudClient.followUser(username)
            res.onSuccess { nowFollowing ->
                loadPublicProfile(username)
                onResult(if (nowFollowing) "Following @$username" else "Unfollowed @$username")
            }.onFailure {
                onResult(it.message ?: "Follow action failed")
            }
        }
    }

    fun requestDeleteOtp(email: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = MuzoCloudClient.requestDeleteOtp(email, password)
            _isLoading.value = false
            res.onSuccess { onResult(true, it) }
                .onFailure { onResult(false, it.message ?: "Failed to send OTP") }
        }
    }

    fun verifyDeleteOtp(email: String, password: String, otp: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = MuzoCloudClient.verifyDeleteOtp(email, password, otp)
            _isLoading.value = false
            res.onSuccess {
                _deleteSummary.value = it.dataSummary
                onResult(true, it.message)
            }.onFailure {
                onResult(false, it.message ?: "Invalid OTP")
            }
        }
    }

    fun confirmDelete(email: String, otp: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            val res = MuzoCloudClient.confirmDelete(email, otp)
            _isLoading.value = false
            res.onSuccess {
                _deleteSummary.value = null
                _userData.value = null
                _friends.value = emptyList()
                onResult(true, it)
            }.onFailure {
                onResult(false, it.message ?: "Account deletion failed")
            }
        }
    }

    fun logout() {
        MuzoCloudClient.logout()
        _userData.value = null
        _friends.value = emptyList()
        _friendRequests.value = MuzoFriendRequestsResponse()
        _conversations.value = emptyList()
        _chatMessages.value = emptyMap()
        perFriendMessageFlows.values.forEach { it.value = emptyList() }
        _chatHasMore.value = emptyMap()
        _activeChatFriend.value = null
        _replyingTo.value = null
        _editingMessage.value = null
        clearWorldChatMemoryState()
    }

    override fun onCleared() {
        clearWorldChatMemoryState()
        super.onCleared()
    }

    private fun clearWorldChatMemoryState() {
        _isWorldChatOpen.value = false
        setWorldChatMessages(emptyList())
        _worldChatMeta.value = null
        _worldChatReplyingTo.value = null
        _worldChatNoticeBanner.value = null
        _worldChatCooldownUntilMs.value = 0L
        ChatMediaHelper.clearDecodedMediaCache()
    }

    // -------------------------------------------------------------------------
    // World Chat (Ephemeral, In-Memory, Zero Notifications)
    // -------------------------------------------------------------------------

    fun openWorldChat() {
        _activeChatFriend.value = null
        _isWorldChatOpen.value = true
        MuzoRealtimeClient.connectIfAuthenticated()
        refreshWorldChat()
    }

    fun closeWorldChat() {
        _isWorldChatOpen.value = false
        _worldChatReplyingTo.value = null
    }

    fun refreshWorldChat(onError: (String) -> Unit = {}) {
        if (!MuzoCloudClient.isLoggedIn.value) return
        viewModelScope.launch {
            _isLoadingWorldChat.value = true
            MuzoCloudClient.getWorldChatHistory()
                .onSuccess { resp ->
                    val merged = withContext(Dispatchers.Default) {
                        ChatMediaHelper.mergeWorldChatMessages(
                            existing = emptyList(),
                            incoming = resp.messages
                        )
                    }
                    setWorldChatMessages(merged)
                    _worldChatMeta.value = WorldChatMemoryInfo(
                        ttlHours = resp.ttlHours,
                        expiresAt = resp.expiresAt,
                        memoryBytes = resp.memoryBytes,
                        maxMemoryBytes = resp.maxMemoryBytes
                    )
                }
                .onFailure { onError(it.message ?: "Could not load World Chat") }
            _isLoadingWorldChat.value = false
        }
    }

    fun startWorldChatReply(message: MuzoWorldChatMessage) {
        _worldChatReplyingTo.value = message
    }

    fun clearWorldChatReply() {
        _worldChatReplyingTo.value = null
    }

    fun dismissWorldChatNotice() {
        _worldChatNoticeBanner.value = null
    }

    fun sendWorldChat(
        rawText: String,
        stagedMedia: StagedChatMedia?,
        onSent: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val now = System.currentTimeMillis()
        if (now < _worldChatCooldownUntilMs.value) {
            onError("Slow down a moment before sending again.")
            return
        }
        val text = rawText.trim().take(ChatMediaHelper.WORLD_CHAT_MAX_TEXT)
        if (text.isEmpty() && stagedMedia == null) return

        val reply = _worldChatReplyingTo.value
        viewModelScope.launch {
            var uploadedUrl: String? = null
            var uploadedType: String? = null

            if (stagedMedia != null) {
                _isUploadingChatMedia.value = true
                val prepared = ChatMediaHelper.readChatMediaFromUri(
                    context = getApplication(),
                    uri = stagedMedia.uri,
                    mimeHint = stagedMedia.mimeType
                )
                val uploadRes = prepared.fold(
                    onSuccess = { media ->
                        MuzoCloudClient.uploadChatMedia(media.bytes, media.fileName, media.mimeType)
                    },
                    onFailure = { Result.failure(it) }
                )
                _isUploadingChatMedia.value = false

                uploadRes.onSuccess { res ->
                    uploadedUrl = res.url
                    uploadedType = res.mediaType
                }.onFailure { err ->
                    onError(err.message ?: "Media upload failed")
                    return@launch
                }
            }

            _worldChatReplyingTo.value = null
            MuzoCloudClient.sendWorldChatMessage(
                text = text.ifEmpty { null },
                mediaUrl = uploadedUrl,
                mediaType = uploadedType,
                replyToId = reply?.id
            ).onSuccess { sent ->
                _worldChatCooldownUntilMs.value = System.currentTimeMillis() + ChatMediaHelper.WORLD_CHAT_RATE_LIMIT_MS
                setWorldChatMessages(
                    ChatMediaHelper.mergeWorldChatMessages(
                        existing = _worldChatMessages.value,
                        incoming = listOf(sent)
                    )
                )
                onSent()
            }.onFailure { err ->
                onError(err.message ?: "Could not send message")
            }
        }
    }

    fun toggleWorldChatReaction(
        messageId: String,
        rawEmoji: String,
        onError: (String) -> Unit = {}
    ) {
        val myId = currentUser.value?.id ?: 0L
        if (myId <= 0L) return
        val emoji = ChatMediaHelper.trimEmojiCodePoints(rawEmoji)
        val previous = _worldChatMessages.value

        setWorldChatMessages(
            previous.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(reactions = ChatMediaHelper.applyReactionToggle(msg.reactions, myId, emoji))
                } else msg
            }
        )

        viewModelScope.launch {
            MuzoCloudClient.toggleWorldChatReaction(messageId, emoji)
                .onSuccess { resp ->
                    setWorldChatMessages(
                        _worldChatMessages.value.map { msg ->
                            if (msg.id == resp.messageId) msg.copy(reactions = resp.reactions) else msg
                        }
                    )
                }
                .onFailure { err ->
                    setWorldChatMessages(previous)
                    onError(err.message ?: "Could not update reaction")
                }
        }
    }

    private fun handleWorldChatRealtimeEvent(event: RealtimeWorldChatEvent) {
        when (event) {
            is RealtimeWorldChatEvent.MessageAdded -> {
                setWorldChatMessages(
                    ChatMediaHelper.mergeWorldChatMessages(
                        existing = _worldChatMessages.value,
                        incoming = listOf(event.message)
                    )
                )
            }
            is RealtimeWorldChatEvent.ReactionUpdated -> {
                setWorldChatMessages(
                    _worldChatMessages.value.map { msg ->
                        if (msg.id == event.messageId) msg.copy(reactions = event.reactions) else msg
                    }
                )
            }
            is RealtimeWorldChatEvent.MediaCleared -> {
                setWorldChatMessages(ChatMediaHelper.clearWorldChatMedia(_worldChatMessages.value))
                ChatMediaHelper.clearDecodedMediaCache()
                _worldChatNoticeBanner.value = "Old media was cleared to free server memory."
            }
            is RealtimeWorldChatEvent.ChatCleared -> {
                setWorldChatMessages(emptyList())
                ChatMediaHelper.clearDecodedMediaCache()
                _worldChatReplyingTo.value = null
                _worldChatNoticeBanner.value = "World Chat was cleared to stay within memory limits."
            }
        }
    }

    // -------------------------------------------------------------------------
    // Realtime Chat & Presence
    // -------------------------------------------------------------------------

    fun openChat(friend: MuzoPublicUser) {
        _activeChatFriend.value = friend
        _replyingTo.value = null
        _editingMessage.value = null
        MuzoRealtimeClient.activeChatFriendId = friend.id
        MuzoChatNotificationManager.cancelForFriend(getApplication(), friend.id)

        MuzoRealtimeClient.connectIfAuthenticated()
        viewModelScope.launch {
            _isLoadingChat.value = true
            MuzoCloudClient.getFriendMessages(friend.id).onSuccess { resp ->
                val merged = mergeMessages(_chatMessages.value[friend.id].orEmpty(), resp.messages)
                setFriendMessages(friend.id, merged)
                _chatHasMore.value = _chatHasMore.value.toMutableMap().apply {
                    this[friend.id] = resp.hasMore
                }
                val upTo = resp.messages.lastOrNull()?.sentAt ?: System.currentTimeMillis()
                markRead(friend.id, upTo)
            }
            _isLoadingChat.value = false
        }
    }

    fun closeChat() {
        _activeChatFriend.value = null
        _replyingTo.value = null
        _editingMessage.value = null
        MuzoRealtimeClient.activeChatFriendId = null
    }

    fun loadOlderMessages(friendId: Long) {
        if (_isLoadingChat.value) return
        val oldestSeq = _chatMessages.value[friendId]?.firstOrNull()?.seq ?: return
        viewModelScope.launch {
            _isLoadingChat.value = true
            MuzoCloudClient.getFriendMessages(friendId, before = oldestSeq, limit = 50).onSuccess { resp ->
                val merged = mergeMessages(resp.messages, _chatMessages.value[friendId].orEmpty())
                setFriendMessages(friendId, merged)
                _chatHasMore.value = _chatHasMore.value.toMutableMap().apply {
                    this[friendId] = resp.hasMore
                }
            }
            _isLoadingChat.value = false
        }
    }

    fun startReply(message: MuzoChatMessage) {
        _editingMessage.value = null
        _replyingTo.value = message
    }

    fun clearReply() {
        _replyingTo.value = null
    }

    fun startEditing(message: MuzoChatMessage) {
        _replyingTo.value = null
        _editingMessage.value = message
    }

    fun clearEditing() {
        _editingMessage.value = null
    }

    fun onChatInputChanged(friendId: Long, text: String) {
        if (text.isNotBlank()) {
            MuzoRealtimeClient.sendTyping(friendId)
        }
    }

    fun sendChatText(friendId: Long, rawText: String, onError: (String) -> Unit = {}) {
        sendChatWithMedia(friendId, rawText, stagedMedia = null, onError = onError)
    }

    fun sendChatWithMedia(
        friendId: Long,
        rawText: String,
        stagedMedia: StagedChatMedia?,
        onSent: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val text = rawText.trim()
        if ((text.isEmpty() && stagedMedia == null) || text.length > 2000) return
        val editing = _editingMessage.value
        if (editing != null && stagedMedia == null) {
            _editingMessage.value = null
            viewModelScope.launch {
                val res = MuzoRealtimeClient.editChatMessage(editing.id, text)
                    .recoverCatching { MuzoCloudClient.editMessage(friendId, editing.id, text).getOrThrow() }
                res.onSuccess { updated ->
                    upsertMessage(friendId, updated)
                    onSent()
                }.onFailure { onError(it.message ?: "Could not edit message") }
            }
            return
        }

        val reply = _replyingTo.value
        val clientId = "sf-${UUID.randomUUID().toString().take(12)}"

        viewModelScope.launch {
            var uploadedUrl: String? = null
            var uploadedType: String? = null
            if (stagedMedia != null) {
                _isUploadingChatMedia.value = true
                val prepared = ChatMediaHelper.readChatMediaFromUri(
                    context = getApplication(),
                    uri = stagedMedia.uri,
                    mimeHint = stagedMedia.mimeType
                )
                val uploadRes = prepared.fold(
                    onSuccess = { media ->
                        MuzoCloudClient.uploadChatMedia(media.bytes, media.fileName, media.mimeType)
                    },
                    onFailure = { Result.failure(it) }
                )
                _isUploadingChatMedia.value = false
                uploadRes.onSuccess { res ->
                    uploadedUrl = res.url
                    uploadedType = res.mediaType
                }.onFailure { err ->
                    onError(err.message ?: "Media upload failed")
                    return@launch
                }
            }

            _replyingTo.value = null
            val res = MuzoRealtimeClient.sendChatMessage(
                toUserId = friendId,
                text = text,
                clientId = clientId,
                replyToId = reply?.id,
                mediaUrl = uploadedUrl,
                mediaType = uploadedType
            ).recoverCatching {
                MuzoCloudClient.sendMessage(
                    friendId = friendId,
                    text = text,
                    clientId = clientId,
                    replyToId = reply?.id,
                    mediaUrl = uploadedUrl,
                    mediaType = uploadedType
                ).getOrThrow()
            }
            res.onSuccess { sent ->
                upsertMessage(friendId, sent)
                onSent()
            }.onFailure { onError(it.message ?: "Could not send message") }
        }
    }

    fun deleteChatMessage(friendId: Long, messageId: String, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            val res = MuzoRealtimeClient.deleteChatMessage(messageId)
                .recoverCatching { MuzoCloudClient.deleteMessage(friendId, messageId).getOrThrow() }
            res.onSuccess { tombstone -> upsertMessage(friendId, tombstone) }
                .onFailure { onError(it.message ?: "Could not delete message") }
        }
    }

    private fun markRead(friendId: Long, upTo: Long) {
        if (MuzoRealtimeClient.connectionState.value == WsConnectionState.CONNECTED) {
            MuzoRealtimeClient.sendChatRead(friendId, upTo)
        } else {
            viewModelScope.launch { MuzoCloudClient.markMessagesRead(friendId, upTo) }
        }
        _conversations.value = _conversations.value.map {
            if (it.friendId == friendId) it.copy(unread = 0) else it
        }
    }

    private fun handleRealtimeEvent(event: RealtimeChatEvent) {
        val myId = currentUser.value?.id ?: 0L
        when (event) {
            is RealtimeChatEvent.MessageReceived -> {
                val peerId = event.message.from
                upsertMessage(peerId, event.message, event.fromUser)
                if (_activeChatFriend.value?.id == peerId) {
                    markRead(peerId, event.message.sentAt)
                }
            }
            is RealtimeChatEvent.MessageEcho -> {
                upsertMessage(event.message.to, event.message)
            }
            is RealtimeChatEvent.MessageUpdated -> {
                val peerId = if (event.message.from == myId) event.message.to else event.message.from
                upsertMessage(peerId, event.message)
            }
            is RealtimeChatEvent.MessagesSynced -> {
                val grouped = event.messages.groupBy { msg -> if (msg.from == myId) msg.to else msg.from }
                grouped.forEach { (peerId, synced) ->
                    val merged = mergeMessages(_chatMessages.value[peerId].orEmpty(), synced)
                    setFriendMessages(peerId, merged)
                    merged.lastOrNull()?.let { latest -> updateConversationPreview(peerId, latest) }
                }
            }
            is RealtimeChatEvent.FriendEvent -> {
                viewModelScope.launch {
                    MuzoCloudClient.getFriends().onSuccess { _friends.value = it }
                    MuzoCloudClient.getFriendRequests().onSuccess { _friendRequests.value = it }
                }
            }
            is RealtimeChatEvent.ChatSeen -> Unit
        }
    }

    private fun upsertMessage(friendId: Long, message: MuzoChatMessage, friendUser: MuzoPublicUser? = null) {
        val merged = mergeMessages(_chatMessages.value[friendId].orEmpty(), listOf(message))
        setFriendMessages(friendId, merged)
        updateConversationPreview(friendId, message, friendUser)
    }

    private fun updateConversationPreview(friendId: Long, message: MuzoChatMessage, friendUser: MuzoPublicUser? = null) {
        val existingConvs = _conversations.value.toMutableList()
        val idx = existingConvs.indexOfFirst { it.friendId == friendId }
        val resolvedFriend = friendUser
            ?: existingConvs.getOrNull(idx)?.friend
            ?: _friends.value.firstOrNull { it.user.id == friendId || it.userId == friendId }?.user
        val unread = if (_activeChatFriend.value?.id == friendId || message.from == currentUser.value?.id) {
            0
        } else {
            MuzoRealtimeClient.unreadCounts.value[friendId] ?: (existingConvs.getOrNull(idx)?.unread ?: 0) + 1
        }
        val updatedConv = MuzoChatConversation(
            friendId = friendId,
            last = message,
            unread = unread,
            friend = resolvedFriend
        )
        if (idx >= 0) {
            existingConvs.removeAt(idx)
        }
        existingConvs.add(0, updatedConv)
        _conversations.value = existingConvs
    }

    private fun mergeMessages(existing: List<MuzoChatMessage>, incoming: List<MuzoChatMessage>): List<MuzoChatMessage> {
        if (incoming.isEmpty()) return existing
        if (existing.isEmpty() && incoming.size == 1) return incoming
        if (incoming.size == 1) {
            val msg = incoming[0]
            val existingIdx = existing.indexOfFirst { it.id == msg.id }
            if (existingIdx >= 0) {
                val cur = existing[existingIdx]
                if (cur.seq == msg.seq && cur.sentAt == msg.sentAt) {
                    return existing.toMutableList().apply { set(existingIdx, msg) }
                }
            } else {
                val last = existing.last()
                if (msg.seq > last.seq || (msg.seq == last.seq && msg.sentAt >= last.sentAt)) {
                    return existing + msg
                }
            }
        }
        val byId = LinkedHashMap<String, MuzoChatMessage>(existing.size + incoming.size)
        existing.forEach { byId[it.id] = it }
        incoming.forEach { byId[it.id] = it }
        return byId.values.sortedWith(compareBy<MuzoChatMessage> { it.seq }.thenBy { it.sentAt })
    }
}
