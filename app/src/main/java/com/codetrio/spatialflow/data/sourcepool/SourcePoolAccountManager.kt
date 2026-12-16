package com.codetrio.spatialflow.data.sourcepool

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages leasing, in-memory caching, offline-first encrypted persistence,
 * dynamic cooldown rotation, and self-healing reporting for community pool accounts.
 */
object SourcePoolAccountManager {

    private const val TAG = "SourcePoolAccounts"
    private const val CACHE_TTL_MS = 60 * 60 * 1000L // 1 hour
    private const val ACCOUNT_COOLDOWN_MS = 10 * 60 * 1000L // 10 minutes
    private const val REPORT_DEDUPE_MS = 10 * 60 * 1000L
    private const val FEED_FAILURE_BACKOFF_MS = 5 * 60 * 1000L // 5 minutes backoff on feed failure

    private const val PREFS_NAME = "SpatialFlow_PoolCache"
    private const val KEY_TIDAL = "pool_tidal"
    private const val KEY_QOBUZ = "pool_qobuz"
    private const val KEY_DEEZER = "pool_deezer"

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var appContext: Context? = null
    @Volatile private var lastRefreshTime = 0L
    @Volatile private var lastFeedFailureAt = 0L
    @Volatile private var isLoadedFromDisk = false

    @Volatile private var cachedTidalAccounts: List<TidalAccount> = emptyList()
    @Volatile private var cachedQobuzTokens: List<QobuzToken> = emptyList()
    @Volatile private var cachedDeezerArls: List<String> = emptyList()
    @Volatile private var cachedQobuzApiUrls: List<String> = emptyList()

    private val accountCooldownUntil = ConcurrentHashMap<String, Long>()
    private val reportDedupe = ConcurrentHashMap<String, Long>()

    data class TidalAccount(
        val id: Long = 0L,
        val token: String,
        val refreshToken: String?,
        val countryCode: String?,
        val premium: Boolean,
        val clientId: String? = null
    )

    fun init(context: Context) {
        appContext = context.applicationContext
        loadCached(context.applicationContext)
    }

