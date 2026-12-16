package com.codetrio.spatialflow.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codetrio.spatialflow.data.sourcepool.adaptive.AdaptiveEndpointRegistry
import com.codetrio.spatialflow.data.sourcepool.adaptive.HealthVerdict
import com.codetrio.spatialflow.data.sourcepool.adaptive.ProviderEndpoint
import com.codetrio.spatialflow.data.sourcepool.adaptive.ProviderHealthChecker
import com.codetrio.spatialflow.data.sourcepool.adaptive.ProviderPingResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ProviderFilter(val label: String) {
    ALL("All"),
    LIVE("Live"),
    ISSUES("Issues")
}

data class CheckProvidersStats(
    val total: Int = 0,
    val liveCount: Int = 0,
    val deadCount: Int = 0,
    val rateLimitedCount: Int = 0,
    val notConfiguredCount: Int = 0,
    val avgLatencyMs: Long = 0L
)

class CheckProvidersViewModel(application: Application) : AndroidViewModel(application) {

    private val endpoints = ProviderHealthChecker.getAllEndpoints()

    private val _pingResults = MutableStateFlow<Map<String, ProviderPingResult>>(
        endpoints.associate { endpoint ->
            endpoint.id to ProviderPingResult(
                endpoint = endpoint,
                verdict = if (endpoint.isConfigured) HealthVerdict.IDLE else HealthVerdict.NOT_CONFIGURED,
                exactError = if (endpoint.isConfigured) null else "Endpoint is not configured in local.properties or BuildConfig."
            )
        }
    )
    val pingResults: StateFlow<Map<String, ProviderPingResult>> = _pingResults.asStateFlow()

    private val _isPingingAll = MutableStateFlow(false)
    val isPingingAll: StateFlow<Boolean> = _isPingingAll.asStateFlow()

    private val _pingingIds = MutableStateFlow<Set<String>>(emptySet())
    val pingingIds: StateFlow<Set<String>> = _pingingIds.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ProviderFilter.ALL)
    val selectedFilter: StateFlow<ProviderFilter> = _selectedFilter.asStateFlow()

    val stats: StateFlow<CheckProvidersStats> = _pingResults.combine(_isPingingAll) { map, _ ->
        val results = map.values
        val liveItems = results.filter { it.verdict == HealthVerdict.LIVE }
        val avgLatency = if (liveItems.isNotEmpty()) {
            liveItems.mapNotNull { it.latencyMs }.average().toLong()
        } else {
            0L
        }
        CheckProvidersStats(
            total = results.size,
            liveCount = liveItems.size,
            deadCount = results.count { it.verdict == HealthVerdict.DEAD },
            rateLimitedCount = results.count { it.verdict == HealthVerdict.RATE_LIMITED },
            notConfiguredCount = results.count { it.verdict == HealthVerdict.NOT_CONFIGURED },
            avgLatencyMs = avgLatency
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CheckProvidersStats(total = endpoints.size)
    )

    init {
        AdaptiveEndpointRegistry.init(application)
        // Automatically ping all endpoints upon opening the screen
        pingAll()
    }

    fun setFilter(filter: ProviderFilter) {
        _selectedFilter.value = filter
    }

    fun pingAll() {
        if (_isPingingAll.value) return
        viewModelScope.launch {
            _isPingingAll.value = true
            // Mark all configured as pending
            val current = _pingResults.value.toMutableMap()
            endpoints.forEach { ep ->
                if (ep.isConfigured) {
                    current[ep.id] = (current[ep.id] ?: ProviderPingResult(ep)).copy(verdict = HealthVerdict.PENDING)
                }
            }
            _pingResults.value = current

            val freshResults = ProviderHealthChecker.pingAll(endpoints)
            val updated = _pingResults.value.toMutableMap()
            freshResults.forEach { res ->
                updated[res.endpoint.id] = res
            }
            _pingResults.value = updated
            _isPingingAll.value = false
        }
    }

    fun pingSingle(endpointId: String) {
        val endpoint = endpoints.find { it.id == endpointId } ?: return
        if (_pingingIds.value.contains(endpointId)) return

        viewModelScope.launch {
            _pingingIds.value = _pingingIds.value + endpointId
            // Mark as pending
            val current = _pingResults.value.toMutableMap()
            current[endpointId] = (current[endpointId] ?: ProviderPingResult(endpoint)).copy(verdict = HealthVerdict.PENDING)
            _pingResults.value = current

            val freshResult = ProviderHealthChecker.pingEndpoint(endpoint)
            val updated = _pingResults.value.toMutableMap()
            updated[endpointId] = freshResult
            _pingResults.value = updated
            _pingingIds.value = _pingingIds.value - endpointId
        }
    }
}
