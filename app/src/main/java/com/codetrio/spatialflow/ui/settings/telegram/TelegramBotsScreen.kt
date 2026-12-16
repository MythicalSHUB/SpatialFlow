@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.telegram

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.content.Context
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.telegram.TelegramBot
import com.codetrio.spatialflow.telegram.TelegramBotClient
import com.codetrio.spatialflow.telegram.TelegramBotCodec
import com.codetrio.spatialflow.telegram.parseBotUsername
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsGroupCard
import com.codetrio.spatialflow.ui.settings.SettingsHeader
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import com.codetrio.spatialflow.ui.settings.getSettingsSegmentedShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private val TelegramBlue = Color(0xFF2AABEE)

private data class RecommendedBot(
    val username: String,
    val title: String,
    val description: String,
)

private val RecommendedBots = listOf(
    RecommendedBot(
        username = "lossless_music_bot",
        title = "Lossless Music Bot",
        description = "High-Res FLAC & ALAC audio queries with direct quality choice",
    ),
    RecommendedBot(
        username = "deezload2bot",
        title = "DeezLoad Bot",
        description = "FLAC & 320kbps search from streaming links",
    ),
    RecommendedBot(
        username = "vkmusic_bot",
        title = "VK Music Bot",
        description = "Large audio catalogue with track and artist discovery",
    ),
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TelegramBotsScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var botsList by remember { mutableStateOf<List<TelegramBot>>(emptyList()) }
    var autoForward by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val (decodedBots, savedAutoForward) = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString("telegram_bots", "").orEmpty()
            val decoded = TelegramBotCodec.decode(raw)
            val forward = prefs.getBoolean("telegram_bot_forward_to_channel", true)
            decoded to forward
        }
        botsList = decodedBots
        autoForward = savedAutoForward
    }

    var newBotInput by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var pendingDeleteBot by remember { mutableStateOf<TelegramBot?>(null) }

    fun persistBots(updated: List<TelegramBot>) {
        botsList = updated
        coroutineScope.launch(Dispatchers.IO) {
            val encoded = TelegramBotCodec.encode(updated)
            context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
                .edit { putString("telegram_bots", encoded) }
        }
    }

    fun addBot(rawInput: String) {
        val username = parseBotUsername(rawInput) ?: run {
            SnackbarController.showMessage("Invalid bot username or link")
            return
        }
        if (botsList.any { it.username.equals(username, ignoreCase = true) }) {
            SnackbarController.showMessage("@$username is already in your bots list")
            return
        }

        adding = true
        coroutineScope.launch {
            val botInfo = TelegramBotClient.resolveBot(username)
            adding = false
            if (botInfo == null) {
                SnackbarController.showMessage("Could not resolve @$username. Make sure the bot exists.")
                return@launch
            }
            val title = botInfo.firstName.takeIf { it.isNotBlank() } ?: "@$username"
            val photo = TelegramBotClient.resolveBotPhoto(username)
            val bot = TelegramBot(
                id = UUID.randomUUID().toString(),
                username = username,
                chatId = botInfo.chatId,
                title = title,
                addedAtMs = System.currentTimeMillis(),
                photoMinithumbnail = photo,
            )
            persistBots(botsList + bot)
            newBotInput = ""
            SnackbarController.showMessage("Added $title!")
        }
    }

    if (pendingDeleteBot != null) {
        val bot = pendingDeleteBot!!
        AlertDialog(
            onDismissRequest = { pendingDeleteBot = null },
            title = { Text("Remove @${bot.username}?") },
            text = { Text("This will remove ${bot.title} from your saved music bots list.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        persistBots(botsList.filterNot { it.id == bot.id })
                        pendingDeleteBot = null
                        SnackbarController.showMessage("Bot removed")
                    },
                    shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBot = null }, shapes = ExpressiveButtonTokens.shapes()) {
                    Text("Cancel")
                }
            },
        )
    }

    SettingsScaffold(
        title = "Music Bots",
        onBack = { navController.navigateUp() },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ── Add Custom Bot Card ───────────────────────────────────────────
            item(key = "add_bot_header", contentType = "header") {
                SettingsHeader("Add Music Bot")
            }
            item(key = "add_bot_card", contentType = "add_bot_card") {
                SettingsCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Paste a bot's @username or t.me/ link to start streaming lossless tracks and selecting quality.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = newBotInput,
                                onValueChange = { newBotInput = it },
                                placeholder = { Text("@bot_username or t.me/...") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            )

                            Button(
                                onClick = { addBot(newBotInput) },
                                enabled = newBotInput.isNotBlank() && !adding,
                                colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                if (adding) {
                                    LoadingIndicator(modifier = Modifier.size(16.dp), color = Color.White)
                                } else {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add")
                                }
                            }
                        }
                    }
                }
            }

            // ── Saved Bots List ───────────────────────────────────────────────
            item(key = "saved_bots_header", contentType = "header") {
                SettingsHeader("Saved Bots (${botsList.size})")
            }
            if (botsList.isEmpty()) {
                item(key = "saved_bots_empty", contentType = "empty_card") {
                    SettingsCard {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SmartToy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = "No music bots added yet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = botsList,
                    key = { _, bot -> bot.id },
                    contentType = { _, _ -> "saved_bot_row" },
                ) { index, bot ->
                    Surface(
                        shape = getSettingsSegmentedShape(index, botsList.size),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    navController.navigate("telegram_bot_chat/${bot.id}")
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TelegramChatAvatar(
                                photoMinithumbnail = bot.photoMinithumbnail,
                                photoChatId = bot.chatId,
                                size = 46.dp,
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bot.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "@${bot.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TelegramBlue,
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    navController.navigate("telegram_bot_chat/${bot.id}")
                                },
                                shapes = ExpressiveButtonTokens.shapes()) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Chat")
                            }

                            IconButton(onClick = { pendingDeleteBot = bot }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove bot",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // ── Recommended Bots Suggestions ──────────────────────────────────
            item(key = "recommended_bots_header", contentType = "header") {
                SettingsHeader("Recommended Music Bots")
            }
            itemsIndexed(
                items = RecommendedBots,
                key = { _, rec -> rec.username },
                contentType = { _, _ -> "recommended_bot_row" },
            ) { index, rec ->
                val isAlreadyAdded = remember(botsList, rec.username) {
                    botsList.any { it.username.equals(rec.username, ignoreCase = true) }
                }
                Surface(
                    shape = getSettingsSegmentedShape(index, RecommendedBots.size),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TelegramBlue.copy(alpha = 0.12f),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.SmartToy,
                                    contentDescription = null,
                                    tint = TelegramBlue,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rec.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = rec.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (isAlreadyAdded) {
                            Text(
                                text = "Added",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF57F287),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        } else {
                            OutlinedButton(
                                onClick = { addBot(rec.username) },
                                enabled = !adding,
                                shapes = ExpressiveButtonTokens.shapes()) {
                                Text("Add")
                            }
                        }
                    }
                }
            }

            // ── Auto-Forward Preference ───────────────────────────────────────
            item(key = "automation_header", contentType = "header") {
                SettingsHeader("Automation")
            }
            item(key = "automation_group", contentType = "settings_group") {
                val automationItems = remember(autoForward) {
                    listOf<@Composable () -> Unit>(
                        {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Sync,
                                            contentDescription = null,
                                            tint = TelegramBlue,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = "Auto-forward to Saved Channel",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        text = "Automatically forward songs downloaded from music bots to your saved Telegram channel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = autoForward,
                                    onCheckedChange = { checked ->
                                        autoForward = checked
                                        coroutineScope.launch(Dispatchers.IO) {
                                            context.getSharedPreferences("telegram_prefs", Context.MODE_PRIVATE)
                                                .edit { putBoolean("telegram_bot_forward_to_channel", checked) }
                                        }
                                    },
                                )
                            }
                        }
                    )
                }
                SettingsGroupCard(automationItems)
            }
        }
    }
}
