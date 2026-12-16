package com.codetrio.spatialflow.data.sourcepool

import com.google.gson.annotations.SerializedName

/**
 * Public Source Pool aggregate health response from GET /api/status.
 * Supports both legacy `{ categories }` payloads and `{ total, alive, byService, entries }` payloads.
 */
data class SourcePoolStatusResponse(
    @SerializedName("generatedAt") val generatedAt: String? = null,
    @SerializedName("total") val total: Int = 0,
    @SerializedName("alive") val alive: Int = 0,
    @SerializedName("dead") val dead: Int = 0,
    @SerializedName("pending") val pending: Int = 0,
    @SerializedName("servable") val servable: Int = 0,
    @SerializedName("categories") val categories: List<SourceCategoryStatus> = emptyList(),
    @SerializedName("byService") val byService: List<PoolServiceSummary> = emptyList(),
    @SerializedName("entries") val entries: List<PoolStatusEntry> = emptyList()
) {
    fun resolvedCategories(): List<SourceCategoryStatus> {
        if (categories.isNotEmpty()) return categories

        if (entries.isNotEmpty()) {
            val serviceNames = byService.associate { it.service to it.name }
            return entries
                .groupBy { it.service to it.kind }
                .mapNotNull { (key, group) ->
                    val (service, kind) = key
                    if (service.isBlank()) return@mapNotNull null
                    val serviceTitle = serviceNames[service]
                        ?: service.replace("-", " ").replaceFirstChar { it.uppercase() }
                    val kindTitle = if (kind.equals("api", ignoreCase = true)) "API" else "Account"
                    val aliveCount = group.count {
                        it.status.equals("alive", ignoreCase = true) ||
                            it.status.equals("preview", ignoreCase = true)
                    }
                    val premiumCount = group.count {
                        it.premium && (it.status.equals("alive", ignoreCase = true) ||
                            it.status.equals("preview", ignoreCase = true))
                    }
                    val deadCount = group.count { it.status.equals("dead", ignoreCase = true) }
                    val pendingCount = group.count { it.status.equals("pending", ignoreCase = true) }
                    val totalChecks = group.sumOf { it.checkCount.coerceAtLeast(0) }
                    val okChecks = group.sumOf { it.okCount.coerceAtLeast(0) }
                    val uptimePct = if (totalChecks > 0) (okChecks * 100.0) / totalChecks else null
                    val latestChecked = group.mapNotNull { it.lastCheckedAt?.takeIf { s -> s.isNotBlank() } }.maxOrNull()
                    val health = when {
                        aliveCount > 0 -> "operational"
                        pendingCount > 0 -> "degraded"
                        else -> "down"
                    }
                    SourceCategoryStatus(
                        service = service,
                        kind = kind.ifBlank { "account" },
                        label = "$serviceTitle $kindTitle",
                        total = group.size,
                        alive = aliveCount,
                        premium = premiumCount,
                        dead = deadCount,
                        pending = pendingCount,
                        uptimePct = uptimePct,
                        lastCheckedAt = latestChecked,
                        health = health
                    )
                }
                .sortedWith(compareByDescending<SourceCategoryStatus> { it.alive }.thenBy { it.label })
        }

        if (byService.isNotEmpty()) {
            return byService
                .filter { it.total > 0 || it.alive > 0 }
                .map { svc ->
                    val health = when {
                        svc.alive > 0 -> "operational"
                        svc.pending > 0 -> "degraded"
                        else -> "down"
                    }
                    SourceCategoryStatus(
                        service = svc.service,
                        kind = "account",
                        label = svc.name.ifBlank { svc.service },
                        total = svc.total,
                        alive = svc.alive,
                        premium = 0,
                        dead = svc.dead,
                        pending = svc.pending,
                        uptimePct = if (svc.total > 0) (svc.alive * 100.0) / svc.total else null,
                        lastCheckedAt = generatedAt,
                        health = health
                    )
                }
        }

        return emptyList()
    }
}

data class PoolServiceSummary(
    @SerializedName("service") val service: String = "",
    @SerializedName("name") val name: String = "",
    @SerializedName("total") val total: Int = 0,
    @SerializedName("alive") val alive: Int = 0,
    @SerializedName("dead") val dead: Int = 0,
    @SerializedName("pending") val pending: Int = 0,
    @SerializedName("preview") val preview: Int = 0,
    @SerializedName("servable") val servable: Int = 0
)

data class PoolStatusEntry(
    @SerializedName("id") val id: Long = 0L,
    @SerializedName("service") val service: String = "",
    @SerializedName("kind") val kind: String = "",
    @SerializedName("status") val status: String = "",
    @SerializedName("premium") val premium: Boolean = false,
    @SerializedName("checkCount") val checkCount: Int = 0,
    @SerializedName("okCount") val okCount: Int = 0,
    @SerializedName("lastCheckedAt") val lastCheckedAt: String? = null
)

