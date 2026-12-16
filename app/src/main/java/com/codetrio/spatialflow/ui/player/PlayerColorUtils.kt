package com.codetrio.spatialflow.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/**
 * Computes the player background color from the extracted palette and stored preference.
 *
 * - Static theme: picks the most vibrant swatch, clamps saturation and lightness for readability.
 * - Dynamic/fluid theme: uses the track's stored background color, clamping luminance to ~15.5%.
 */
fun resolvePlayerBackgroundColor(
    storedBackgroundColor: Int,
    isStatic: Boolean,
    vibrant: Color,
    darkVibrant: Color,
    darkMuted: Color,
): Color {
    return if (isStatic) {
        val baseColor = when {
            vibrant != Color.Black -> vibrant
            darkVibrant != Color.Black -> darkVibrant
            darkMuted != Color.Black -> darkMuted
            else -> Color(storedBackgroundColor)
        }
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(baseColor.toArgb(), hsl)
        hsl[1] = hsl[1].coerceIn(0.25f, 0.65f)
        hsl[2] = hsl[2].coerceIn(0.12f, 0.45f)
        Color(ColorUtils.HSLToColor(hsl))
    } else {
        val baseColor = Color(storedBackgroundColor)
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(baseColor.toArgb(), hsl)
        val isMonochrome = hsl[1] < 0.06f
        hsl[2] = 0.155f
        hsl[1] = if (isMonochrome) 0f else hsl[1].coerceIn(0.32f, 0.54f)
        Color(ColorUtils.HSLToColor(hsl))
    }
}

/**
 * Flat primitive/value color tokens for foreground player controls.
 * Guarantees contrast separation against regional album art & Animated Canvas luminance
 * without dimming or modifying the artwork or Canvas video itself.
 */
data class PlayerComponentColorTokens(
    val headerContentColor: Color,
    val headerSecondaryColor: Color,
    val headerSurfaceColor: Color,
    val headerTintColor: Color,
    val headerBorderStartColor: Color,
    val headerBorderEndColor: Color,
    val isHeaderLightBackdrop: Boolean,
    val landscapeLeftContentColor: Color,
    val landscapeLeftSurfaceColor: Color,
    val landscapeLeftBorderStartColor: Color,
    val landscapeLeftBorderEndColor: Color,
    val isBodyLightBackdrop: Boolean,
    val bodyContentColor: Color,
    val bodySecondaryColor: Color,
    val controlContainerColor: Color,
    val controlBorderColor: Color,
    val activeChipContainerColor: Color,
    val activeChipContentColor: Color,
    val dynamicAccentColor: Color,
    val playButtonContentColor: Color,
    val seekbarActiveTrackColor: Color,
    val seekbarInactiveTrackColor: Color,
    val seekbarThumbColor: Color,
    val formatPillContainerColor: Color,
    val formatPillContentColor: Color,
    val audioOutputHighlightColor: Color
)

private val PLAYER_DARK_INK = Color(0xFF141218)
private val PLAYER_LIGHT_INK = Color.White

/**
 * Computes WCAG-separated foreground/button/surface color tokens from the active backdrop
 * and regional bitmap luminance without mutating album art or Animated Canvas pixels.
 */
