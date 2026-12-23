package com.codetrio.spatialflow.ui.player.share.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val SPARKLE_COUNT = 6
private const val SPARKLE_LIFETIME_SEC = 1.4f

/**
 * Draw-phase `Modifier.Node` adding a cheap radial gold glow and fixed-seed line-start sparkles
 * behind the active lyric line when a seasonal theme is enabled.
 *
 * - Zero `Modifier.composed` subcomposition overhead.
 * - Reads [positionMsProvider] strictly inside `draw()` (zero Compose recomposition per frame).
 * - Uses a single reused [Path] via `rewind()` and zero allocations in the draw loop.
 */
internal fun Modifier.seasonalActiveLineFx(
    glowColor: Color?,
    sparkleEnabled: Boolean,
    lineStartMs: Long,
    lineIndex: Int,
    seed: Float,
    activeStrengthProvider: () -> Float,
    positionMsProvider: () -> Long,
): Modifier {
    if (glowColor == null && !sparkleEnabled) return this
    return this then SeasonalActiveLineFxElement(
        glowColor = glowColor,
        sparkleEnabled = sparkleEnabled,
        lineStartMs = lineStartMs,
        lineIndex = lineIndex,
        seed = seed,
        activeStrengthProvider = activeStrengthProvider,
        positionMsProvider = positionMsProvider,
    )
}

private data class SeasonalActiveLineFxElement(
    val glowColor: Color?,
    val sparkleEnabled: Boolean,
    val lineStartMs: Long,
    val lineIndex: Int,
    val seed: Float,
    val activeStrengthProvider: () -> Float,
    val positionMsProvider: () -> Long,
) : ModifierNodeElement<SeasonalActiveLineFxNode>() {
    override fun create() = SeasonalActiveLineFxNode(
        glowColor = glowColor,
        sparkleEnabled = sparkleEnabled,
        lineStartMs = lineStartMs,
        lineIndex = lineIndex,
        seed = seed,
        activeStrengthProvider = activeStrengthProvider,
        positionMsProvider = positionMsProvider,
    )

    override fun update(node: SeasonalActiveLineFxNode) {
        node.updateParams(
            glowColor = glowColor,
            sparkleEnabled = sparkleEnabled,
            lineStartMs = lineStartMs,
            lineIndex = lineIndex,
            seed = seed,
            activeStrengthProvider = activeStrengthProvider,
            positionMsProvider = positionMsProvider,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "seasonalActiveLineFx"
    }
}

private class SeasonalActiveLineFxNode(
    private var glowColor: Color?,
    private var sparkleEnabled: Boolean,
    private var lineStartMs: Long,
    private var lineIndex: Int,
    private var seed: Float,
    private var activeStrengthProvider: () -> Float,
    private var positionMsProvider: () -> Long,
) : DrawModifierNode, Modifier.Node() {

    private val sparklePath = Path()
    private var cachedGlowW = -1f
    private var cachedGlowH = -1f
    private var cachedGlowColor: Color? = null
    private var cachedGlowBrush: Brush? = null

    fun updateParams(
        glowColor: Color?,
        sparkleEnabled: Boolean,
        lineStartMs: Long,
        lineIndex: Int,
        seed: Float,
        activeStrengthProvider: () -> Float,
        positionMsProvider: () -> Long,
    ) {
        this.glowColor = glowColor
        this.sparkleEnabled = sparkleEnabled
        this.lineStartMs = lineStartMs
        this.lineIndex = lineIndex
        this.seed = seed
        this.activeStrengthProvider = activeStrengthProvider
        this.positionMsProvider = positionMsProvider
    }

    override fun ContentDrawScope.draw() {
        val activeStrength = activeStrengthProvider().coerceIn(0f, 1f)
        val w = size.width
        val h = size.height

        // 1. Cheap radial gold glow behind the active line (zero real-time blur)
        val gColor = glowColor
        if (gColor != null && activeStrength > 0.01f && w > 1f && h > 1f) {
            if (cachedGlowBrush == null || cachedGlowW != w || cachedGlowH != h || cachedGlowColor != gColor) {
                cachedGlowW = w
                cachedGlowH = h
                cachedGlowColor = gColor
                val radius = maxOf(w * 0.56f, h * 1.45f)
                cachedGlowBrush = Brush.radialGradient(
                    colors = listOf(gColor.copy(alpha = 0.30f), gColor.copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(w * 0.45f, h * 0.5f),
                    radius = radius,
                )
            }
            cachedGlowBrush?.let { brush ->
                drawRect(brush = brush, alpha = activeStrength)
            }
        }

        drawContent()

        // 2. Fixed-seed 4-point star sparkles appearing smoothly at line start
        if (sparkleEnabled && gColor != null && w > 1f && h > 1f) {
            val elapsedSec = ((positionMsProvider() - lineStartMs) / 1000f)
            if (elapsedSec in 0f..SPARKLE_LIFETIME_SEC) {
                val baseHash = (lineIndex + 1) * 19.31f + seed * 7.13f
                val maxStarR = (h * 0.16f).coerceIn(3f, 14f)
                for (i in 0 until SPARKLE_COUNT) {
                    val delaySec = i * 0.07f
                    val localT = (elapsedSec - delaySec) / (SPARKLE_LIFETIME_SEC - delaySec).coerceAtLeast(0.4f)
                    if (localT <= 0f || localT >= 1f) continue

                    val r1 = pseudoRand(baseHash + i * 3.7f)
                    val r2 = pseudoRand(baseHash + i * 11.3f)
                    val r3 = pseudoRand(baseHash + i * 23.9f)

                    val startX = w * (0.04f + 0.88f * r1)
                    val startY = h * (0.12f + 0.76f * r2)
                    val driftAngle = r3 * (2f * PI.toFloat())
                    val driftDist = h * 0.28f * localT
                    val cx = startX + cos(driftAngle) * driftDist
                    val cy = startY + sin(driftAngle) * driftDist - h * 0.14f * localT

                    // Smooth pop-in & twinkle fade-out
                    val env = sin(localT * PI.toFloat())
                    val starR = maxStarR * (0.55f + 0.55f * r3) * (0.35f + 0.65f * env)
                    val innerR = starR * 0.28f
                    val alpha = (env * 0.90f).coerceIn(0f, 1f)

                    sparklePath.rewind()
                    sparklePath.moveTo(cx, cy - starR)
                    sparklePath.lineTo(cx + innerR, cy - innerR)
                    sparklePath.lineTo(cx + starR, cy)
                    sparklePath.lineTo(cx + innerR, cy + innerR)
                    sparklePath.lineTo(cx, cy + starR)
                    sparklePath.lineTo(cx - innerR, cy + innerR)
                    sparklePath.lineTo(cx - starR, cy)
                    sparklePath.lineTo(cx - innerR, cy - innerR)
                    sparklePath.close()

                    drawPath(path = sparklePath, color = gColor, alpha = alpha)
                    drawCircle(color = Color.White, radius = innerR * 0.95f, center = Offset(cx, cy), alpha = alpha * 0.85f)
                }
            }
        }
    }

    private fun pseudoRand(x: Float): Float {
        val s = sin(x * 12.9898f) * 43758.5453f
        return s - kotlin.math.floor(s)
    }
}
