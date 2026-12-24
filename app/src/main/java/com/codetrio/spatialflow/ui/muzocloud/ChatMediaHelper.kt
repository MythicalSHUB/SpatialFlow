package com.codetrio.spatialflow.ui.muzocloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import android.webkit.MimeTypeMap
import com.codetrio.spatialflow.data.muzocloud.ChatMediaResult
import com.codetrio.spatialflow.data.muzocloud.MuzoWorldChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayOutputStream
import java.net.URLEncoder

data class PreparedChatMedia(
    val bytes: ByteArray,
    val fileName: String,
    val mimeType: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedChatMedia) return false
        return bytes.contentEquals(other.bytes) && fileName == other.fileName && mimeType == other.mimeType
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        return result
    }
}

data class StagedChatMedia(
    val uri: Uri,
    val mimeType: String? = null
)

object ChatMediaHelper {
    const val WORLD_CHAT_MAX_TEXT = 500
    const val WORLD_CHAT_MAX_MESSAGES = 500
    const val WORLD_CHAT_MAX_MEDIA_BYTES = 2 * 1024 * 1024 // 2 MB
    const val WORLD_CHAT_MAX_MEDIA_TYPE_LEN = 64
    const val WORLD_CHAT_REPLY_PREVIEW_MAX = 120
    const val WORLD_CHAT_RATE_LIMIT_MS = 1000L
    const val WORLD_CHAT_MAX_REACTION_CODEPOINTS = 8

    val supportedMimeTypes = arrayOf("image/gif", "image/webp", "image/png", "image/jpeg", "image/*")

    private val whitespaceRegex = Regex("\\s+")
    private const val MAX_DECODED_DATA_IMAGE_CACHE_BYTES = 8 * 1024 * 1024

    // Strictly in-memory LRU cache for decoded data:image/ payloads (zero disk persistence).
    private val decodedDataImageCache = object : LruCache<String, ByteArray>(MAX_DECODED_DATA_IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size.coerceAtLeast(1)
    }

    suspend fun decodeDataImageBytes(dataUrl: String): ByteArray? = withContext(Dispatchers.Default) {
        if (!dataUrl.startsWith("data:image/", ignoreCase = true)) return@withContext null
        val base64Part = dataUrl.substringAfter("base64,", "")
        if (base64Part.isBlank()) return@withContext null
        val cacheKey = "${dataUrl.length}:${dataUrl.hashCode()}:${base64Part.take(16)}:${base64Part.takeLast(16)}"
        decodedDataImageCache.get(cacheKey)?.let { return@withContext it }
        val decoded = runCatching { Base64.decode(base64Part, Base64.DEFAULT) }.getOrNull() ?: return@withContext null
        if (decoded.size <= WORLD_CHAT_MAX_MEDIA_BYTES) {
            decodedDataImageCache.put(cacheKey, decoded)
        }
        decoded
    }

    fun clearDecodedMediaCache() {
        decodedDataImageCache.evictAll()
    }