fun resolvePlayerComponentColors(
    playerBackgroundColor: Color,
    effectiveAccent: Color,
    hasImmersiveArt: Boolean,
    topRegionLuminance: Float,
    topLeftLuminance: Float,
    lowerRegionLuminance: Float,
    isStaticTheme: Boolean = false,
    lowerRegionColor: Color = playerBackgroundColor
): PlayerComponentColorTokens {
    val bgLum = ColorUtils.calculateLuminance(playerBackgroundColor.toArgb()).toFloat()

    // Fluid/Canvas themes render actual artwork or blurred Canvas pixels across the whole screen.
    // Static theme renders a flat solid color background, so it uses bgLum directly.
    val regionBrightnessFactor = when {
        isStaticTheme -> 0f
        hasImmersiveArt -> 1.0f
        else -> 0.65f
    }
    val effectiveHeaderLum = if (isStaticTheme) bgLum else (topRegionLuminance * regionBrightnessFactor).coerceIn(0f, 1f)
    val isHeaderLight = effectiveHeaderLum > 0.38f
    val headerContent = if (isHeaderLight) PLAYER_DARK_INK else PLAYER_LIGHT_INK
    val headerSecondary = headerContent.copy(alpha = 0.72f)
    val headerSurfaceAlpha = when {
        hasImmersiveArt && isHeaderLight -> 0.28f
        hasImmersiveArt && effectiveHeaderLum > 0.24f -> 0.28f
        isHeaderLight -> 0.20f
        else -> 0.18f
    }
    val headerSurface = if (isHeaderLight) {
        Color.White.copy(alpha = headerSurfaceAlpha)
    } else {
        Color.Black.copy(alpha = headerSurfaceAlpha)
    }
    val headerTint = if (isHeaderLight) {
        Color.Black.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.10f)
    }
    val headerBorderStart = if (isHeaderLight) {
        Color.Black.copy(alpha = 0.28f)
    } else {
        Color.White.copy(alpha = 0.42f)
    }
    val headerBorderEnd = if (isHeaderLight) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }

    // Landscape collapse button sits on the upper-left artwork edge.
    val effectiveLeftLum = if (isStaticTheme) bgLum else (topLeftLuminance * regionBrightnessFactor).coerceIn(0f, 1f)
    val isLeftLight = effectiveLeftLum > 0.38f
    val leftContent = if (isLeftLight) PLAYER_DARK_INK else PLAYER_LIGHT_INK
    val leftSurface = if (isLeftLight) {
        Color.White.copy(alpha = 0.28f)
    } else {
        Color.Black.copy(alpha = 0.24f)
    }
    val leftBorderStart = if (isLeftLight) {
        Color.Black.copy(alpha = 0.28f)
    } else {
        Color.White.copy(alpha = 0.42f)
    }
    val leftBorderEnd = if (isLeftLight) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }

    // Lower player region: trust the actual sampled lower artwork/Canvas luminance in fluid/immersive mode
    // instead of diluting it with the artificially darkened `darkMuted` base color.
    val effectiveBodyLum = if (isStaticTheme) bgLum else (lowerRegionLuminance * regionBrightnessFactor).coerceIn(0f, 1f)
    val isBodyLight = effectiveBodyLum > 0.38f
    val bodyContent = if (isBodyLight) PLAYER_DARK_INK else PLAYER_LIGHT_INK
    val bodySecondary = bodyContent.copy(alpha = 0.72f)

    // Ensure button/chip containers stand out cleanly against pastel/bright Canvas frames and dark bases.
    val controlContainer = if (isBodyLight) {
        Color.Black.copy(alpha = 0.11f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val controlBorder = if (isBodyLight) {
        Color.Black.copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.18f)
    }

    // Use the ACTUAL visible lower backdrop RGB color (not darkMuted) so Play/Pause and active chips
    // never blend into vivid saturated backdrops like bright red/orange Canvas loops (e.g. #FF3B00).
    val effectiveBackdropForContrast = when {
        isStaticTheme -> playerBackgroundColor
        hasImmersiveArt && lowerRegionColor != Color.Black -> lowerRegionColor
        lowerRegionColor != Color.Black -> Color(
            red = lowerRegionColor.red * regionBrightnessFactor,
            green = lowerRegionColor.green * regionBrightnessFactor,
            blue = lowerRegionColor.blue * regionBrightnessFactor,
            alpha = 1f
        )
        isBodyLight && bgLum < 0.45f -> shiftColorLightness(playerBackgroundColor, effectiveBodyLum.coerceIn(0.65f, 0.90f))
        !isBodyLight && bgLum > 0.45f -> shiftColorLightness(playerBackgroundColor, effectiveBodyLum.coerceIn(0.12f, 0.30f))
        else -> playerBackgroundColor
    }

    val accentBase = resolveDynamicAccentColor(effectiveAccent, isBodyLight)
    val separatedAccent = ensureContrastAgainst(
        foreground = accentBase,
        background = effectiveBackdropForContrast,
        minContrast = 3.0
    )
    val playContent = if (ColorUtils.calculateLuminance(separatedAccent.toArgb()) > 0.40) {
        PLAYER_DARK_INK
    } else {
        PLAYER_LIGHT_INK
    }

    // Give active chips a distinct, readable pill backing and check text/icon against the COMPOSITED pill color.
    val activeChipContainer = separatedAccent.copy(alpha = if (isBodyLight) 0.24f else 0.78f)
    val compositedChipBg = Color(
        ColorUtils.compositeColors(activeChipContainer.toArgb(), effectiveBackdropForContrast.toArgb())
    )
    val activeChipContent = if (isBodyLight) {
        ensureContrastAgainst(
            foreground = separatedAccent,
            background = compositedChipBg,
            minContrast = 4.5
        )
    } else {
        if (ColorUtils.calculateLuminance(compositedChipBg.toArgb()) > 0.40) {
            PLAYER_DARK_INK
        } else {
            PLAYER_LIGHT_INK
        }
    }

    val formatPillContainer = if (isBodyLight) {
        Color.Black.copy(alpha = 0.12f)
    } else {
        Color.White.copy(alpha = 0.18f)
    }

    val seekInactive = bodyContent.copy(alpha = if (isBodyLight) 0.20f else 0.24f)
    val seekActive = if (isBodyLight) activeChipContent else PLAYER_LIGHT_INK.copy(alpha = 0.94f)
    val seekThumb = bodyContent

    return PlayerComponentColorTokens(
        headerContentColor = headerContent,
        headerSecondaryColor = headerSecondary,
        headerSurfaceColor = headerSurface,
        headerTintColor = headerTint,
        headerBorderStartColor = headerBorderStart,
        headerBorderEndColor = headerBorderEnd,
        isHeaderLightBackdrop = isHeaderLight,
        landscapeLeftContentColor = leftContent,
        landscapeLeftSurfaceColor = leftSurface,
        landscapeLeftBorderStartColor = leftBorderStart,
        landscapeLeftBorderEndColor = leftBorderEnd,
        isBodyLightBackdrop = isBodyLight,
        bodyContentColor = bodyContent,
        bodySecondaryColor = bodySecondary,
        controlContainerColor = controlContainer,
        controlBorderColor = controlBorder,
        activeChipContainerColor = activeChipContainer,
        activeChipContentColor = activeChipContent,
        dynamicAccentColor = separatedAccent,
        playButtonContentColor = playContent,
        seekbarActiveTrackColor = seekActive,
        seekbarInactiveTrackColor = seekInactive,
        seekbarThumbColor = seekThumb,
        formatPillContainerColor = formatPillContainer,
        formatPillContentColor = bodyContent,
        audioOutputHighlightColor = activeChipContent
    )
}

