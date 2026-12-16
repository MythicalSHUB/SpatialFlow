package com.codetrio.spatialflow.ui.player

import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

internal object ArtworkMorph {
    val LyricsOpenSpring = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = 230f,
        visibilityThreshold = 0.0005f,
    )

    val LyricsCloseSpring = spring<Float>(
        dampingRatio = 1f,
        stiffness = 280f,
        visibilityThreshold = 0.0005f,
    )

    val LyricsHeaderCornerRadius = 10.dp
    val ExpandedCornerRadius = 12.dp
    val HeaderShadowElevation = 6.dp

    fun computeScale(
        sheetT: Float,
        lyricsT: Float,
        miniSizePx: Float,
        fullSizePx: Float,
        appBarScale: Float,
        artworkScale: Float,
    ): Float {
        val normalScale = lerp(miniSizePx / fullSizePx, 1f, sheetT)
        return lerp(normalScale, appBarScale, lyricsT.coerceIn(0f, 1f)) * artworkScale
    }

    fun computeTranslationX(
        sheetT: Float,
        lyricsT: Float,
        xStartPx: Float,
        xEndPx: Float,
        appBarX: Float,
        dismissOffsetPx: Float,
    ): Float {
        val normalX = lerp(xStartPx, xEndPx, sheetT)
        return lerp(normalX, appBarX, lyricsT) + dismissOffsetPx
    }

    fun computeTranslationY(
        sheetT: Float,
        lyricsT: Float,
        yStartPx: Float,
        yEndPx: Float,
        appBarY: Float,
    ): Float {
        val normalY = lerp(yStartPx, yEndPx, sheetT)
        return lerp(normalY, appBarY, lyricsT)
    }

    fun computeCornerRadiusPx(
        sheetT: Float,
        lyricsT: Float,
        fullSizePx: Float,
        expandedCornerRadiusPx: Float,
        appBarCornerRadiusPx: Float,
    ): Float {
        val normalCornerRadius = lerp(fullSizePx / 2f, expandedCornerRadiusPx, sheetT)
        return lerp(normalCornerRadius, appBarCornerRadiusPx, lyricsT).coerceAtLeast(0f)
    }
}

internal class MutableRoundedShape(
    initialRadiusPx: Float = 0f,
) : Shape {
    var radiusPx: Float = initialRadiusPx
    private var lastRadiusPx: Float = Float.NaN
    private var lastSize: Size = Size.Unspecified
    private var cachedOutline: Outline? = null

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val r = radiusPx.coerceAtLeast(0f)
        val cached = cachedOutline
        if (cached != null && lastRadiusPx == r && lastSize == size) {
            return cached
        }
        val outline = Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(r, r),
            )
        )
        lastRadiusPx = r
        lastSize = size
        cachedOutline = outline
        return outline
    }
}
