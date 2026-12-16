package com.codetrio.spatialflow.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch

import com.shashwat.liquidass.Backdrop
import com.shashwat.liquidass.backdrops.LayerBackdrop
import com.shashwat.liquidass.backdrops.layerBackdrop as liquidassLayerBackdrop
import com.shashwat.liquidass.backdrops.rememberLayerBackdrop
import com.shashwat.liquidass.drawBackdrop
import com.shashwat.liquidass.effects.blur
import com.shashwat.liquidass.effects.colorControls
import com.shashwat.liquidass.effects.ios27Glass
import com.shashwat.liquidass.effects.lens
import com.shashwat.liquidass.effects.vibrancy
import com.codetrio.spatialflow.ui.theme.LocalAppBackdrop
import com.codetrio.spatialflow.ui.theme.LocalAppHazeState

val LiquidGlassPressSpring = spring<Float>(
    dampingRatio = 0.5f,
    stiffness = 300f,
    visibilityThreshold = 0.001f
)

/**
 * Configuration data class for Liquid Glass optics, shapes, and colors.
 * Values are strictly preserved from SpatialFlow's baseline design.
 */
@Immutable
data class LiquidGlassConfig(
    val blurRadius: Dp = 24.dp,
    val glassBodyColor: Color = Color(0xFF1E1E26).copy(alpha = 0.50f),
    val tintColor: Color = Color.White.copy(alpha = 0.08f),
    val contentColor: Color = Color.White,
    val shape: Shape = CircleShape,
    val borderWidth: Dp = 1.dp,
    val borderBrush: Brush? = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.38f),
            Color.White.copy(alpha = 0.08f)
        )
    )
)

@Composable
fun rememberDefaultLiquidGlassConfig(
    shape: Shape = CircleShape
): LiquidGlassConfig {
    val isDark = isSystemInDarkTheme()
    val settings = rememberLiquidGlassSettings()
    return remember(isDark, shape, settings.surfaceOpacity, settings.borderOpacity) {
        if (isDark) {
            LiquidGlassConfig(
                blurRadius = 24.dp,
                glassBodyColor = Color(0xFF1E1E26).copy(alpha = settings.surfaceOpacity),
                tintColor = Color.White.copy(alpha = 0.08f),
                contentColor = Color.White,
                shape = shape,
                borderBrush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = settings.borderOpacity),
                        Color.White.copy(alpha = (settings.borderOpacity * 0.21f).coerceIn(0f, 1f))
                    )
                )
            )
        } else {
            val lightSurfaceAlpha = (settings.surfaceOpacity + 0.20f).coerceIn(0.10f, 0.92f)
            val lightBorderAlpha = (settings.borderOpacity + 0.42f).coerceIn(0.15f, 1.0f)
            LiquidGlassConfig(
                blurRadius = 24.dp,
                glassBodyColor = Color.White.copy(alpha = lightSurfaceAlpha),
                tintColor = Color.White.copy(alpha = 0.25f),
                contentColor = Color(0xFF1C1B1F),
                shape = shape,
                borderBrush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = lightBorderAlpha),
                        Color.Black.copy(alpha = 0.08f)
                    )
                )
            )
        }
    }
}

// =========================================================================
// 1. PERFORMANCE ENGINE: liquidass LayerBackdrop (single-pass + hasConsumers + frozen)
// =========================================================================

@Composable
fun rememberThrottledBackdrop(
    color: Color = Color.Transparent,
    minIntervalMillis: Long = 100L,
): LayerBackdrop {
    val settings = rememberLiquidGlassSettings()
    val effectiveInterval = if (minIntervalMillis == 100L) settings.throttleIntervalMs else minIntervalMillis
    val onDraw: ContentDrawScope.() -> Unit = remember(color) {
        if (color.isSpecified && color != Color.Transparent) {
            {
                drawRect(color)
                drawContent()
            }
        } else {
            { drawContent() }
        }
    }
    return rememberLayerBackdrop(
        minIntervalMillis = effectiveInterval,
        onDraw = onDraw
    )
}

fun Modifier.throttledLayerBackdrop(
    backdrop: Backdrop?,
    frozen: () -> Boolean = { false }
): Modifier = when (backdrop) {
    is LayerBackdrop -> this.liquidassLayerBackdrop(backdrop, frozen = frozen)
    else -> this
}

/**
 * Builds the shared Liquid Glass optics modifier using [LiquidGlassSettings] and `liquidass`'s
 * `backdropScale`, `fpsLimit`, `blur(px * contentScale)`, and either Classic Lens or iOS 27 Glass.
 */
