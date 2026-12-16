package com.codetrio.spatialflow.service.automix

import com.codetrio.spatialflow.model.SongItem
import kotlinx.coroutines.flow.MutableStateFlow

data class AutoMixTransitionWindow(
    val startFraction: Float,
    val endFraction: Float,
)

object AutoMixUiState {
    val enabled = MutableStateFlow(false)
    val transitionWindow = MutableStateFlow<AutoMixTransitionWindow?>(null)
    val mixing = MutableStateFlow(false)
    val isProcessing = MutableStateFlow(false)
    val status = MutableStateFlow("")

    // Dot Matrix Sweep Transition State
    val mixProgress = MutableStateFlow(0f)
    val outgoingSong = MutableStateFlow<SongItem?>(null)
    val incomingSong = MutableStateFlow<SongItem?>(null)

    fun resetTransition() {
        mixing.value = false
        mixProgress.value = 0f
        outgoingSong.value = null
        incomingSong.value = null
        transitionWindow.value = null
    }
}
