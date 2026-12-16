@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.codetrio.spatialflow.ui.settings.telegram

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.service.AudioPlaybackService
import com.codetrio.spatialflow.telegram.BotReply
import com.codetrio.spatialflow.telegram.TelegramBot
import com.codetrio.spatialflow.telegram.TelegramBotClient
import com.codetrio.spatialflow.telegram.TelegramClient
import com.codetrio.spatialflow.telegram.TelegramBotCodec
import com.codetrio.spatialflow.telegram.TelegramBotCommand
import com.codetrio.spatialflow.telegram.TelegramBotPrompt
import com.codetrio.spatialflow.telegram.TelegramBotPromptButton
import com.codetrio.spatialflow.telegram.TelegramChannelSync
import com.codetrio.spatialflow.telegram.TelegramTrack
import com.codetrio.spatialflow.telegram.toFormatTag
import com.codetrio.spatialflow.telegram.toSongItem
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TelegramBlue = Color(0xFF2AABEE)

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TelegramBotChatScreen(
    botId: String,
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var resolvedBot by remember(botId) { mutableStateOf<TelegramBot?>(null) }
    var isBotLoaded by remember(botId) { mutableStateOf(false) }

    LaunchedEffect(botId) {
        val loaded = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
            val rawBots = prefs.getString("telegram_bots", "").orEmpty()
            TelegramBotCodec.decode(rawBots).find { it.id == botId }
        }
        resolvedBot = loaded
        isBotLoaded = true
    }

    var songInput by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var noReply by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf<List<TelegramTrack>>(emptyList()) }
    var pendingPrompt by remember { mutableStateOf<TelegramBotPrompt?>(null) }
    var pendingChoiceText by remember { mutableStateOf<String?>(null) }

    var botCommands by remember { mutableStateOf<List<TelegramBotCommand>>(emptyList()) }
    var showCommandMenu by remember { mutableStateOf(false) }

    if (!isBotLoaded) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator(color = TelegramBlue)
        }
        return
    }

    val bot = resolvedBot
    if (bot == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = { navController.navigateUp() }, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Bot not found — Tap to go back")
            }
        }
        return
    }

    LaunchedEffect(bot.chatId) {
        if (bot.chatId != 0L) {
            botCommands = TelegramBotClient.fetchBotCommands(bot.chatId)
        }
    }

    suspend fun collectAndApply(chatId: Long, afterMessageId: Long) {
        val replies = TelegramBotClient.collectBotReplies(chatId, afterMessageId)
        val newTracks = replies.filterIsInstance<BotReply.Track>().map { it.track }
        val latestPrompt = replies.filterIsInstance<BotReply.Prompt>().lastOrNull()?.prompt

        if (newTracks.isNotEmpty()) {
            noReply = false
            pendingPrompt = null
            tracks = newTracks
        } else if (latestPrompt != null) {
            pendingPrompt = latestPrompt
        } else {
            if (pendingPrompt == null && tracks.isEmpty()) {
                noReply = true
            }
        }
    }

    fun sendMessage(text: String) {
        val message = text.trim()
        if (message.isBlank() || sending) return
        sending = true
        noReply = false
        tracks = emptyList()
        pendingPrompt = null
        pendingChoiceText = null
        keyboardController?.hide()

        coroutineScope.launch {
            val activeChatId = if (bot.chatId != 0L) bot.chatId else {
                TelegramBotClient.resolveBot(bot.username)?.chatId ?: 0L
            }
            if (activeChatId == 0L) {
                sending = false
                SnackbarController.showMessage("Could not resolve bot chat")
                return@launch
            }

            val sentId = runCatching {
                TelegramBotClient.sendTextMessage(activeChatId, message)
            }.getOrElse { e ->
                sending = false
                SnackbarController.showMessage("Failed to send: ${e.message}")
                return@launch
            }

            collectAndApply(activeChatId, sentId)
            sending = false
            songInput = ""
        }
    }

    fun choosePromptOption(button: TelegramBotPromptButton) {
        val prompt = pendingPrompt ?: return
        if (button.callbackData == null) {
            button.url?.let { url ->
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            }
            return
        }
        if (sending) return
        sending = true
        pendingChoiceText = button.text
        coroutineScope.launch {
            if (prompt.isCancelButton(button)) {
                pendingPrompt = null
                pendingChoiceText = null
                sending = false
                return@launch
            }

            TelegramBotClient.clickInlineButton(
                chatId = prompt.chatId,
                messageId = prompt.messageId,
                callbackData = button.callbackData,
            )

            collectAndApply(prompt.chatId, prompt.messageId)
            pendingChoiceText = null
            sending = false
        }
    }

    fun playTrack(track: TelegramTrack) {
        val song = track.toSongItem(bot.title)
        AudioPlaybackService.currentInstance?.let { service ->
            service.setServicePlaylist(listOf(song), 0)
            service.playSongAtIndex(0)
            SnackbarController.showMessage("Playing: ${song.title}")
        }
    }

    fun playAllTracks() {
        if (tracks.isEmpty()) return
        val songs = tracks.map { it.toSongItem(bot.title) }
        AudioPlaybackService.currentInstance?.let { service ->
            service.setServicePlaylist(songs, 0)
            service.playSongAtIndex(0)
            SnackbarController.showMessage("Playing queue with ${songs.size} tracks")
        }
    }

    fun addToPlaylist(track: TelegramTrack) {
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                val playlistId = TelegramChannelSync.ensurePlaylist(context, bot.chatId, "${bot.title} Tracks")
                val db = com.codetrio.spatialflow.data.db.MusicDatabase.getDatabase(context)
                val dao = db.playlistDao()
                val meta = track.lookupMetadata
                val artwork = TelegramClient.cacheArtwork(
                    uniqueKey = track.fileUniqueId.ifEmpty { "${track.chatId}-${track.messageId}" },
                    data = track.albumCoverMinithumbnail,
                )
                dao.insertPlaylistSong(
                    com.codetrio.spatialflow.data.db.PlaylistSongEntity(
                        playlistId = playlistId,
                        songId = track.mediaId,
                        title = meta.title,
                        artist = meta.artist ?: bot.title,
                        album = bot.title,
                        duration = track.durationSeconds * 1000L,
                        thumbnailUrl = artwork,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
            }
            SnackbarController.showMessage("Added to \"${bot.title} Tracks\" playlist")
        }
    }

    SettingsScaffold(
        title = bot.title,
        onBack = { navController.navigateUp() },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
        ) {
            // ── Messages / Audio Results / Interactive Buttons Area ───────────
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Bot Header Card
                item(key = "bot_header", contentType = "bot_header") {
                    SettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TelegramChatAvatar(
                                photoMinithumbnail = bot.photoMinithumbnail,
                                photoChatId = bot.chatId,
                                size = 48.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bot.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "@${bot.username} • Music Search & Streaming Bot",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TelegramBlue,
                                )
                            }
                        }
                    }
                }

                // Interactive Quality Prompt / Options
                if (pendingPrompt != null) {
                    val prompt = pendingPrompt!!
                    item(key = "pending_prompt", contentType = "prompt_card") {
                        SettingsCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = prompt.text.ifBlank { "Select Audio Format / Quality:" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    for (button in prompt.allButtons) {
                                        FilledTonalButton(
                                            onClick = { choosePromptOption(button) },
                                            enabled = !sending,
                                            shapes = ExpressiveButtonTokens.shapes()) {
                                            Text(button.text)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Loading State
                if (sending) {
                    item(key = "loading_state", contentType = "loading_indicator") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LoadingIndicator(color = TelegramBlue)
                                Text(
                                    text = if (pendingChoiceText != null) {
                                        "Requesting $pendingChoiceText from bot..."
                                    } else {
                                        "Contacting @${bot.username}..."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // No Reply / Timeout
                if (noReply && !sending) {
                    item(key = "no_reply", contentType = "no_reply_card") {
                        SettingsCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "No audio reply received",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "The bot did not reply with audio in time. Try a different query, direct song link, or send /start.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Tracks List
                if (tracks.isNotEmpty()) {
                    item(key = "tracks_header", contentType = "tracks_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Found Tracks (${tracks.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            if (tracks.size > 1) {
                                Button(
                                    onClick = ::playAllTracks,
                                    colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play All")
                                }
                            }
                        }
                    }

                    items(
                        items = tracks,
                        key = { "${it.chatId}-${it.messageId}" },
                        contentType = { "bot_track" },
                    ) { track ->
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

                        SettingsCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { playTrack(track) }
                                    .padding(16.dp),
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
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val performer = track.lookupMetadata.artist ?: bot.title
                                    val sizeMb = String.format(java.util.Locale.US, "%.1f MB", track.sizeBytes / (1024f * 1024f))
                                    Text(
                                        text = "$performer • ${track.toFormatTag()} • $sizeMb",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                IconButton(onClick = { addToPlaylist(track) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlaylistAdd,
                                        contentDescription = "Add to playlist",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Command Menu Dropdown ─────────────────────────────────────────
            if (botCommands.isNotEmpty()) {
                DropdownMenu(
                    expanded = showCommandMenu,
                    onDismissRequest = { showCommandMenu = false },
                ) {
                    botCommands.forEach { cmd ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text("/${cmd.command}", fontWeight = FontWeight.Bold)
                                    if (cmd.description.isNotBlank()) {
                                        Text(cmd.description, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            },
                            onClick = {
                                showCommandMenu = false
                                sendMessage("/${cmd.command}")
                            },
                        )
                    }
                }
            }

            // ── Chat Input Bar ────────────────────────────────────────────────
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (botCommands.isNotEmpty()) {
                        IconButton(onClick = { showCommandMenu = true }, shapes = ExpressiveButtonTokens.iconShapes()) {
                            Icon(
                                imageVector = Icons.Rounded.MenuBook,
                                contentDescription = "Bot commands",
                                tint = TelegramBlue,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = songInput,
                        onValueChange = { songInput = it },
                        placeholder = { Text("Paste song link or query...") },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendMessage(songInput) }),
                        modifier = Modifier.weight(1f),
                    )

                    IconButton(
                        onClick = { sendMessage(songInput) },
                        enabled = songInput.isNotBlank() && !sending,
                        shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (songInput.isNotBlank() && !sending) TelegramBlue else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }
    }
}