/**
 * Health statistics for a specific service and kind (e.g. Qobuz Account, Tidal API).
 */
data class SourceCategoryStatus(
    @SerializedName("service") val service: String = "",
    @SerializedName("kind") val kind: String = "",
    @SerializedName("label") val label: String = "",
    @SerializedName("total") val total: Int = 0,
    @SerializedName("alive") val alive: Int = 0,
    @SerializedName("premium") val premium: Int = 0,
    @SerializedName("dead") val dead: Int = 0,
    @SerializedName("pending") val pending: Int = 0,
    @SerializedName("uptimePct") val uptimePct: Double? = null,
    @SerializedName("lastCheckedAt") val lastCheckedAt: String? = null,
    @SerializedName("health") val health: String = "unknown"
) {
    val isOperational: Boolean
        get() = health.equals("operational", ignoreCase = true)

    val isDown: Boolean
        get() = health.equals("down", ignoreCase = true)
}

/**
 * Key-gated live leased sources response from GET /api/sources.
 * Supports both wrapped `{ ok, pool: { ... } }` and flat gateway payloads.
 */
data class SourcesFeedResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("version") val version: Int = 1,
    @SerializedName("generatedAt") val generatedAt: String? = null,
    @SerializedName("encrypted") val encrypted: Boolean = false,
    @SerializedName("encryption") val encryption: String? = null,
    @SerializedName("accountsFeed") val accountsFeed: String? = null,
    @SerializedName("instancesFeed") val instancesFeed: String? = null,
    @SerializedName("pool") val pool: PoolFeeds? = null,
    @SerializedName("tidal") val tidal: ServiceSources? = null,
    @SerializedName("qobuz") val qobuz: ServiceSources? = null,
    @SerializedName("deezer") val deezer: ServiceSources? = null,
    @SerializedName("amazon-music") val amazonMusic: ServiceSources? = null,
    @SerializedName("apple-music") val appleMusic: ServiceSources? = null
) {
    fun resolvedPool(): PoolFeeds = pool ?: PoolFeeds(
        tidal = tidal,
        qobuz = qobuz,
        deezer = deezer,
        amazonMusic = amazonMusic,
        appleMusic = appleMusic
    )
}

data class PoolFeeds(
    @SerializedName("tidal") val tidal: ServiceSources? = null,
    @SerializedName("qobuz") val qobuz: ServiceSources? = null,
    @SerializedName("deezer") val deezer: ServiceSources? = null,
    @SerializedName("amazon-music") val amazonMusic: ServiceSources? = null,
    @SerializedName("apple-music") val appleMusic: ServiceSources? = null
)

data class ServiceSources(
    @SerializedName("apis") val apis: List<SourceApiEntry> = emptyList(),
    @SerializedName("accounts") val accounts: List<SourceAccountEntry> = emptyList()
)

data class SourceApiEntry(
    @SerializedName("id") val id: Int = 0,
    @SerializedName("premium") val premium: Boolean = false,
    @SerializedName("status") val status: String = "unknown",
    @SerializedName("latencyMs") val latencyMs: Long? = null,
    @SerializedName("lastCheckedAt") val lastCheckedAt: String? = null,
    @SerializedName("baseUrl") val baseUrl: String? = null,
    @SerializedName("healthPath") val healthPath: String? = null
)

data class SourceAccountEntry(
    @SerializedName("id") val id: Long = 0L,
    @SerializedName("premium") val premium: Boolean = false,
    @SerializedName("status") val status: String = "unknown",
    @SerializedName("latencyMs") val latencyMs: Long? = null,
    @SerializedName("lastCheckedAt") val lastCheckedAt: String? = null,
    @SerializedName("token") val token: String? = null,
    @SerializedName("appId") val appId: String? = null,
    @SerializedName("appSecret") val appSecret: String? = null,
    @SerializedName("refreshToken") val refreshToken: String? = null,
    @SerializedName("clientId") val clientId: String? = null,
    @SerializedName("countryCode") val countryCode: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("arl") val arl: String? = null,
    @SerializedName("note") val note: String? = null
)

/**
 * Aggregated health verdict and KPI metrics across all community pools.
 */
data class SourcePoolSummary(
    val totalEntries: Int,
    val totalAlive: Int,
    val totalPremium: Int,
    val totalDead: Int,
    val totalPending: Int,
    val averageUptimePct: Double?,
    val overallHealth: HealthVerdict,
    val lastGeneratedAt: String?
)

enum class HealthVerdict {
    OPERATIONAL,
    DEGRADED,
    DOWN,
    UNKNOWN
}
