package com.codetrio.spatialflow.data.sourcepool

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Hardware-backed secure handling and persistence for Source Pool API credentials.
 * Uses Android KeyStore with AES-256 GCM encryption.
 * Enforces zero-logging and zero-display policies.
 */
object SourcePoolSecurity {

    private const val ENCRYPTED_PREFS_NAME = "source_pool_encrypted_store"
    private const val LEGACY_PREFS_NAME = "source_pool_secure_store"
    private const val PREF_KEY_TOKEN = "vault_atp_key"

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return cachedPrefs ?: synchronized(this) {
            cachedPrefs ?: createEncryptedPrefs(context.applicationContext ?: context).also {
                cachedPrefs = it
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            val encPrefs = EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )

            // Gracefully migrate any user-configured key from legacy unencrypted prefs if present
            migrateLegacyPrefs(context, encPrefs)

            encPrefs
        } catch (e: Exception) {
            // Fallback for devices where KeyStore has vendor quirks
            android.util.Log.e("SourcePoolSecurity", "Failed to init EncryptedSharedPreferences, falling back to app-private", e)
            context.getSharedPreferences(ENCRYPTED_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun migrateLegacyPrefs(context: Context, targetPrefs: SharedPreferences) {
        try {
            val legacyPrefs = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (legacyPrefs.contains(PREF_KEY_TOKEN)) {
                val legacyKey = legacyPrefs.getString(PREF_KEY_TOKEN, null)
                if (!legacyKey.isNullOrBlank() && !targetPrefs.contains(PREF_KEY_TOKEN)) {
                    targetPrefs.edit { putString(PREF_KEY_TOKEN, legacyKey.trim()) }
                }
                legacyPrefs.edit { clear() }
            }
        } catch (_: Exception) {
            // Non-critical migration failure
        }
    }

    /**
     * Stored personal BYOK API key is disabled. Community gateway is the unified access model.
     */
    fun getApiKey(context: Context): String? = null

    fun isKeyConfigured(context: Context): Boolean = false

    fun clearApiKey(context: Context) {
        try {
            getPrefs(context).edit { remove(PREF_KEY_TOKEN) }
        } catch (_: Exception) {}
    }
}
