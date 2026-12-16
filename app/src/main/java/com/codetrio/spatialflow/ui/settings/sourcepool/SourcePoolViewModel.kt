package com.codetrio.spatialflow.ui.settings.sourcepool

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codetrio.spatialflow.data.sourcepool.SourceCategoryStatus
import com.codetrio.spatialflow.data.sourcepool.SourcePoolClient
import com.codetrio.spatialflow.data.sourcepool.SourcePoolSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SourcePoolUiState {
    object Loading : SourcePoolUiState
    data class Success(
        val summary: SourcePoolSummary,
        val categories: List<SourceCategoryStatus>,
        val isKeyConfigured: Boolean = false,
        val isRefreshing: Boolean = false,
        val lastFetchTimeMs: Long = System.currentTimeMillis(),
        val errorMessage: String? = null
    ) : SourcePoolUiState
    data class Error(val message: String) : SourcePoolUiState
}

class SourcePoolViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<SourcePoolUiState>(SourcePoolUiState.Loading)
    val uiState: StateFlow<SourcePoolUiState> = _uiState.asStateFlow()

    val isQuotaExceeded: StateFlow<Boolean> = com.codetrio.spatialflow.util.QualityModeSelector.dailyQuotaExceededFlow

    init {
        loadData(isInitial = true)
    }

    fun refresh() {
        val current = _uiState.value
        if (current is SourcePoolUiState.Success) {
            _uiState.value = current.copy(isRefreshing = true, errorMessage = null)
        }
        loadData(isInitial = false)
    }

    private fun loadData(isInitial: Boolean) {
        viewModelScope.launch {
            if (isInitial && _uiState.value !is SourcePoolUiState.Success) {
                _uiState.value = SourcePoolUiState.Loading
            }

            val context = getApplication<Application>()
            withContext(Dispatchers.IO) {
                com.codetrio.spatialflow.util.QualityModeSelector.init(context)
                com.codetrio.spatialflow.util.QualityModeSelector.isDailyLosslessQuotaExceeded(context)
            }
            val statusResult = SourcePoolClient.fetchStatus(context)

            statusResult.onSuccess { statusResp ->
                val summary = SourcePoolClient.computeSummary(statusResp)
                _uiState.value = SourcePoolUiState.Success(
                    summary = summary,
                    categories = statusResp.resolvedCategories(),
                    isKeyConfigured = com.codetrio.spatialflow.BuildConfig.SOURCE_POOL_KEY.isNotBlank(),
                    isRefreshing = false,
                    lastFetchTimeMs = System.currentTimeMillis(),
                    errorMessage = null
                )
            }.onFailure { error ->
                val prev = _uiState.value as? SourcePoolUiState.Success
                if (prev != null) {
                    _uiState.value = prev.copy(
                        isRefreshing = false,
                        errorMessage = error.message ?: "Failed to connect to gateway"
                    )
                } else {
                    // Graceful fallback dashboard instead of an empty black screen
                    val fallbackSummary = SourcePoolSummary(
                        totalEntries = 0,
                        totalAlive = 0,
                        totalPremium = 0,
                        totalDead = 0,
                        totalPending = 0,
                        averageUptimePct = null,
                        overallHealth = com.codetrio.spatialflow.data.sourcepool.HealthVerdict.DEGRADED,
                        lastGeneratedAt = null
                    )
                    _uiState.value = SourcePoolUiState.Success(
                        summary = fallbackSummary,
                        categories = emptyList(),
                        isKeyConfigured = false,
                        isRefreshing = false,
                        lastFetchTimeMs = System.currentTimeMillis(),
                        errorMessage = error.message ?: "Failed to connect to gateway"
                    )
                }
            }
        }
    }
}
