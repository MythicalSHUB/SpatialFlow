package com.codetrio.spatialflow.service.quality

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state holder for Realtime Quality Upgrade events.
 * Coordinates celebratory shimmer-sweep animations between DynamicIslandMiniPlayer
 * and the Full Player Seekbar Format Pill, and delivers real-time attempt telemetry
 * to the Player Bottom Sheet.
 */
object QualityUpgradeUiState {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var dismissJob: Job? = null

    private val _isUpgrading = MutableStateFlow(false)
    val isUpgrading: StateFlow<Boolean> = _isUpgrading.asStateFlow()

    private val _isUpgraded = MutableStateFlow(false)
    val isUpgraded: StateFlow<Boolean> = _isUpgraded.asStateFlow()

    private val _upgradedFormat = MutableStateFlow<String?>(null)
    val upgradedFormat: StateFlow<String?> = _upgradedFormat.asStateFlow()

    private val _attemptCount = MutableStateFlow(0)
    val attemptCount: StateFlow<Int> = _attemptCount.asStateFlow()

    private val _currentStatusMessage = MutableStateFlow("")
    val currentStatusMessage: StateFlow<String> = _currentStatusMessage.asStateFlow()

    private val _lastResolvedProvider = MutableStateFlow<String?>(null)
    val lastResolvedProvider: StateFlow<String?> = _lastResolvedProvider.asStateFlow()

    fun notifyUpgradeStarted(formatTag: String? = null, initialMessage: String = "Searching lossless sources (Try 1)") {
        dismissJob?.cancel()
        _isUpgraded.value = false
        _upgradedFormat.value = formatTag
        _isUpgrading.value = true
        _attemptCount.value = 1
        _currentStatusMessage.value = initialMessage
    }

    fun updateProgress(attempt: Int, message: String) {
        _attemptCount.value = attempt
        _currentStatusMessage.value = message
    }

    fun notifyUpgradeCompleted(formatTag: String? = null, providerName: String? = null, displayDurationMs: Long = 3400L) {
        dismissJob?.cancel()
        _isUpgrading.value = false
        _isUpgraded.value = true
        _upgradedFormat.value = formatTag
        _lastResolvedProvider.value = providerName
        _currentStatusMessage.value = "Upgraded to ${formatTag ?: "Lossless"} via ${providerName ?: "Lossless Pool"}"

        dismissJob = scope.launch {
            delay(displayDurationMs)
            _isUpgraded.value = false
        }
    }

    fun notifyUpgradeFailed(message: String = "No lossless copy found within duration tolerance") {
        dismissJob?.cancel()
        _isUpgrading.value = false
        _isUpgraded.value = false
        _currentStatusMessage.value = message
    }

    fun reset() {
        dismissJob?.cancel()
        _isUpgrading.value = false
        _isUpgraded.value = false
        _upgradedFormat.value = null
        _attemptCount.value = 0
        _currentStatusMessage.value = ""
    }
}
