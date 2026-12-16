package com.codetrio.spatialflow.data.sourcepool.adaptive

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.codetrio.spatialflow.util.ConsoleLogger
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Self-learning endpoint registry and health score engine.
 *
 * Automatically benchmarks, monitors, and ranks multi-mirror candidate endpoints
 * for any audio provider. Features:
 *  - Exponential Moving Average (EMA) latency tracking
 *  - Rolling success/failure rate calculation
 *  - Circuit breaker for dead or failing hosts
 *  - Exponential cooldown for HTTP 429 rate-limited instances
 *  - SharedPreferences persistence so learned performance survives app restarts
 *  - Lazy self-healing recovery after cooldown periods
 */
object AdaptiveEndpointRegistry {

    private const val TAG = "AdaptiveEndpointRegistry"
    private const val PREFS_NAME = "AdaptiveEndpointScores"
    private const val MAX_CONSECUTIVE_FAILURES = 2
    private const val EMA_ALPHA = 0.3 // Weight for recent latency samples

    data class EndpointHealth(
        val url: String,
        var latencyEmaMs: Long = 400L,
        var successCount: Int = 0,
        var consecutiveFailures: Int = 0,
        var consecutiveRateLimits: Int = 0,
        var cooldownUntilMs: Long = 0L,
        var lastUsedMs: Long = 0L
    ) {
        val isCoolingDown: Boolean
            get() = System.currentTimeMillis() < cooldownUntilMs

        val isTripped: Boolean
            get() = consecutiveFailures >= MAX_CONSECUTIVE_FAILURES && isCoolingDown

        /**
         * Dynamic composite score: higher is better.
         * Rewards high reliability and penalizes latency and failures.
         */
        val score: Double
            get() {
                if (isCoolingDown) return -10000.0 - (cooldownUntilMs - System.currentTimeMillis())
                val reliabilityBonus = min(successCount * 15.0, 300.0)
                val failurePenalty = consecutiveFailures * 120.0
                val latencyPenalty = latencyEmaMs.toDouble()
                return 1000.0 + reliabilityBonus - failurePenalty - latencyPenalty
            }
    }

