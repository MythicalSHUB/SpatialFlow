package com.codetrio.spatialflow.data.sourcepool

import android.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM decryptor for SourcePool encrypted credentials (prefixed with "enc:1:").
 */
object PoolCrypto {
    private const val PREFIX = "enc:1:"
    private const val GCM_TAG_BITS = 128
    private const val CLIENT_KEY_DOMAIN = "archivepool-client:"

    fun isEncrypted(value: String?): Boolean = value != null && value.startsWith(PREFIX)

    fun deriveClientKey(readKey: String): SecretKeySpec? {
        val trimmed = readKey.trim()
        if (trimmed.isEmpty()) return null
        val bytes = MessageDigest
            .getInstance("SHA-256")
            .digest((CLIENT_KEY_DOMAIN + trimmed).toByteArray(Charsets.UTF_8))
        return SecretKeySpec(bytes, "AES")
    }

    private fun decodeBase64(str: String): ByteArray {
        return try {
            Base64.decode(str, Base64.DEFAULT)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(str)
        }
    }

    fun decryptWith(
        blob: String,
        secret: SecretKeySpec?
    ): String? {
        if (!blob.startsWith(PREFIX)) return blob
        if (secret == null) return null
        return runCatching {
            val body = blob.substring(PREFIX.length)
            val parts = body.split(":")
            if (parts.size != 2) return null
            val iv = decodeBase64(parts[0])
            val data = decodeBase64(parts[1])
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    fun maybeDecryptWith(
        value: String?,
        secret: SecretKeySpec?
    ): String? {
        if (value == null) return null
        if (!value.startsWith(PREFIX)) return value
        return decryptWith(value, secret)
    }
}
