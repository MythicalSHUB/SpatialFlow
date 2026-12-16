package com.codetrio.spatialflow.telegram

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

data class TelegramBot(
    val id: String,
    val username: String,
    val chatId: Long,
    val title: String,
    val addedAtMs: Long,
    val photoMinithumbnail: ByteArray? = null,
) {
    val displayHandle: String
        get() = "@$username"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TelegramBot) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

object TelegramBotCodec {
    private const val KEY_ID = "id"
    private const val KEY_USERNAME = "username"
    private const val KEY_CHAT_ID = "chatId"
    private const val KEY_TITLE = "title"
    private const val KEY_ADDED_AT = "addedAtMs"
    private const val KEY_PHOTO_MINI = "photoMini"

    fun encode(bots: List<TelegramBot>): String {
        val arr = JSONArray()
        for (bot in bots) {
            arr.put(
                JSONObject().apply {
                    put(KEY_ID, bot.id)
                    put(KEY_USERNAME, bot.username)
                    put(KEY_CHAT_ID, bot.chatId)
                    put(KEY_TITLE, bot.title)
                    put(KEY_ADDED_AT, bot.addedAtMs)
                    bot.photoMinithumbnail?.let {
                        put(KEY_PHOTO_MINI, Base64.getEncoder().encodeToString(it))
                    }
                },
            )
        }
        return arr.toString()
    }

    fun decode(raw: String): List<TelegramBot> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val photoMini =
                    obj.optString(KEY_PHOTO_MINI).takeIf { it.isNotBlank() }?.let {
                        runCatching { Base64.getDecoder().decode(it) }.getOrNull()
                    }
                TelegramBot(
                    id = obj.optString(KEY_ID).ifBlank { UUID.randomUUID().toString() },
                    username = obj.optString(KEY_USERNAME).trim(),
                    chatId = obj.optLong(KEY_CHAT_ID, 0L),
                    title = obj.optString(KEY_TITLE).ifBlank { "" },
                    addedAtMs = obj.optLong(KEY_ADDED_AT, 0L),
                    photoMinithumbnail = photoMini,
                )
            }.filter { it.username.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}

fun parseBotUsername(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val stripped = when {
        trimmed.startsWith("https://t.me/") -> trimmed.removePrefix("https://t.me/")
        trimmed.startsWith("http://t.me/") -> trimmed.removePrefix("http://t.me/")
        trimmed.startsWith("t.me/") -> trimmed.removePrefix("t.me/")
        trimmed.startsWith("tg://resolve?domain=") -> trimmed.removePrefix("tg://resolve?domain=")
        trimmed.startsWith("@") -> trimmed.removePrefix("@")
        else -> trimmed
    }.substringBefore('/').substringBefore('?').trim()

    val valid = stripped.isNotEmpty() &&
        stripped.length in 5..32 &&
        stripped.all { it.isLetterOrDigit() || it == '_' } &&
        stripped.endsWith("bot", ignoreCase = true)
    return if (valid) stripped else null
}
