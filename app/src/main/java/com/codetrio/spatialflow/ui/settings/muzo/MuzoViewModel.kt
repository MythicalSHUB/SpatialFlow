package com.codetrio.spatialflow.ui.settings.muzo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codetrio.spatialflow.data.muzo.MuzoAccountManager
import com.codetrio.spatialflow.data.muzo.MuzoApiClient
import com.codetrio.spatialflow.data.muzo.MuzoEdgeNodeStatus
import com.codetrio.spatialflow.data.muzo.MuzoPromoCheckResult
import com.codetrio.spatialflow.data.muzo.MuzoSandboxResult
import com.codetrio.spatialflow.data.muzo.MuzoStatsResponse
import com.codetrio.spatialflow.data.muzo.MuzoStreamPref
import com.codetrio.spatialflow.data.muzo.MuzoUserAccount
import com.codetrio.spatialflow.data.muzo.MuzoUserProfile
import com.codetrio.spatialflow.data.muzo.MuzoUserUsage
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MuzoEndpointHealthStatus(
    val isChecking: Boolean = false,
    val isAlive: Boolean? = null,
    val latencyMs: Long? = null,
    val httpCode: Int? = null,
    val errorMessage: String? = null
)

class MuzoViewModel(application: Application) : AndroidViewModel(application) {

    val apiKey: StateFlow<String> = MuzoAccountManager.apiKey
    val isConfigured: StateFlow<Boolean> = MuzoAccountManager.isConfigured
    val userAccount: StateFlow<MuzoUserAccount?> = MuzoAccountManager.userAccount
    val userUsage: StateFlow<MuzoUserUsage?> = MuzoAccountManager.userUsage
    val userProfile: StateFlow<MuzoUserProfile?> = MuzoAccountManager.userProfile
    val quotaLimit: StateFlow<Int> = MuzoAccountManager.quotaLimit
    val quotaUsed: StateFlow<Int> = MuzoAccountManager.quotaUsed
    val quotaRemaining: StateFlow<Int> = MuzoAccountManager.quotaRemaining
    val streamPref: StateFlow<MuzoStreamPref> = MuzoAccountManager.streamPref
    val canvasEnabled: StateFlow<Boolean> = MuzoAccountManager.canvasEnabled
    val isLyricsQuotaEnabled: StateFlow<Boolean> = MuzoAccountManager.isLyricsQuotaEnabled

    private val _globalStats = MutableStateFlow<MuzoStatsResponse?>(null)
    val globalStats: StateFlow<MuzoStatsResponse?> = _globalStats.asStateFlow()

    private val _edgeNodes = MutableStateFlow<List<MuzoEdgeNodeStatus>>(emptyList())
    val edgeNodes: StateFlow<List<MuzoEdgeNodeStatus>> = _edgeNodes.asStateFlow()

    private val _endpointStatuses = MutableStateFlow<Map<String, MuzoEndpointHealthStatus>>(emptyMap())
    val endpointStatuses: StateFlow<Map<String, MuzoEndpointHealthStatus>> = _endpointStatuses.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isActionLoading = MutableStateFlow(false)
    val isActionLoading: StateFlow<Boolean> = _isActionLoading.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _sandboxResult = MutableStateFlow<MuzoSandboxResult?>(null)
    val sandboxResult: StateFlow<MuzoSandboxResult?> = _sandboxResult.asStateFlow()

    private val _isSandboxLoading = MutableStateFlow(false)
    val isSandboxLoading: StateFlow<Boolean> = _isSandboxLoading.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _actionMessage.value = null

            val statsDeferred = async { MuzoApiClient.fetchGlobalStats() }
            val nodesDeferred = async { MuzoApiClient.pingEdgeNodes() }

            MuzoAccountManager.ensureInitialized(getApplication())
            if (MuzoAccountManager.hasKey()) {
                val usageDeferred = async { MuzoApiClient.fetchUserUsage() }
                val profileDeferred = async { MuzoApiClient.fetchUserProfile() }
                usageDeferred.await()
                profileDeferred.await()
            }