    /**
     * Instantly loads hardware-encrypted accounts from disk cache.
     * Completes in <10ms to ensure zero lag on cold start.
     */
    fun loadCached(context: Context) {
        if (isLoadedFromDisk) return
        appContext = context.applicationContext

        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

            // Tidal
            val encTidal = prefs.getString(KEY_TIDAL, null)
            if (!encTidal.isNullOrBlank()) {
                val decJson = PoolCacheCrypto.decrypt(encTidal)
                if (!decJson.isNullOrBlank()) {
                    val type = object : TypeToken<List<TidalAccount>>() {}.type
                    val list: List<TidalAccount>? = gson.fromJson(decJson, type)
                    if (!list.isNullOrEmpty()) cachedTidalAccounts = list
                }
            }

            // Qobuz
            val encQobuz = prefs.getString(KEY_QOBUZ, null)
            if (!encQobuz.isNullOrBlank()) {
                val decJson = PoolCacheCrypto.decrypt(encQobuz)
                if (!decJson.isNullOrBlank()) {
                    val type = object : TypeToken<List<QobuzToken>>() {}.type
                    val list: List<QobuzToken>? = gson.fromJson(decJson, type)
                    if (!list.isNullOrEmpty()) cachedQobuzTokens = list
                }
            }

            // Deezer
            val encDeezer = prefs.getString(KEY_DEEZER, null)
            if (!encDeezer.isNullOrBlank()) {
                val decJson = PoolCacheCrypto.decrypt(encDeezer)
                if (!decJson.isNullOrBlank()) {
                    val type = object : TypeToken<List<String>>() {}.type
                    val list: List<String>? = gson.fromJson(decJson, type)
                    if (!list.isNullOrEmpty()) cachedDeezerArls = list
                }
            }

            isLoadedFromDisk = true
            Log.d(TAG, "Loaded cached pool accounts: Tidal=${cachedTidalAccounts.size}, Qobuz=${cachedQobuzTokens.size}, Deezer=${cachedDeezerArls.size}")
        } catch (e: Exception) {
            Log.w(TAG, "Error loading cached pool accounts from disk: ${e.message}")
        }
    }

    /**
     * Encrypts and persists active accounts to disk cache using AndroidKeyStore AES-256-GCM.
     */
    private fun persist(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val editor = prefs.edit()

            if (cachedTidalAccounts.isNotEmpty()) {
                val json = gson.toJson(cachedTidalAccounts)
                editor.putString(KEY_TIDAL, PoolCacheCrypto.encrypt(json))
            }

            if (cachedQobuzTokens.isNotEmpty()) {
                val json = gson.toJson(cachedQobuzTokens)
                editor.putString(KEY_QOBUZ, PoolCacheCrypto.encrypt(json))
            }

            if (cachedDeezerArls.isNotEmpty()) {
                val json = gson.toJson(cachedDeezerArls)
                editor.putString(KEY_DEEZER, PoolCacheCrypto.encrypt(json))
            }

            editor.apply()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist pool accounts to encrypted storage: ${e.message}")
        }
    }

    fun noteAccountFailure(service: String, id: Long) {
        if (id <= 0L) return
        accountCooldownUntil["$service:$id"] = System.currentTimeMillis() + ACCOUNT_COOLDOWN_MS
        Log.w(TAG, "Account $service:$id placed in 10-minute cooldown")
    }

    fun noteAccountSuccess(service: String, id: Long) {
        if (id <= 0L) return
        accountCooldownUntil.remove("$service:$id")
    }

    fun isAccountInCooldown(service: String, id: Long): Boolean {
        if (id <= 0L) return false
        val until = accountCooldownUntil["$service:$id"] ?: return false
        return if (System.currentTimeMillis() < until) {
            true
        } else {
            accountCooldownUntil.remove("$service:$id")
            false
        }
    }

    /**
     * Reports a dead or expired leased account via POST /api/report and swaps in any returned replacement.
     */
    fun reportAccount(service: String, id: Long, reportType: String = "dead") {
        if (id <= 0L) return
        val dedupeKey = "$service:$id:$reportType"
        val now = System.currentTimeMillis()
        val lastReport = reportDedupe[dedupeKey]
        if (lastReport != null && now - lastReport < REPORT_DEDUPE_MS) return
        reportDedupe[dedupeKey] = now

        scope.launch {
            try {
                val json = SourcePoolClient.postReport(appContext, service, id, reportType) ?: return@launch
                if (json.optBoolean("ok", true)) {
                    val derivedKey = BuildConfig.SOURCE_POOL_KEY.trim()
                        .takeIf { it.isNotBlank() }
                        ?.let { PoolCrypto.deriveClientKey(it) }
                    handleReplacement(service, id, json, derivedKey)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Reporting account $service:$id error: ${e.message}")
            }
        }
    }

    private fun extractReplacementObject(service: String, responseJson: JSONObject): JSONObject? {
        val rep = responseJson.optJSONObject("replacement")
        if (rep != null) {
            return rep.optJSONObject(service)?.optJSONArray("accounts")?.optJSONObject(0)
                ?: rep.optJSONObject("account")
                ?: rep.takeIf { it.has("id") || it.has("token") || it.has("arl") }
        }
        return responseJson.optJSONObject("account")
    }

    private fun decryptClean(value: String?, key: javax.crypto.spec.SecretKeySpec?): String? {
        val dec = PoolCrypto.maybeDecryptWith(value, key)?.trim() ?: return null
        return dec.takeIf { it.isNotEmpty() && !it.startsWith("enc:1:") }
    }

    private fun handleReplacement(
        service: String,
        deadId: Long,
        responseJson: JSONObject,
        derivedKey: javax.crypto.spec.SecretKeySpec?
    ) {
        val acc = extractReplacementObject(service, responseJson) ?: return
        val newId = acc.optLong("id", 0L)
        when (service) {
            "tidal" -> {
                val decToken = decryptClean(acc.optString("token"), derivedKey) ?: return
                val newAcc = TidalAccount(
                    id = newId,
                    token = decToken,
                    refreshToken = decryptClean(acc.optString("refreshToken"), derivedKey),
                    countryCode = decryptClean(acc.optString("countryCode"), derivedKey) ?: "US",
                    premium = acc.optBoolean("premium", true),
                    clientId = decryptClean(acc.optString("clientId"), derivedKey)
                )
                cachedTidalAccounts = cachedTidalAccounts.filterNot { it.id == deadId } + newAcc
            }
            "qobuz" -> {
                val decToken = decryptClean(acc.optString("token"), derivedKey) ?: return
                val decAppId = decryptClean(acc.optString("appId"), derivedKey) ?: return
                val decSecret = decryptClean(acc.optString("appSecret"), derivedKey) ?: return
                val newQobuz = QobuzToken(
                    token = decToken,
                    appId = decAppId,
                    appSecret = decSecret,
                    label = acc.optString("note").ifBlank { "Source Pool" },
                    subscription = if (acc.optBoolean("premium", true)) "premium" else "",
                    poolId = newId.takeIf { it > 0L }
                )
                cachedQobuzTokens = cachedQobuzTokens.filterNot { it.poolId == deadId } + newQobuz
            }
            "deezer" -> {
                val decArl = decryptClean(acc.optString("arl"), derivedKey)
                    ?.takeIf { it.length >= 100 } ?: return
                if (!cachedDeezerArls.contains(decArl)) {
                    cachedDeezerArls = cachedDeezerArls + decArl
                }
            }
            else -> return
        }
        appContext?.let { persist(it) }
        Log.d(TAG, "Hot-swapped $service dead account $deadId with replacement $newId")
    }

    suspend fun refreshIfNeeded(context: Context? = null, force: Boolean = false) = withContext(Dispatchers.IO) {
        val ctx = context?.applicationContext ?: appContext
        if (ctx != null && !isLoadedFromDisk) {
            loadCached(ctx)
        }

        val now = System.currentTimeMillis()
        if (!force && now - lastRefreshTime < CACHE_TTL_MS &&
            (cachedTidalAccounts.isNotEmpty() || cachedQobuzTokens.isNotEmpty() || cachedDeezerArls.isNotEmpty())) {
            return@withContext
        }
        if (!force && now - lastFeedFailureAt < FEED_FAILURE_BACKOFF_MS) {
            return@withContext
        }

        try {
            val apiKey = BuildConfig.SOURCE_POOL_KEY.takeIf { it.isNotBlank() }
            val feedResult = SourcePoolClient.fetchSourcesFeed(ctx, apiKey)
            val feed = feedResult.getOrNull()
            if (feed == null) {
                lastFeedFailureAt = System.currentTimeMillis()
                Log.w(TAG, "SourcePool feed returned null: ${feedResult.exceptionOrNull()?.message}")
                return@withContext
            }

            val derivedKey = apiKey?.let { PoolCrypto.deriveClientKey(it) }
            val activePool = feed.resolvedPool()

            // 1. Tidal Accounts
            val tidalList = mutableListOf<TidalAccount>()
            activePool.tidal?.accounts?.forEach { acc ->
                val decToken = decryptClean(acc.token, derivedKey) ?: return@forEach
                val decCountry = decryptClean(acc.countryCode, derivedKey) ?: "US"
                val decRefresh = decryptClean(acc.refreshToken, derivedKey)
                val decClientId = decryptClean(acc.clientId, derivedKey)
                tidalList.add(TidalAccount(acc.id, decToken, decRefresh, decCountry, acc.premium, decClientId))
            }

            // 2. Qobuz Accounts
            val qobuzList = mutableListOf<QobuzToken>()
            activePool.qobuz?.accounts?.forEach { acc ->
                val decToken = decryptClean(acc.token, derivedKey) ?: return@forEach
                val decAppId = decryptClean(acc.appId, derivedKey) ?: return@forEach
                val decSecret = decryptClean(acc.appSecret, derivedKey) ?: return@forEach
                val label = acc.note?.takeIf { it.isNotBlank() } ?: "Source Pool"
                qobuzList.add(
                    QobuzToken(
                        token = decToken,
                        appId = decAppId,
                        appSecret = decSecret,
                        label = label,
                        subscription = if (acc.premium) "premium" else "",
                        poolId = acc.id
                    )
                )
            }

            // 3. Deezer Accounts (reject truncated ARLs < 100 chars per spec)
            val deezerList = mutableListOf<String>()
            activePool.deezer?.accounts?.forEach { acc ->
                val decArl = decryptClean(acc.arl, derivedKey)?.takeIf { it.length >= 100 } ?: return@forEach
                deezerList.add(decArl)
            }

            val qobuzApis = activePool.qobuz?.apis
                ?.mapNotNull { it.baseUrl?.trim()?.trimEnd('/') }
                ?.filter { it.isNotBlank() }
                .orEmpty()
                .ifEmpty {
                    SourcePoolClient.fetchInstances("qobuz", ctx, apiKey)
                        .mapNotNull { it.baseUrl?.trim()?.trimEnd('/') }
                        .filter { it.isNotBlank() }
                }
            if (qobuzApis.isNotEmpty()) cachedQobuzApiUrls = qobuzApis

            // Mid-playback protection: If refresh returned completely empty lists, DO NOT overwrite cache
            val allEmpty = tidalList.isEmpty() && qobuzList.isEmpty() && deezerList.isEmpty()
            if (allEmpty && (cachedTidalAccounts.isNotEmpty() || cachedQobuzTokens.isNotEmpty())) {
                Log.w(TAG, "Pool returned empty account lists; preserving existing cache to prevent playback disruption")
            } else {
                if (tidalList.isNotEmpty()) cachedTidalAccounts = tidalList
                if (qobuzList.isNotEmpty()) cachedQobuzTokens = qobuzList
                if (deezerList.isNotEmpty()) cachedDeezerArls = deezerList
                lastRefreshTime = now
                lastFeedFailureAt = 0L
                if (ctx != null) persist(ctx)
            }

            Log.d(TAG, "Active pool accounts: Tidal=${cachedTidalAccounts.size}, Qobuz=${cachedQobuzTokens.size}, Deezer=${cachedDeezerArls.size}")
        } catch (e: Exception) {
            lastFeedFailureAt = System.currentTimeMillis()
            Log.w(TAG, "Failed to refresh source pool accounts: ${e.message}")
        }
    }

    fun hasAccounts(): Boolean =
        cachedTidalAccounts.isNotEmpty() || cachedQobuzTokens.isNotEmpty() || cachedDeezerArls.isNotEmpty()

    fun isInFailureBackoff(): Boolean =
        (System.currentTimeMillis() - lastFeedFailureAt) < FEED_FAILURE_BACKOFF_MS

    fun canAttemptRefresh(): Boolean =
        !isInFailureBackoff() && (System.currentTimeMillis() - lastRefreshTime >= CACHE_TTL_MS)

    fun refreshAsync(context: Context? = null, force: Boolean = false) {
        scope.launch {
            refreshIfNeeded(context, force)
        }
    }

    fun getTidalAccounts(): List<TidalAccount> {
        return cachedTidalAccounts.sortedWith(
            compareBy(
                { isAccountInCooldown("tidal", it.id) },
                { !it.premium }
            )
        )
    }

    fun getQobuzTokens(): List<QobuzToken> {
        return cachedQobuzTokens.sortedBy { isAccountInCooldown("qobuz", it.poolId ?: 0L) }
    }

    fun getDeezerArls(): List<String> = cachedDeezerArls

    fun getQobuzApiBaseUrls(): List<String> = cachedQobuzApiUrls
}