@Composable
fun rememberSpatialLiquidGlassModifier(
    backdrop: Backdrop?,
    hazeState: HazeState?,
    shape: Shape,
    config: LiquidGlassConfig,
    settings: LiquidGlassSettings = rememberLiquidGlassSettings(),
    isDark: Boolean = isSystemInDarkTheme(),
    surfaceColorOverride: Color? = null,
    saturationMultiplier: Float = 1f
): Modifier {
    val hazeStyle = remember(config.blurRadius, config.glassBodyColor, config.tintColor) {
        HazeStyle(
            backgroundColor = config.glassBodyColor,
            blurRadius = config.blurRadius,
            tint = HazeDefaults.tint(config.tintColor),
            noiseFactor = 0.05f
        )
    }

    val density = LocalDensity.current
    val blurPx = remember(density, settings.blurRadiusDp) {
        with(density) { settings.blurRadiusDp.dp.toPx() }
    }
    val lensHeightPx = remember(density, settings.refractionHeightDp) {
        with(density) { settings.refractionHeightDp.dp.toPx() }
    }
    val lensAmountPx = remember(density, settings.refractionAmountDp) {
        with(density) { settings.refractionAmountDp.dp.toPx() }
    }
    val effectiveSurfaceColor = surfaceColorOverride ?: config.glassBodyColor

    return remember(
        backdrop,
        hazeState,
        hazeStyle,
        shape,
        effectiveSurfaceColor,
        settings,
        isDark,
        blurPx,
        lensHeightPx,
        lensAmountPx,
        saturationMultiplier
    ) {
        if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                backdropScale = settings.backdropScale,
                fpsLimit = settings.fpsLimit,
                effects = {
                    if (settings.shaderStyle == LiquidGlassShaderStyle.IOS27_GLASS) {
                        val scaledBlur = blurPx * contentScale
                        if (scaledBlur > 0f) blur(scaledBlur)
                        val look = settings.toIos27Look(isDark).let {
                            if (saturationMultiplier != 1f) it.copy(saturation = (it.saturation * saturationMultiplier).coerceIn(0.5f, 3f)) else it
                        }
                        ios27Glass(
                            glassColor = effectiveSurfaceColor,
                            look = look,
                            isDark = isDark
                        )
                    } else {
                        if (settings.vibrancy) vibrancy()
                        colorControls(
                            brightness = settings.brightness,
                            contrast = settings.contrast,
                            saturation = (settings.saturation * saturationMultiplier).coerceIn(0.5f, 3f)
                        )
                        val scaledBlur = blurPx * contentScale
                        if (scaledBlur > 0f) blur(scaledBlur)
                        lens(
                            refractionHeight = lensHeightPx * contentScale,
                            refractionAmount = lensAmountPx * contentScale,
                            depthEffect = settings.depthEffect,
                            chromaticAberration = settings.chromaticAberration,
                            dispersion = if (settings.chromaticAberration) settings.dispersion else 0f
                        )
                    }
                },
                onDrawBackdrop = { drawBackdrop ->
                    drawBackdrop()
                },
                onDrawSurface = if (settings.shaderStyle == LiquidGlassShaderStyle.IOS27_GLASS) {
                    null
                } else {
                    { drawRect(effectiveSurfaceColor) }
                }
            )
        } else if (hazeState != null) {
            Modifier.hazeEffect(state = hazeState, style = hazeStyle)
        } else {
            Modifier.drawBehind {
                drawRect(effectiveSurfaceColor)
            }
        }
    }
}

// =========================================================================
// 2. LIQUID GLASS ACTION BUTTON (Single interactive circle / shaped button)
// =========================================================================