private fun shiftColorLightness(color: Color, targetLightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[2] = targetLightness.coerceIn(0.06f, 0.94f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/**
 * Adjusts [foreground] HSL lightness away from [background] until WCAG contrast reaches [minContrast],
 * preserving hue so buttons/accents never blend into matching album art or Canvas backdrops.
 */
fun ensureContrastAgainst(
    foreground: Color,
    background: Color,
    minContrast: Double
): Color {
    val bgArgb = background.toArgb()
    val fgArgb = foreground.toArgb()
    if (ColorUtils.calculateContrast(fgArgb, bgArgb) >= minContrast) {
        return foreground
    }

    val bgLum = ColorUtils.calculateLuminance(bgArgb)
    // On vivid mid-tone backdrops (e.g. bright orange/red ~0.18-0.38), darkening creates a richer
    // jewel-tone button matching frosted dark top controls instead of washing out to pale pastel.
    val lighten = bgLum < 0.18
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(fgArgb, hsl)

    // Keep slight saturation boost so shifted colors remain expressive instead of washed-out gray.
    if (hsl[1] >= 0.08f) {
        hsl[1] = hsl[1].coerceAtLeast(0.35f)
    }

    var bestColor = fgArgb
    var bestContrast = ColorUtils.calculateContrast(fgArgb, bgArgb)
    val step = if (lighten) 0.04f else -0.04f
    for (i in 0 until 24) {
        hsl[2] = (hsl[2] + step).coerceIn(0.06f, 0.96f)
        val candidate = ColorUtils.HSLToColor(hsl)
        val contrast = ColorUtils.calculateContrast(candidate, bgArgb)
        if (contrast > bestContrast) {
            bestContrast = contrast
            bestColor = candidate
        }
        if (contrast >= minContrast) {
            return Color(candidate)
        }
        if (hsl[2] <= 0.06f || hsl[2] >= 0.96f) break
    }

    // Fallback to pure high-contrast ink only if hue-preserving shift couldn't satisfy threshold.
    val inkFallback = if (lighten) PLAYER_LIGHT_INK else PLAYER_DARK_INK
    return if (ColorUtils.calculateContrast(inkFallback.toArgb(), bgArgb) > bestContrast) {
        inkFallback
    } else {
        Color(bestColor)
    }
}

/**
 * Computes the dynamic accent color, ensuring legibility against the current background.
 * - Grayscale/monochrome accents are replaced with pure black/white based on background lightness.
 * - On light backgrounds the accent is darkened and its saturation boosted.
 */
fun resolveDynamicAccentColor(
    accentColor: Color,
    isLightBackground: Boolean,
): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(accentColor.toArgb(), hsl)
    return if (hsl[1] < 0.08f) {
        // Monochromatic / Grayscale — fall back to high-contrast
        if (isLightBackground) Color(0xFF0F0F14) else Color.White
    } else {
        if (!isLightBackground) {
            accentColor
        } else {
            hsl[2] = hsl[2].coerceAtMost(0.40f)
            hsl[1] = hsl[1].coerceAtLeast(0.6f)
            Color(ColorUtils.HSLToColor(hsl))
        }
    }
}

/**
 * Returns a [Pair] of (contentColor, contentSecondary) adapted for the current background luminance.
 */
fun resolveContentColors(bgLuminance: Double): Pair<Color, Color> {
    val isLight = bgLuminance > 0.45
    val primary = if (isLight) Color(0xFF0F0F14) else Color.White
    val secondary = primary.copy(alpha = 0.65f)
    return primary to secondary
}
