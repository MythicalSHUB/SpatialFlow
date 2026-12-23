package com.codetrio.spatialflow.ui.player.share.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Picture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.yield
import kotlin.coroutines.resume

private const val TAG = "SpatialVideoRenderer"
private const val MAX_SETTLE_YIELDS = 6
private const val BLANK_CHECK_COLS = 36
private const val BLANK_CHECK_ROWS = 64

internal class RenderedVideoFrame(val bitmap: Bitmap, val width: Int, val height: Int)

/**
 * Renders a Compose hierarchy offscreen on a manual [BroadcastFrameClock], advancing and
 * capturing one deterministic frame per video timestamp for Media3 Transformer.
 */
internal class VideoFrameRenderer(
    private val host: ViewGroup,
    val width: Int,
    initialHeight: Int,
    content: @Composable () -> Unit,
) {
    val height: Int = initialHeight
    private val clock = BroadcastFrameClock()
    private val main = Handler(Looper.getMainLooper())
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock + SupervisorJob())
    private val recomposer = Recomposer(scope.coroutineContext)
    private var frameNanos = 1_000_000_000L

    private var onGpu = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    private var gpuFrame: Bitmap? = null
    private val softwareFrames = arrayOfNulls<Bitmap>(2)
    private var softwareTurn = 0

    var lastFrame: RenderedVideoFrame? = null
        private set

    private var gpuFrames = 0
    private var softwareFrameCount = 0
    private var stoodIn = 0
    private var softwareFailed = false
    private val advanceSamplesUs = ArrayList<Long>(512)
    private val captureSamplesUs = ArrayList<Long>(512)

    private val view = ComposeView(host.context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        setParentCompositionContext(recomposer)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent(content)
    }

    init {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        host.addView(view, ViewGroup.LayoutParams(width, height))
        layOut()
    }

    suspend fun advance(frameMs: Double) {
        val t0 = System.nanoTime()
        Trace.beginSection("SpatialFlow.VideoFrameRenderer.advance")
        try {
            frameNanos += (frameMs * 1_000_000.0).toLong()
            Snapshot.sendApplyNotifications()
            if (!clock.hasAwaiters) {
                var turns = 0
                while (!clock.hasAwaiters && turns < MAX_SETTLE_YIELDS) {
                    nextTurn()
                    turns++
                }
            }
            if (clock.hasAwaiters) clock.sendFrame(frameNanos)
            Snapshot.sendApplyNotifications()
            nextTurn()
        } finally {
            Trace.endSection()
            advanceSamplesUs.add((System.nanoTime() - t0) / 1000L)
        }
    }

    suspend fun warmUp(frames: Int) {
        repeat(frames) {
            advance(0.0)
            capture()
        }
    }

    suspend fun capture(): RenderedVideoFrame {
        val t0 = System.nanoTime()
        Trace.beginSection("SpatialFlow.VideoFrameRenderer.capture")
        try {
            layOut()
            if (onGpu && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                captureOnGpu()?.let { return it }
                onGpu = false
            }
            captureInSoftware()?.let { return it }
            stoodIn++
            return checkNotNull(lastFrame) { "Offscreen video frame came out empty" }
        } finally {
            Trace.endSection()
            captureSamplesUs.add((System.nanoTime() - t0) / 1000L)
        }
    }

    fun summary(): String {
        val adv = formatStats(advanceSamplesUs)
        val cap = formatStats(captureSamplesUs)
        return "gpu=$gpuFrames sw=$softwareFrameCount stoodIn=$stoodIn mode=${if (onGpu) "gpu" else "sw"} advance=[$adv] capture=[$cap]"
    }

    private fun formatStats(samples: List<Long>): String {
        if (samples.isEmpty()) return "n=0"
        val sorted = samples.sorted()
        val avg = sorted.sum() / sorted.size
        val p95 = sorted[((sorted.size - 1) * 95 / 100).coerceIn(0, sorted.lastIndex)]
        return "avg=${avg}us p95=${p95}us"
    }

    fun release() {
        gpuFrame?.recycle()
        gpuFrame = null
        softwareFrames.forEach { it?.recycle() }
        softwareFrames.fill(null)
        lastFrame = null
        view.disposeComposition()
        host.removeView(view)
        recomposer.cancel()
        scope.cancel()
    }

    private fun layOut() {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    private suspend fun nextTurn() {
        yield()
        suspendCancellableCoroutine { continuation -> main.post { continuation.resume(Unit) } }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun captureOnGpu(): RenderedVideoFrame? {
        val copy = runCatching {
            val drawn = Bitmap.createBitmap(HardwarePicture(view, width, height))
            try {
                checkNotNull(drawn.copy(Bitmap.Config.ARGB_8888, false)) { "GPU frame readback failed" }
            } finally {
                drawn.recycle()
            }
        }.onFailure { Log.w(TAG, "GPU frame capture failed, falling back to software", it) }.getOrNull() ?: return null
        val frame = RenderedVideoFrame(copy, width, height)
        if (gpuFrames < 3 && frame.isBlank()) {
            Log.w(TAG, "GPU frame came back blank after $gpuFrames frames, falling back to software")
            copy.recycle()
            return null
        }
        gpuFrame?.recycle()
        gpuFrame = copy
        gpuFrames++
        lastFrame = frame
        return frame
    }

    private fun captureInSoftware(): RenderedVideoFrame? {
        val existing = softwareFrames[softwareTurn]
        val bitmap = if (existing != null && existing.width == width && existing.height == height) {
            existing
        } else {
            existing?.recycle()
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { softwareFrames[softwareTurn] = it }
        }
        val frame = runCatching {
            bitmap.eraseColor(Color.TRANSPARENT)
            view.draw(Canvas(bitmap))
            RenderedVideoFrame(bitmap, width, height)
        }.onFailure {
            if (!softwareFailed) Log.w(TAG, "Software frame capture failed", it)
            softwareFailed = true
        }.getOrNull()
        if (frame == null || frame.isBlank()) return null
        softwareTurn = 1 - softwareTurn
        softwareFrameCount++
        lastFrame = frame
        return frame
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private class HardwarePicture(
    private val view: View,
    private val pictureWidth: Int,
    private val pictureHeight: Int,
) : Picture() {
    override fun beginRecording(width: Int, height: Int): Canvas = Canvas()
    override fun endRecording() = Unit
    override fun getWidth(): Int = pictureWidth
    override fun getHeight(): Int = pictureHeight
    override fun requiresHardwareAcceleration(): Boolean = true
    override fun draw(canvas: Canvas) {
        view.draw(canvas)
    }
}

private fun RenderedVideoFrame.isBlank(): Boolean {
    for (row in 0 until BLANK_CHECK_ROWS) {
        val y = (row * height + height / 2) / BLANK_CHECK_ROWS
        for (column in 0 until BLANK_CHECK_COLS) {
            val x = (column * width + width / 2) / BLANK_CHECK_COLS
            if (Color.alpha(bitmap.getPixel(x, y)) != 0) return false
        }
    }
    return true
}
