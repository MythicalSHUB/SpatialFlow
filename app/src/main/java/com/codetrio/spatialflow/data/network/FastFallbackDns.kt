package com.codetrio.spatialflow.data.network

import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import okhttp3.Dns
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * High-performance DNS resolver that:
 * 1. Caches DNS resolutions in-memory (5 min fresh TTL + 60 min stale-while-revalidate).
 * 2. Returns stale entries in 0 ms while refreshing asynchronously in the background.
 * 3. Prioritizes IPv4 to prevent mobile carrier IPv6 black-hole connection hangs.
 * 4. Races Cloudflare (1.1.1.1) and Google (8.8.8.8) DoH in parallel if system DNS fails.
 */
object FastFallbackDns : Dns {

    private const val CACHE_TTL_MS = 5 * 60 * 1000L // 5 minutes fresh
    private const val STALE_MAX_AGE_MS = 60 * 60 * 1000L // 60 minutes stale-while-revalidate

    @Volatile
    var enabled: Boolean = true

    private data class DnsEntry(
        val addresses: List<InetAddress>,
        val freshUntilMs: Long,
        val staleUntilMs: Long
    )

    private val dnsCache = ConcurrentHashMap<String, DnsEntry>()
    private val inFlightRefreshes = ConcurrentHashMap<String, Boolean>()
    private val hostLocks = ConcurrentHashMap<String, Any>()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun lookup(hostname: String): List<InetAddress> {
        if (!enabled) {
            return Dns.SYSTEM.lookup(hostname)
        }
        val now = System.currentTimeMillis()
        dnsCache[hostname]?.let { entry ->
            if (now < entry.freshUntilMs) {
                return entry.addresses
            }
            if (now < entry.staleUntilMs) {
                refreshAsync(hostname)
                return entry.addresses
            }
            dnsCache.remove(hostname)
        }

        // Singleflight per-host lock so concurrent requests on a cold DNS miss share one lookup
        val lock = hostLocks.computeIfAbsent(hostname) { Any() }
        synchronized(lock) {
            val recheckNow = System.currentTimeMillis()
            dnsCache[hostname]?.let { entry ->
                if (recheckNow < entry.staleUntilMs) {
                    return entry.addresses
                }
            }
            return resolveAndCache(hostname)
        }
    }

    /**
     * Pre-resolves a list of hostnames in parallel on [Dispatchers.IO].
     */
    suspend fun preResolve(hosts: List<String>) = coroutineScope {
        hosts.distinct().forEach { host ->
            if (host.isNotBlank()) {
                launch(Dispatchers.IO) {
                    runCatching { lookup(host) }
                }
            }
        }
    }

    private fun refreshAsync(hostname: String) {
        if (inFlightRefreshes.putIfAbsent(hostname, true) != null) return
        refreshScope.launch {
            try {
                resolveAndCache(hostname)
            } catch (_: Throwable) {
                // Keep stale entry until staleUntilMs expires
            } finally {
                inFlightRefreshes.remove(hostname)
            }
        }
    }

    private fun resolveAndCache(hostname: String): List<InetAddress> {
        val resolved = try {
            val addresses = Dns.SYSTEM.lookup(hostname)
            if (addresses.size <= 1) addresses else addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
        } catch (e: Exception) {
            resolveViaDohParallel(hostname) ?: throw e
        }

        if (resolved.isNotEmpty()) {
            val now = System.currentTimeMillis()
            if (dnsCache.size > 256) {
                dnsCache.entries.removeIf { now >= it.value.staleUntilMs }
            }
            dnsCache[hostname] = DnsEntry(
                addresses = resolved,
                freshUntilMs = now + CACHE_TTL_MS,
                staleUntilMs = now + STALE_MAX_AGE_MS
            )
        }

        return resolved
    }

    private fun resolveViaDohParallel(hostname: String): List<InetAddress>? {
        val winner = AtomicReference<List<InetAddress>?>(null)
        val latch = CountDownLatch(1)
        val completed = CountDownLatch(2)

        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$hostname&type=A" to "application/dns-json",
            "https://8.8.8.8/resolve?name=$hostname&type=A" to "application/json"
        )

        endpoints.forEach { (url, accept) ->
            refreshScope.launch {
                try {
                    val result = queryDoh(url, accept)
                    if (result != null && winner.compareAndSet(null, result)) {
                        latch.countDown()
                    }
                } finally {
                    completed.countDown()
                    if (completed.count == 0L) {
                        latch.countDown()
                    }
                }
            }
        }

        runCatching { latch.await(2200, TimeUnit.MILLISECONDS) }
        return winner.get()
    }

    private fun queryDoh(endpoint: String, acceptHeader: String): List<InetAddress>? {
        return try {
            val url = URL(endpoint)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            conn.setRequestProperty("Accept", acceptHeader)
            conn.setRequestProperty("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME}")
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val regex = """"data":\s*"([0-9.]+)"""".toRegex()
                val ips = regex.findAll(body).map { it.groupValues[1] }.toList()
                if (ips.isNotEmpty()) {
                    ips.map { InetAddress.getByName(it) }
                } else null
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    fun cachedEntryCount(): Int = dnsCache.size

    fun clearCache() {
        dnsCache.clear()
        hostLocks.clear()
    }
}