    /** Accepts only https:// or data:image/ URLs whose UTF-8 byte length stays within 2 MB. */
    fun isAllowedMediaUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim()
        if (url.isEmpty()) return false
        val schemeOk = url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("data:image/", ignoreCase = true)
        if (!schemeOk) return false
        return url.toByteArray(Charsets.UTF_8).size <= WORLD_CHAT_MAX_MEDIA_BYTES
    }

    fun isGifMimeOrUrl(mediaType: String?, mediaUrl: String?): Boolean {
        if (mediaType?.contains("gif", ignoreCase = true) == true) return true
        if (mediaUrl?.startsWith("data:image/gif", ignoreCase = true) == true) return true
        val pathOnly = mediaUrl?.substringBefore('?')?.substringBefore('#').orEmpty()
        return pathOnly.endsWith(".gif", ignoreCase = true)
    }

    fun trimEmojiCodePoints(raw: String, maxCodePoints: Int = WORLD_CHAT_MAX_REACTION_CODEPOINTS): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val count = trimmed.codePointCount(0, trimmed.length)
        if (count <= maxCodePoints) return trimmed
        val endIdx = trimmed.offsetByCodePoints(0, maxCodePoints)
        return trimmed.substring(0, endIdx)
    }

    fun collapseReplyPreview(
        text: String,
        mediaUrl: String? = null,
        mediaType: String? = null,
        maxLen: Int = WORLD_CHAT_REPLY_PREVIEW_MAX
    ): String {
        val cleaned = SharedSongPayload.previewText(text)
            .replace(whitespaceRegex, " ")
            .trim()
        if (cleaned.isEmpty()) {
            return if (!mediaUrl.isNullOrBlank()) {
                if (isGifMimeOrUrl(mediaType, mediaUrl)) "[GIF]" else "[Image]"
            } else {
                ""
            }
        }
        return if (cleaned.length <= maxLen) cleaned else cleaned.take((maxLen - 1).coerceAtLeast(1)) + "…"
    }

    /** Encodes a shared song payload compactly so it fits within World Chat's 500-char limit. */
    fun encodeSongPayloadCompact(payload: SharedSongPayload, maxLen: Int = WORLD_CHAT_MAX_TEXT): String {
        val full = payload.encode()
        if (full.length <= maxLen) return full

        val q: (String) -> String = { s -> URLEncoder.encode(s, "UTF-8") }
        val shortTitle = payload.title.ifBlank { "Shared Track" }.take(64)
        val shortArtist = payload.artist.take(48)
        val compact = buildString {
            append("🎵 ")
            append(shortTitle)
            if (shortArtist.isNotBlank()) {
                append(" — ")
                append(shortArtist)
            }
            append("\nmuzo:song?k=").append(q("yt:${payload.videoId}"))
            append("&t=").append(q(shortTitle))
            append("&a=").append(q(shortArtist))
            if (payload.durationMs > 0L) append("&d=").append(payload.durationMs)
            append("&v=0")
        }
        if (compact.length <= maxLen) return compact

        val minimal = "muzo:song?k=${q("yt:${payload.videoId}")}&t=${q(shortTitle.take(40))}&a=${q(shortArtist.take(30))}"
        return minimal.take(maxLen)
    }

    /**
     * Parses `POST /api/messages/media` responses flexibly across `url`/`mediaUrl`/`data.url`
     * and `mediaType`/`mimeType`/`contentType`.
     */
    fun parseChatMediaResult(rawJson: String, json: Json = Json { ignoreUnknownKeys = true }): Result<ChatMediaResult> {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val candidateObjects = buildList<JsonObject> {
                root["media"]?.let { runCatching { it.jsonObject }.getOrNull()?.let(::add) }
                root["data"]?.let { runCatching { it.jsonObject }.getOrNull()?.let(::add) }
                add(root)
            }

            var resolvedUrl = ""
            var resolvedType: String? = null
            var resolvedSize: Long? = null

            for (obj in candidateObjects) {
                if (resolvedUrl.isBlank()) {
                    resolvedUrl = listOf("url", "mediaUrl", "media_url", "cdnUrl", "href")
                        .firstNotNullOfOrNull { key -> obj[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } }
                        .orEmpty()
                }
                if (resolvedType.isNullOrBlank()) {
                    resolvedType = listOf("mediaType", "media_type", "mimeType", "mime_type", "contentType", "content_type", "type")
                        .firstNotNullOfOrNull { key -> obj[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } }
                }
                if (resolvedSize == null) {
                    resolvedSize = listOf("sizeBytes", "size_bytes", "size")
                        .firstNotNullOfOrNull { key -> obj[key]?.jsonPrimitive?.longOrNull }
                }
            }

            require(resolvedUrl.isNotBlank()) { "Upload response did not include a media URL." }
            require(isAllowedMediaUrl(resolvedUrl)) { "Uploaded media URL is unsupported or exceeds 2 MB." }
            ChatMediaResult(
                url = resolvedUrl,
                mediaType = resolvedType?.take(WORLD_CHAT_MAX_MEDIA_TYPE_LEN),
                sizeBytes = resolvedSize
            )
        }
    }

    /** Pure in-memory reaction toggle matching server semantics (1 emoji per user per message). */
    fun applyReactionToggle(
        current: Map<String, List<Long>>,
        userId: Long,
        rawEmoji: String
    ): Map<String, List<Long>> {
        val emoji = trimEmojiCodePoints(rawEmoji)
        val alreadyHadSame = emoji.isNotEmpty() && current[emoji]?.contains(userId) == true
        val next = LinkedHashMap<String, List<Long>>(current.size + 1)
        current.forEach { (key, users) ->
            val filtered = users.filter { it != userId }
            if (filtered.isNotEmpty()) next[key] = filtered
        }
        if (emoji.isNotEmpty() && !alreadyHadSame) {
            val updatedUsers = (next[emoji].orEmpty() + userId).distinct()
            next[emoji] = updatedUsers
        }
        return next
    }

    /**
     * Merges incoming World Chat messages, deduplicating by ID, sorting by sentAt, and capping to 500.
     * Uses an O(1)/O(N) fast path for single ascending real-time appends without sorting.
     */
    fun mergeWorldChatMessages(
        existing: List<MuzoWorldChatMessage>,
        incoming: List<MuzoWorldChatMessage>,
        maxMessages: Int = WORLD_CHAT_MAX_MESSAGES
    ): List<MuzoWorldChatMessage> {
        if (incoming.isEmpty()) return if (existing.size > maxMessages) existing.takeLast(maxMessages) else existing
        if (incoming.size == 1 && existing.isNotEmpty()) {
            val msg = incoming[0]
            if (msg.id.isBlank()) return existing
            val last = existing.last()
            if (last.id == msg.id) {
                return existing.toMutableList().apply { set(lastIndex, msg) }
            }
            if (msg.sentAt > last.sentAt || (msg.sentAt == last.sentAt && msg.id > last.id)) {
                var exists = false
                for (i in existing.indices) {
                    if (existing[i].id == msg.id) {
                        exists = true
                        break
                    }
                }
                if (!exists) {
                    val startIdx = if (existing.size >= maxMessages) existing.size - maxMessages + 1 else 0
                    val next = ArrayList<MuzoWorldChatMessage>(minOf(existing.size + 1, maxMessages))
                    for (i in startIdx until existing.size) {
                        next.add(existing[i])
                    }
                    next.add(msg)
                    return next
                }
            }
        }
        val byId = LinkedHashMap<String, MuzoWorldChatMessage>(existing.size + incoming.size)
        for (i in existing.indices) {
            val item = existing[i]
            if (item.id.isNotBlank()) byId[item.id] = item
        }
        for (i in incoming.indices) {
            val item = incoming[i]
            if (item.id.isNotBlank()) byId[item.id] = item
        }
        val sorted = byId.values.sortedWith(compareBy<MuzoWorldChatMessage> { it.sentAt }.thenBy { it.id })
        return if (sorted.size > maxMessages) sorted.takeLast(maxMessages) else sorted
    }

    /** Drops media-only messages and strips media fields from text messages on `world.chat.media_cleared`. */
    fun clearWorldChatMedia(messages: List<MuzoWorldChatMessage>): List<MuzoWorldChatMessage> =
        messages.mapNotNull { msg ->
            if (msg.mediaUrl.isNullOrBlank()) {
                msg
            } else if (msg.text.isBlank()) {
                null
            } else {
                msg.copy(mediaUrl = null, mediaType = null)
            }
        }

    fun formatByteSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> "${safe / 1024L} KB"
            else -> String.format(java.util.Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        }
    }

    /**
     * Reads a picked or keyboard-inserted image/GIF URI off the Main thread with a strict 2 MB ceiling.
     * Animated GIFs larger than 2 MB are rejected cleanly; static images > 2 MB are resized & JPEG-compressed.
     */
    suspend fun readChatMediaFromUri(
        context: Context,
        uri: Uri,
        mimeHint: String? = null
    ): Result<PreparedChatMedia> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val resolvedMime = mimeHint?.takeIf {
                it.startsWith("image/", ignoreCase = true) && !it.equals("image/*", ignoreCase = true)
            }
                ?: resolver.getType(uri)?.takeIf {
                    it.startsWith("image/", ignoreCase = true) && !it.equals("image/*", ignoreCase = true)
                }
                ?: "image/jpeg"

            val rawBytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                val hardReadLimit = if (resolvedMime.contains("gif", ignoreCase = true)) {
                    WORLD_CHAT_MAX_MEDIA_BYTES + 1
                } else {
                    12 * 1024 * 1024 + 1 // Allow decoding oversized camera photos for downscale
                }
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > hardReadLimit) {
                        if (resolvedMime.contains("gif", ignoreCase = true)) {
                            throw IllegalArgumentException("GIF is too large (max 2 MB).")
                        } else {
                            throw IllegalArgumentException("Image is too large to process (max 12 MB source).")
                        }
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: throw IllegalStateException("Could not open selected media.")

            if (rawBytes.isEmpty()) {
                throw IllegalArgumentException("Selected media file is empty.")
            }

            if (rawBytes.size <= WORLD_CHAT_MAX_MEDIA_BYTES) {
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)?.takeIf { it.isNotBlank() }
                    ?: when {
                        resolvedMime.contains("gif", true) -> "gif"
                        resolvedMime.contains("webp", true) -> "webp"
                        resolvedMime.contains("png", true) -> "png"
                        else -> "jpg"
                    }
                return@runCatching PreparedChatMedia(
                    bytes = rawBytes,
                    fileName = "chat_${System.currentTimeMillis()}.$ext",
                    mimeType = resolvedMime.take(WORLD_CHAT_MAX_MEDIA_TYPE_LEN)
                )
            }

            if (resolvedMime.contains("gif", ignoreCase = true)) {
                throw IllegalArgumentException("GIF is too large (max 2 MB).")
            }

            val compressed = downscaleStaticImageToJpeg(rawBytes)
                ?: throw IllegalArgumentException("Media item is too large (max 2 MB).")
            PreparedChatMedia(
                bytes = compressed,
                fileName = "chat_${System.currentTimeMillis()}.jpg",
                mimeType = "image/jpeg"
            )
        }
    }

    private fun downscaleStaticImageToJpeg(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = 1280
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        return try {
            val out = ByteArrayOutputStream()
            for (quality in intArrayOf(88, 76, 62, 48)) {
                out.reset()
                decoded.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= WORLD_CHAT_MAX_MEDIA_BYTES) {
                    return out.toByteArray()
                }
            }
            null
        } finally {
            decoded.recycle()
        }
    }
}
