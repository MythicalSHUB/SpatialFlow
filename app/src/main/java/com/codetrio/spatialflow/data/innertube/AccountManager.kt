package com.codetrio.spatialflow.data.innertube

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.codetrio.spatialflow.data.network.NetworkHub
import kotlinx.serialization.encodeToString

/**
 * Facilitates application authentication state holding user-facing identity tokens,
 * enabling channel/Brand Account switching and multi-account sync tracking.
 */
object AccountManager {

    private const val PREFS_NAME = "AppSettings"
    private const val KEY_COOKIE_DATA = "yt_cookies"
    private const val KEY_PAGE_ID = "yt_page_id"
    private const val KEY_SYNC_ENABLED = "sync_enabled"
    private const val KEY_SAVED_ACCOUNTS = "yt_saved_accounts"

    @Volatile
    private var cachedSavedAccounts: List<SavedAccount>? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isLoggedIn(context: Context): Boolean {
        return !getAuthCookie(context).isNullOrEmpty()
    }

    fun getAccountName(context: Context): String {
        return if (isLoggedIn(context)) "Connected Account" else "Guest User"
    }

    fun getAuthCookie(context: Context): String? {
        return getPrefs(context).getString(KEY_COOKIE_DATA, null)
    }

    fun getPageId(context: Context): String? {
        return getPrefs(context).getString(KEY_PAGE_ID, null)?.takeIf { it.isNotBlank() }
    }

