package com.codetrio.spatialflow.ui.library.recap.story.timeline

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.scenes.RecapTransitionStyle
import com.codetrio.spatialflow.ui.library.recap.story.scenes.findTransitionWindow

/**
 * Deterministic timeline controller shared by live 60/120 fps playback
 * AND offline PNG / 60 fps MP4 export (single source of truth in [RecapScene] / `RecapMotion`).
 *
 * Read [positionMs] inside draw/graphicsLayer lambdas to maintain zero
 * composable-tree recompositions during playback.
 */
@Stable
class RecapTimeline(
    val totalDurationMs: Long = RecapScene.TOTAL_DURATION_MS,
    val scenes: List<RecapScene> = RecapScene.All
) {
    var positionMs by mutableLongStateOf(0L)
        private set

    var isHeld by mutableStateOf(false)
        private set

    var isCompleted by mutableStateOf(false)
        private set

    val currentScene: RecapScene
        get() = RecapScene.sceneAt(positionMs)

    val currentSceneIndex: Int
        get() = currentScene.index

    fun tick(deltaMs: Long) {
        if (isHeld || isCompleted) return
        val clampedDelta = deltaMs.coerceIn(0L, 100L)
        val next = positionMs + clampedDelta
        if (next >= totalDurationMs) {
            positionMs = totalDurationMs
            isCompleted = true
        } else {
            positionMs = next
        }
    }

    /** Exact seek used by taps, progress bar scrub, and deterministic MP4 frame capture. */
    fun seekTo(targetMs: Long) {
        positionMs = targetMs.coerceIn(0L, totalDurationMs)
        isCompleted = positionMs >= totalDurationMs
    }

    fun setHold(held: Boolean) {
        isHeld = held
    }

    fun restart() {
        positionMs = 0L
        isCompleted = false
        isHeld = false
    }

    /** Advances to the next scene; returns false if already on the final scene. */
    fun stepForward(): Boolean {
        val idx = currentSceneIndex
        return if (idx < scenes.lastIndex) {
            seekTo(scenes[idx + 1].startMs)
            true
        } else {
            seekTo(totalDurationMs)
            false
        }
    }

    /**
     * Instagram/Photos story back behavior:
     * restarts current scene if > 700 ms in; otherwise jumps to previous scene.
     */
    fun stepBackward(): Boolean {
        val current = currentScene
        val elapsedInScene = positionMs - current.startMs
        if (elapsedInScene > 700L && current.index > 0) {
            seekTo(current.startMs)
            return true
        }
        return if (current.index > 0) {
            seekTo(scenes[current.index - 1].startMs)
            true
        } else {
            seekTo(0L)
            false
        }
    }

    /** Progress [0f..1f] for a specific story progress segment bar. */
    fun segmentProgress(scene: RecapScene, timeMs: Long = positionMs): Float {
        return when {
            timeMs >= scene.endMs -> 1f
            timeMs <= scene.startMs -> 0f
            else -> ((timeMs - scene.startMs).toFloat() / scene.durationMs.toFloat()).coerceIn(0f, 1f)
        }
    }

    /**
     * Returns overlapping scene transition info at [timeMs] across all 12 scene boundaries,
     * delegated to the unified [findTransitionWindow] table used by [RecapStoryStage].
     */
    fun overlapWindowAt(timeMs: Long): SceneOverlap {
        val t = timeMs.coerceIn(0L, totalDurationMs)
        val window = findTransitionWindow(t)
        return if (window != null) {
            SceneOverlap(
                outgoing = window.outgoing,
                incoming = window.incoming,
                progress = window.progress,
                style = window.style
            )
        } else {
            SceneOverlap(outgoing = null, incoming = RecapScene.sceneAt(t), progress = 1f)
        }
    }

    data class SceneOverlap(
        val outgoing: RecapScene?,
        val incoming: RecapScene,
        val progress: Float,
        val style: RecapTransitionStyle? = null
    )
}
