package com.codetrio.spatialflow.telegram

const val TELEGRAM_MEDIA_ID_SCHEME = "telegram"

private const val PREFIX = "$TELEGRAM_MEDIA_ID_SCHEME://track/"
private const val V2_PREFIX = "${PREFIX}v2/"

data class TelegramMediaId(
    val chatId: Long,
    val messageId: Long,
    val fileUniqueId: String = "",
) {
    fun encode(): String =
        buildString {
            append(V2_PREFIX)
            append(chatId)
            append('/')
            append(messageId)
            if (fileUniqueId.isNotEmpty()) {
                append('/')
                append(fileUniqueId)
            }
        }

    companion object {
        fun decode(mediaId: String): TelegramMediaId? {
            when {
                mediaId.startsWith(V2_PREFIX) -> {
                    val segments = mediaId.removePrefix(V2_PREFIX).split('/')
                    if (segments.size < 2) return null
                    val chatId = segments[0].toLongOrNull() ?: return null
                    val messageId = segments[1].toLongOrNull() ?: return null
                    if (chatId == 0L || messageId == 0L) return null
                    return TelegramMediaId(
                        chatId = chatId,
                        messageId = messageId,
                        fileUniqueId = segments.getOrNull(2).orEmpty(),
                    )
                }

                mediaId.startsWith(PREFIX) -> {
                    val segments = mediaId.removePrefix(PREFIX).split('/')
                    if (segments.size < 2) return null
                    val chatId = segments[0].toLongOrNull() ?: return null
                    val messageId = segments[1].toLongOrNull() ?: return null
                    if (chatId == 0L || messageId == 0L) return null
                    return TelegramMediaId(
                        chatId = chatId,
                        messageId = messageId,
                        fileUniqueId = segments.lastOrNull { it.contains(':') }.orEmpty(),
                    )
                }
            }
            return null
        }
    }
}

fun String.isTelegramMediaId(): Boolean = startsWith(PREFIX) && TelegramMediaId.decode(this) != null