            _globalStats.value = statsDeferred.await()
            _edgeNodes.value = nodesDeferred.await()
            _isRefreshing.value = false
        }
    }

    fun verifyAndSaveKey(key: String, onComplete: (Boolean, String) -> Unit) {
        val cleanKey = key.trim()
        if (cleanKey.isBlank()) {
            onComplete(false, "API Key cannot be empty")
            return
        }
        viewModelScope.launch {
            _isActionLoading.value = true
            MuzoAccountManager.setApiKey(getApplication(), cleanKey)
            val usageRes = MuzoApiClient.fetchUserUsage()
            val usage = usageRes.getOrNull()
            _isActionLoading.value = false
            if (usage != null && usage.status == "ok") {
                MuzoApiClient.fetchUserProfile()
                _actionMessage.value = "Connected to Muzo Data (${usage.validityLabel})"
                onComplete(true, "Successfully connected! ${usage.remainingToday} reqs remaining today.")
                refresh()
            } else {
                if (cleanKey.startsWith("muzo_")) {
                    _actionMessage.value = "Muzo Key saved"
                    onComplete(true, "Key saved. Refreshing telemetry...")
                    refresh()
                } else {
                    MuzoAccountManager.clearAccount(getApplication())
                    onComplete(false, "Invalid API Key. Please verify your key on data.kouzu.in")
                }
            }
        }
    }

    fun pingEndpoint(endpointPath: String, videoId: String = "R-hYM3BqTbA") {
        viewModelScope.launch {
            val current = _endpointStatuses.value.toMutableMap()
            current[endpointPath] = MuzoEndpointHealthStatus(isChecking = true)
            _endpointStatuses.value = current

            val result = MuzoApiClient.testEndpoint(endpointPath, videoId)
            val updated = _endpointStatuses.value.toMutableMap()
            updated[endpointPath] = MuzoEndpointHealthStatus(
                isChecking = false,
                isAlive = result.isSuccess,
                latencyMs = result.latencyMs,
                httpCode = result.statusCode,
                errorMessage = if (!result.isSuccess) "HTTP ${result.statusCode}" else null
            )
            _endpointStatuses.value = updated
        }
    }

    fun pingAllEndpoints() {
        val endpoints = listOf(
            "/api/v1/stream/lossless",
            "/api/v1/stream",
            "/api/v1/canvas",
            "/api/v1/lyrics",
            "/api/v1/metadata",
            "/api/v1/ytm/song",
            "/api/v1/stream/add",
            "/api/v1/health",
            "/api/v1/stats"
        )
        endpoints.forEach { path ->
            pingEndpoint(path)
        }
    }

    fun saveApiKey(newKey: String) {
        val clean = newKey.trim()
        MuzoAccountManager.setApiKey(getApplication(), clean)
        if (clean.isNotBlank()) {
            _actionMessage.value = "Muzo API Key updated successfully"
            refresh()
        }
    }

    fun updateStreamPref(pref: MuzoStreamPref) {
        MuzoAccountManager.setStreamPref(getApplication(), pref)
    }

    fun toggleCanvas(enabled: Boolean) {
        MuzoAccountManager.setCanvasEnabled(getApplication(), enabled)
        com.codetrio.spatialflow.ui.player.canvas.SongCanvasProvider.clearCache()
        com.codetrio.spatialflow.ui.player.canvas.CanvasArtworkPlaybackCache.clear()
    }

    fun toggleLyricsQuota(enabled: Boolean) {
        MuzoAccountManager.setLyricsQuotaEnabled(getApplication(), enabled)
    }

    fun checkPromoCode(code: String, onResult: (MuzoPromoCheckResult) -> Unit) {
        viewModelScope.launch {
            val res = MuzoApiClient.checkPromoCode(code)
            res.onSuccess { onResult(it) }
                .onFailure { onResult(MuzoPromoCheckResult(valid = false, code = code, message = it.message)) }
        }
    }

    fun redeemPromoCode(code: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = MuzoApiClient.redeemPromoCode(code)
            _isActionLoading.value = false

            result.onSuccess { res ->
                _actionMessage.value = res.message
                onResult(res.success, res.message)
                if (res.success) refresh()
            }.onFailure { error ->
                val msg = error.message ?: "Promo code redemption failed"
                _actionMessage.value = msg
                onResult(false, msg)
            }
        }
    }

    fun regenerateApiKey(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = MuzoApiClient.regenerateApiKey()
            _isActionLoading.value = false

            result.onSuccess { newKey ->
                MuzoAccountManager.setApiKey(getApplication(), newKey)
                _actionMessage.value = "New API key rolled and active across all CDN nodes"
                onResult(true, "New API key live immediately")
                refresh()
            }.onFailure { error ->
                val msg = error.message ?: "Key regeneration failed"
                _actionMessage.value = msg
                onResult(false, msg)
            }
        }
    }

    fun updateSecurityAllowlists(
        allowedIps: List<String>,
        allowedOrigins: List<String>,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = MuzoApiClient.updateSecurityAllowlists(allowedIps, allowedOrigins)
            _isActionLoading.value = false

            result.onSuccess {
                _actionMessage.value = "Zero-Trust allowlists updated"
                onResult(true, "Allowlists updated successfully")
                refresh()
            }.onFailure {
                val msg = it.message ?: "Failed to update allowlists"
                _actionMessage.value = msg
                onResult(false, msg)
            }
        }
    }

    fun runSandboxTest(endpointPath: String, videoId: String) {
        viewModelScope.launch {
            _isSandboxLoading.value = true
            val result = MuzoApiClient.testEndpoint(endpointPath, videoId)
            _sandboxResult.value = result
            _isSandboxLoading.value = false
        }
    }

    fun clearSandboxResult() {
        _sandboxResult.value = null
    }

    fun registerKey(
        name: String,
        username: String,
        email: String,
        password: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = MuzoApiClient.registerAccount(name, username, email, password)
            _isActionLoading.value = false

            result.onSuccess { account ->
                MuzoAccountManager.setAccount(getApplication(), account)
                _actionMessage.value = "Free API Key provisioned and activated!"
                onResult(true, "Key provisioned successfully! 100 req/day active.")
                refresh()
            }.onFailure { error ->
                val msg = error.message ?: "Failed to provision key"
                _actionMessage.value = msg
                onResult(false, msg)
            }
        }
    }

    fun login(username: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = MuzoApiClient.loginAccount(username, password)
            _isActionLoading.value = false

            result.onSuccess { account ->
                MuzoAccountManager.setAccount(getApplication(), account)
                _actionMessage.value = "Logged in as ${account.username ?: username}"
                onResult(true, "Welcome back, ${account.username ?: username}!")
                refresh()
            }.onFailure { error ->
                val msg = error.message ?: "Login failed"
                _actionMessage.value = msg
                onResult(false, msg)
            }
        }
    }

    fun submitSocialPost(postUrl: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isActionLoading.value = true
            val result = MuzoApiClient.submitSocialPost(postUrl)
            _isActionLoading.value = false

            result.onSuccess { msg ->
                _actionMessage.value = msg
                onResult(true, msg)
                refresh()
            }.onFailure { error ->
                val msg = error.message ?: "Submission failed"
                _actionMessage.value = msg
                onResult(false, msg)
            }
        }
    }

    fun clearAccount() {
        MuzoAccountManager.clearAccount(getApplication())
        _actionMessage.value = "Account cleared"
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }
}

