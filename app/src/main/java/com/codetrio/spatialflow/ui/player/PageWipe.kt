package com.codetrio.spatialflow.ui.player

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.codetrio.spatialflow.ui.animation.AppMotion
import kotlin.math.abs

fun Modifier.pageWipeTransform(
    pageOffsetProvider: () -> Float,
    maxDriftFraction: Float = 0.18f,
    maxBlur: Dp = 14.dp,
    enableBlur: Boolean = true,
): Modifier = graphicsLayer {
    val pageOffset = pageOffsetProvider()
    val absOffset = abs(pageOffset)
    val fraction = absOffset.coerceIn(0f, 1f)

    val scale = lerp(1f, 0.88f, fraction)
    scaleX = scale
    scaleY = scale
    translationX = pageOffset * (size.width * maxDriftFraction)
    alpha = lerp(1f, 0.35f, fraction)

    if (enableBlur && AppMotion.elementBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val blurPx = (maxBlur.toPx() * fraction)
        renderEffect = if (absOffset > 0.001f && blurPx > 0.5f) {
            BlurEffect(blurPx, blurPx, TileMode.Decal)
        } else {
            null
        }
    } else {
        renderEffect = null
    }
}