    fun isSyncEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_SYNC_ENABLED, true)
    }

    /**
     * Parses and normalizes various user-provided cookie input formats (header, multiline, raw SAPISID).
     */
    fun parseAndNormalizeCookie(rawInput: String): String {
        var cleaned = rawInput.trim()
        if (cleaned.startsWith("Cookie:", ignoreCase = true)) {
            cleaned = cleaned.substringAfter(":").trim()
        }
        cleaned = cleaned.removeSurrounding("\"").removeSurrounding("'").trim()

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val cookiePairs = mutableListOf<String>()

        for (line in lines) {
            val parts = line.split(';')
            for (part in parts) {
                val trimmed = part.trim()
                if (trimmed.isNotEmpty() && trimmed.contains("=")) {
                    cookiePairs.add(trimmed)
                }
            }
        }

        var result = cookiePairs.joinToString("; ")
        if (result.isBlank()) {
            if (cleaned.isNotBlank() && !cleaned.contains("=")) {
                result = "SAPISID=$cleaned; __Secure-3PAPISID=$cleaned"
            } else {
                result = cleaned
            }
        }
        return result
    }

    /**
     * Checks if cookie string contains essential security credentials for YouTube Music InnerTube.
     */
    fun hasEssentialCookies(cookie: String): Boolean {
        val upper = cookie.uppercase()
        return upper.contains("SAPISID") || upper.contains("__SECURE-3PAPISID") || upper.contains("SID=")
    }

    /**
     * Tests whether the provided cookie grants authenticated access to YouTube Music.
     * If valid, persists credentials and returns the fetched UserProfile.
     */
    suspend fun testAndSaveCookie(context: Context, rawCookie: String, pageId: String? = null): Result<UserProfile> {
        val normalized = parseAndNormalizeCookie(rawCookie)
        if (normalized.isBlank()) {
            return Result.failure(IllegalArgumentException("Cookie input cannot be empty."))
        }
        if (!hasEssentialCookies(normalized)) {
            return Result.failure(IllegalArgumentException("Cookie string must contain 'SAPISID' or '__Secure-3PAPISID'."))
        }

        val previousCookie = InnerTubeBase.cookie
        val previousPageId = InnerTubeBase.delegatedSessionId
        return try {
            InnerTubeBase.syncSession(
                cookie = normalized,
                pageId = pageId,
                visitorData = null,
            )

            val profileResult = YouTubeMusic.accountProfile()
            if (profileResult.isSuccess) {
                val profile = profileResult.getOrThrow()
                saveLoginState(context, normalized, pageId, profile)
                Result.success(profile)
            } else {
                InnerTubeBase.syncSession(
                    cookie = previousCookie,
                    pageId = previousPageId,
                    visitorData = null,
                )
                val err = profileResult.exceptionOrNull() ?: Exception("Failed to validate YouTube session")
                Result.failure(err)
            }
        } catch (e: Exception) {
            InnerTubeBase.syncSession(
                cookie = previousCookie,
                pageId = previousPageId,
                visitorData = null,
            )
            Result.failure(e)
        }
    }

    fun saveLoginState(
        context: Context,
        cookie: String,
        pageId: String? = null,
        profile: UserProfile? = null
    ) {
        getPrefs(context).edit {
            putString(KEY_COOKIE_DATA, cookie)
            if (pageId != null) {
                putString(KEY_PAGE_ID, pageId)
            } else {
                remove(KEY_PAGE_ID)
            }
        }
        InnerTubeBase.syncSession(
            cookie = cookie,
            pageId = pageId,
            visitorData = null,
        )
        InnerTubeXResolver.onSessionChanged()

        // Update saved accounts list
        val currentAccounts = getSavedAccounts(context).toMutableList()
        val accountId = cookie.hashCode().toString()
        val existingIndex = currentAccounts.indexOfFirst { it.id == accountId }
        val existing = currentAccounts.getOrNull(existingIndex)

        val updatedAccount = SavedAccount(
            id = accountId,
            name = profile?.name ?: existing?.name ?: "YouTube Account",
            handle = profile?.handle ?: existing?.handle,
            email = profile?.email ?: existing?.email,
            avatarUrl = profile?.avatarUrl ?: existing?.avatarUrl,
            cookie = cookie,
            pageId = pageId,
            isActive = true
        )

        // Mark all others inactive
        val newAccounts = currentAccounts.map { it.copy(isActive = false) }.toMutableList()
        if (existingIndex >= 0) {
            newAccounts[existingIndex] = updatedAccount
        } else {
            newAccounts.add(updatedAccount)
        }
        saveAccountsList(context, newAccounts)
    }

    /**
     * Backfills or refreshes the active [SavedAccount] metadata once [UserProfile] is fetched.
     */
    fun updateActiveAccountProfile(context: Context, profile: UserProfile) {
        val currentCookie = getAuthCookie(context) ?: return
        val currentId = currentCookie.hashCode().toString()
        val accounts = getSavedAccounts(context)
        if (accounts.isEmpty()) return

        var changed = false
        val updated = accounts.map { acc ->
            if (acc.isActive || acc.id == currentId) {
                changed = true
                acc.copy(
                    name = profile.name.takeIf { it.isNotBlank() } ?: acc.name,
                    handle = profile.handle ?: acc.handle,
                    email = profile.email ?: acc.email,
                    avatarUrl = profile.avatarUrl ?: acc.avatarUrl
                )
            } else {
                acc
            }
        }
        if (changed) {
            saveAccountsList(context, updated)
        }
    }

    /**
     * Switches to a specific Brand Account / channel under the current Google session.
     */
    fun switchChannel(context: Context, pageId: String?, channelName: String? = null, channelAvatar: String? = null) {
        getPrefs(context).edit {
            if (pageId != null) {
                putString(KEY_PAGE_ID, pageId)
            } else {
                remove(KEY_PAGE_ID)
            }
        }
        InnerTubeBase.syncSession(
            cookie = InnerTubeBase.cookie,
            pageId = pageId,
        )
        InnerTubeXResolver.onSessionChanged()

        // Update active saved account with the chosen channel/pageId
        val cookie = getAuthCookie(context) ?: return
        val currentAccounts = getSavedAccounts(context).map {
            if (it.isActive) {
                it.copy(
                    pageId = pageId,
                    name = channelName ?: it.name,
                    avatarUrl = channelAvatar ?: it.avatarUrl
                )
            } else it
        }
        saveAccountsList(context, currentAccounts)
    }

    fun getSavedAccounts(context: Context): List<SavedAccount> {
        cachedSavedAccounts?.let { return it }
        val raw = getPrefs(context).getString(KEY_SAVED_ACCOUNTS, null) ?: return emptyList()
        return runCatching {
            NetworkHub.defaultJson.decodeFromString<List<SavedAccount>>(raw)
        }.getOrDefault(emptyList()).also { cachedSavedAccounts = it }
    }

    private fun saveAccountsList(context: Context, list: List<SavedAccount>) {
        cachedSavedAccounts = list
        getPrefs(context).edit {
            putString(KEY_SAVED_ACCOUNTS, NetworkHub.defaultJson.encodeToString(list))
        }
    }

    fun switchToAccount(context: Context, accountId: String): Boolean {
        val accounts = getSavedAccounts(context)
        val target = accounts.firstOrNull { it.id == accountId } ?: return false

        getPrefs(context).edit {
            putString(KEY_COOKIE_DATA, target.cookie)
            if (target.pageId != null) {
                putString(KEY_PAGE_ID, target.pageId)
            } else {
                remove(KEY_PAGE_ID)
            }
        }
        InnerTubeBase.syncSession(
            cookie = target.cookie,
            pageId = target.pageId,
            visitorData = null,
        )
        InnerTubeXResolver.onSessionChanged()

        val updated = accounts.map { it.copy(isActive = (it.id == accountId)) }
        saveAccountsList(context, updated)
        return true
    }

    fun removeSavedAccount(context: Context, accountId: String) {
        val accounts = getSavedAccounts(context).filter { it.id != accountId }
        saveAccountsList(context, accounts)
    }

    fun setSyncEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit { putBoolean(KEY_SYNC_ENABLED, enabled) }
    }

    fun logout(context: Context) {
        getPrefs(context).edit {
            remove(KEY_COOKIE_DATA)
            remove(KEY_PAGE_ID)
        }
        InnerTubeBase.syncSession(
            cookie = null,
            pageId = null,
            visitorData = null,
        )
        InnerTubeXResolver.onSessionChanged()

        val updated = getSavedAccounts(context).map { it.copy(isActive = false) }
        saveAccountsList(context, updated)
    }
}