    // Provider ID -> (Normalized URL -> EndpointHealth)
    private val providerHealthMap = ConcurrentHashMap<String, ConcurrentHashMap<String, EndpointHealth>>()
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadPersistedScores()
        }
    }

    /**
     * Splits and normalizes arbitrary candidate strings (comma, semicolon, or newline separated).
     */
    fun parseCandidateUrls(vararg rawCandidates: String?): List<String> {
        val urls = mutableListOf<String>()
        for (raw in rawCandidates) {
            if (raw.isNullOrBlank()) continue
            raw.split(Regex("[,;\n\r\t]+"))
                .map { it.trim().trimEnd('/') }
                .filter { (it.startsWith("http://") || it.startsWith("https://")) && it.length > 7 }
                .forEach { urls.add(it) }
        }
        return urls.distinct()
    }

    /**
     * Returns the list of configured endpoints for a provider, ordered by learned performance.
     * Healthy, low-latency endpoints are tested first. Cooled-down endpoints are pushed to the back.
     */
    fun getRankedEndpoints(providerId: String, candidates: List<String>): List<String> {
        if (candidates.isEmpty()) return emptyList()

        val providerMap = providerHealthMap.computeIfAbsent(providerId) { ConcurrentHashMap() }
        val now = System.currentTimeMillis()

        // Ensure all candidates have a health record
        for (url in candidates) {
            val record = providerMap.computeIfAbsent(url) { EndpointHealth(url) }
            // Lazy auto-recovery: if cooldown expired, reset cooldown
            if (record.cooldownUntilMs > 0L && now >= record.cooldownUntilMs) {
                record.cooldownUntilMs = 0L
                record.consecutiveFailures = min(record.consecutiveFailures, MAX_CONSECUTIVE_FAILURES - 1)
                Log.d(TAG, "Endpoint $url cooled down and re-entered active rotation")
            }
        }

        // Sort descending by score
        return candidates.sortedByDescending { url ->
            providerMap[url]?.score ?: 0.0
        }
    }

    /**
     * Check if a specific endpoint is currently operable and not cooling down or tripped.
     */
    fun isHealthy(providerId: String, url: String): Boolean {
        val normalized = url.trim().trimEnd('/')
        val record = providerHealthMap[providerId]?.get(normalized) ?: return true
        return !record.isCoolingDown && record.consecutiveFailures < MAX_CONSECUTIVE_FAILURES
    }

    /**
     * Record a successful request against an endpoint.
     * Updates EMA latency, resets failure streak, and rewards health score.
     */
    fun noteSuccess(providerId: String, url: String, elapsedMs: Long) {
        val normalized = url.trim().trimEnd('/')
        val providerMap = providerHealthMap.computeIfAbsent(providerId) { ConcurrentHashMap() }
        val record = providerMap.computeIfAbsent(normalized) { EndpointHealth(normalized) }

        synchronized(record) {
            record.successCount++
            record.consecutiveFailures = 0
            record.consecutiveRateLimits = 0
            record.cooldownUntilMs = 0L
            record.lastUsedMs = System.currentTimeMillis()

            // Update Exponential Moving Average latency
            if (elapsedMs > 0) {
                record.latencyEmaMs = if (record.successCount == 1) {
                    elapsedMs
                } else {
                    ((1.0 - EMA_ALPHA) * record.latencyEmaMs + EMA_ALPHA * elapsedMs).toLong()
                }
            }
        }

        persistRecord(providerId, record)
        Log.d(TAG, "[$providerId] Endpoint success: $normalized (${elapsedMs}ms, EMA=${record.latencyEmaMs}ms)")
    }

    /**
     * Record a failed request against an endpoint.
     * Triggers circuit breaker or exponential cooldown on rate limits (HTTP 429).
     */
    fun noteFailure(providerId: String, url: String, httpCode: Int = -1, errorMsg: String? = null) {
        val normalized = url.trim().trimEnd('/')
        val providerMap = providerHealthMap.computeIfAbsent(providerId) { ConcurrentHashMap() }
        val record = providerMap.computeIfAbsent(normalized) { EndpointHealth(normalized) }
        val now = System.currentTimeMillis()

        synchronized(record) {
            record.consecutiveFailures++
            record.lastUsedMs = now

            if (httpCode == 429) {
                // Rate limited: 2m, 5m, 15m exponential cooldown
                record.consecutiveRateLimits++
                val cooldownMinutes = when (record.consecutiveRateLimits) {
                    1 -> 2L
                    2 -> 5L
                    else -> 15L
                }
                record.cooldownUntilMs = now + (cooldownMinutes * 60 * 1000L)
                Log.w(TAG, "[$providerId] Endpoint $normalized rate limited (HTTP 429); cooling down for ${cooldownMinutes}m")
                ConsoleLogger.stream("⚠️ Endpoint $normalized rate limited; cooling down for ${cooldownMinutes}m")
            } else if (record.consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                // Circuit breaker trip: 3 minute isolation
                record.cooldownUntilMs = now + (3 * 60 * 1000L)
                Log.w(TAG, "[$providerId] Circuit breaker tripped for $normalized after ${record.consecutiveFailures} failures")
                ConsoleLogger.stream("⚠️ Host $normalized degraded; failing over to backup mirrors")
            }
        }

        persistRecord(providerId, record)
    }

    private fun persistRecord(providerId: String, record: EndpointHealth) {
        val p = prefs ?: return
        try {
            val json = JSONObject().apply {
                put("url", record.url)
                put("latencyEmaMs", record.latencyEmaMs)
                put("successCount", record.successCount)
                put("consecutiveFailures", record.consecutiveFailures)
                put("consecutiveRateLimits", record.consecutiveRateLimits)
                put("cooldownUntilMs", record.cooldownUntilMs)
                put("lastUsedMs", record.lastUsedMs)
            }.toString()
            p.edit().putString("${providerId}_${record.url.hashCode()}", json).apply()
        } catch (e: Exception) {
            Log.d(TAG, "Failed to persist endpoint record: ${e.message}")
        }
    }

    private fun loadPersistedScores() {
        val p = prefs ?: return
        try {
            for ((key, value) in p.all) {
                if (value !is String || !value.startsWith("{")) continue
                val json = JSONObject(value)
                val url = json.optString("url")
                if (url.isBlank()) continue

                val providerId = key.substringBefore('_')
                val providerMap = providerHealthMap.computeIfAbsent(providerId) { ConcurrentHashMap() }
                providerMap[url] = EndpointHealth(
                    url = url,
                    latencyEmaMs = json.optLong("latencyEmaMs", 400L),
                    successCount = json.optInt("successCount", 0),
                    consecutiveFailures = json.optInt("consecutiveFailures", 0),
                    consecutiveRateLimits = json.optInt("consecutiveRateLimits", 0),
                    cooldownUntilMs = json.optLong("cooldownUntilMs", 0L),
                    lastUsedMs = json.optLong("lastUsedMs", 0L)
                )
            }
        } catch (e: Exception) {
            Log.d(TAG, "Error loading persisted endpoint scores: ${e.message}")
        }
    }
}