@Composable
fun LiquidGlassActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    hazeState: HazeState? = null,
    backdrop: Backdrop? = null,
    config: LiquidGlassConfig? = null
) {
    LiquidGlassActionButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
        hazeState = hazeState,
        backdrop = backdrop,
        config = config
    ) { contentColor ->
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun LiquidGlassActionButton(
    onClick: () -> Unit,
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    hazeState: HazeState? = null,
    backdrop: Backdrop? = null,
    config: LiquidGlassConfig? = null
) {
    LiquidGlassActionButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
        hazeState = hazeState,
        backdrop = backdrop,
        config = config
    ) { contentColor ->
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun LiquidGlassActionButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    hazeState: HazeState? = null,
    backdrop: Backdrop? = null,
    config: LiquidGlassConfig? = null,
    content: @Composable (contentColor: Color) -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val pressProgress = remember { Animatable(0f) }
    val effectiveHazeState = hazeState
    val effectiveBackdrop = backdrop

    val effectiveConfig = config ?: rememberDefaultLiquidGlassConfig(CircleShape)
    val glassOpticsModifier = rememberSpatialLiquidGlassModifier(
        backdrop = effectiveBackdrop,
        hazeState = effectiveHazeState,
        shape = effectiveConfig.shape,
        config = effectiveConfig
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val scale = lerp(1f, 0.92f, pressProgress.value)
                scaleX = scale
                scaleY = scale
                clip = true
                shape = effectiveConfig.shape
            }
            .clip(effectiveConfig.shape)
            .then(glassOpticsModifier)
            .then(
                if (effectiveConfig.borderBrush != null && effectiveConfig.borderWidth > 0.dp) {
                    Modifier.border(effectiveConfig.borderWidth, effectiveConfig.borderBrush, effectiveConfig.shape)
                } else Modifier
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    animationScope.launch { pressProgress.animateTo(1f, LiquidGlassPressSpring) }
                    waitForUpOrCancellation()
                    animationScope.launch { pressProgress.animateTo(0f, LiquidGlassPressSpring) }
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content(effectiveConfig.contentColor)
    }
}

// =========================================================================
// 3. LIQUID GLASS ACTION PILL (Header back button + title + action capsule)
// =========================================================================

/**
 * Universal Liquid Glass Action Pill for Header Navigation & Grouped Controls.
 *
 * Uses SpatialFlow's exact optical values (lens refraction, blur, saturation, contrast, tint)
 * with a 48.dp capsule shape and spring touch interactions.
 */
@Composable
fun LiquidGlassActionPill(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    config: LiquidGlassConfig? = null,
    content: @Composable RowScope.() -> Unit
) {
    val appHazeState = LocalAppHazeState.current
    val effectiveHazeState = hazeState ?: appHazeState
    val appBackdrop = LocalAppBackdrop.current
    val effectiveBackdrop = backdrop ?: appBackdrop

    val effectiveConfig = config ?: rememberDefaultLiquidGlassConfig(shape)
    val glassOpticsModifier = rememberSpatialLiquidGlassModifier(
        backdrop = effectiveBackdrop,
        hazeState = effectiveHazeState,
        shape = shape,
        config = effectiveConfig
    )

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .then(glassOpticsModifier)
            .then(
                if (effectiveConfig.borderBrush != null && effectiveConfig.borderWidth > 0.dp) {
                    Modifier.border(effectiveConfig.borderWidth, effectiveConfig.borderBrush, shape)
                } else Modifier
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Icon button for use inside LiquidGlassActionPill with spring feedback.
 */
@Composable
fun LiquidGlassPillIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    val animationScope = rememberCoroutineScope()
    val pressProgress = remember { Animatable(0f) }
    val effectiveTint = if (tint != Color.Unspecified) tint
        else if (isSystemInDarkTheme()) Color.White else Color(0xFF1C1B1F)

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                val scale = lerp(1f, 0.90f, pressProgress.value)
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    animationScope.launch { pressProgress.animateTo(1f, LiquidGlassPressSpring) }
                    waitForUpOrCancellation()
                    animationScope.launch { pressProgress.animateTo(0f, LiquidGlassPressSpring) }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = effectiveTint,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * Painter overload for LiquidGlassPillIconButton with spring feedback.
 */
@Composable
fun LiquidGlassPillIconButton(
    onClick: () -> Unit,
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    val animationScope = rememberCoroutineScope()
    val pressProgress = remember { Animatable(0f) }
    val effectiveTint = if (tint != Color.Unspecified) tint
        else if (isSystemInDarkTheme()) Color.White else Color(0xFF1C1B1F)

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                val scale = lerp(1f, 0.90f, pressProgress.value)
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    animationScope.launch { pressProgress.animateTo(1f, LiquidGlassPressSpring) }
                    waitForUpOrCancellation()
                    animationScope.launch { pressProgress.animateTo(0f, LiquidGlassPressSpring) }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = effectiveTint,
            modifier = Modifier.size(24.dp)
        )
    }
}

// =========================================================================
// 4. FROSTED HEADER PILL (High-performance fallback for API < 31)
// =========================================================================

@Composable
fun FrostedHeaderPill(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    plain: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val pillShape = RoundedCornerShape(24.dp)
    val appBackdrop = LocalAppBackdrop.current
    val effectiveBackdrop = backdrop ?: appBackdrop

    if (plain) {
        Row(
            modifier = modifier.height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    } else if (effectiveBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LiquidGlassActionPill(
            modifier = modifier,
            backdrop = effectiveBackdrop,
            shape = pillShape,
            content = content
        )
    } else {
        val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
        Surface(
            modifier = modifier
                .height(48.dp)
                .clip(pillShape),
            shape = pillShape,
            color = baseColor.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.72f))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}
