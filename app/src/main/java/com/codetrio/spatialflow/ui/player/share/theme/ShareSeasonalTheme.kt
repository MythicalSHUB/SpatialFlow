package com.codetrio.spatialflow.ui.player.share.theme

import androidx.compose.ui.graphics.Color
import com.codetrio.spatialflow.ui.player.ExtractedPaletteColors
import java.util.Calendar

/**
 * Inclusive calendar date window for date-gated seasonal themes.
 * Uses [Calendar] (API 25 safe — never requires API 26 `LocalDate`).
 * Handles both year-wrapping windows (e.g. Dec 1 – Jan 6) and intra-year windows (e.g. Feb 1 – Feb 15).
 */
data class SeasonalDateWindow(
    val startMonth: Int, // 1..12 (1 = Jan, 12 = Dec)
    val startDay: Int,   // 1..31
    val endMonth: Int,   // 1..12
    val endDay: Int,     // 1..31
) {
    fun isActiveOn(calendar: Calendar): Boolean {
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val current = month * 100 + day
        val start = startMonth * 100 + startDay
        val end = endMonth * 100 + endDay
        return if (start <= end) {
            current in start..end
        } else {
            current >= start || current <= end
        }
    }
}

/**
 * Fluid gradient palette override for a seasonal theme.
 */
data class SeasonalFluidPalette(
    val bg: Color,
    val color1: Color,
    val color2: Color,
    val color3: Color,
    val coverMix: Float,
    val coverDim: Float,
    val scrimTopAlpha: Float = 0.12f,
    val scrimBotAlpha: Float = 0.36f,
)

/**
 * Reusable seasonal theme contract for Share Lyrics.
 * Add new seasonal themes (e.g. New Year, Valentine's) by adding a new `data object` here and
 * registering it in [allSeasonalThemes].
 */
sealed class ShareSeasonalTheme(
    val id: String,
    val label: String,
    val visibilityWindow: SeasonalDateWindow?,
    val fluidPalette: SeasonalFluidPalette?,
    val videoTintColor: Color?,
    val videoTintStrength: Float,
    val snowBackStrength: Float,
    val snowFrontStrength: Float,
    val stringLightsEnabled: Boolean,
    val activeLineGlowColor: Color?,
    val sparkleEnabled: Boolean,
    val greetingPlaceholder: String?,
    val greetingFadeInSec: Float,
    val seed: Float,
) {
    val hasForegroundEffects: Boolean
        get() = stringLightsEnabled || snowFrontStrength > 0f

    val hasAnyEffect: Boolean
        get() = fluidPalette != null ||
            snowBackStrength > 0f ||
            snowFrontStrength > 0f ||
            stringLightsEnabled ||
            activeLineGlowColor != null ||
            sparkleEnabled

    internal fun resolveFluidUniforms(extractedColors: ExtractedPaletteColors): ShareFluidUniforms {
        val override = fluidPalette
        return if (override != null) {
            ShareFluidUniforms(
                bg = override.bg,
                color1 = override.color1,
                color2 = override.color2,
                color3 = override.color3,
                overlayTop = override.color1,
                overlayMid = override.color2,
                overlayBot = override.color3,
                coverMix = override.coverMix,
                coverDim = override.coverDim,
                scrimTopAlpha = override.scrimTopAlpha,
                scrimBotAlpha = override.scrimBotAlpha,
                snowBackStrength = snowBackStrength,
                seed = seed,
            )
        } else {
            ShareFluidUniforms(
                bg = extractedColors.darkMuted,
                color1 = extractedColors.vibrant,
                color2 = extractedColors.accent,
                color3 = extractedColors.dominant,
                overlayTop = extractedColors.vibrant,
                overlayMid = extractedColors.accent,
                overlayBot = extractedColors.darkMuted,
                coverMix = 1.0f,
                coverDim = 1.0f,
                scrimTopAlpha = 0.08f,
                scrimBotAlpha = 0.34f,
                snowBackStrength = snowBackStrength,
                seed = seed,
            )
        }
    }

    data object None : ShareSeasonalTheme(
        id = "none",
        label = "None",
        visibilityWindow = null,
        fluidPalette = null,
        videoTintColor = null,
        videoTintStrength = 0f,
        snowBackStrength = 0f,
        snowFrontStrength = 0f,
        stringLightsEnabled = false,
        activeLineGlowColor = null,
        sparkleEnabled = false,
        greetingPlaceholder = null,
        greetingFadeInSec = 0f,
        seed = 0f,
    )

    data object Christmas : ShareSeasonalTheme(
        id = "christmas",
        label = "Christmas",
        visibilityWindow = CHRISTMAS_DATE_WINDOW,
        fluidPalette = SeasonalFluidPalette(
            bg = Color(0xFF140708),       // Deep evergreen-black base
            color1 = Color(0xFF7A141D),   // Deep Christmas red
            color2 = Color(0xFF0E442D),   // Pine green
            color3 = Color(0xFFC7942E),   // Warm gold
            // Strongly tint/dim album cover so red, green, and gold clearly show over any art
            coverMix = 0.28f,
            coverDim = 0.42f,
            scrimTopAlpha = 0.14f,
            scrimBotAlpha = 0.34f,
        ),
        videoTintColor = Color(0xFFFFC978),
        videoTintStrength = 0.08f,
        snowBackStrength = 0.55f,
        snowFrontStrength = 0.16f, // Subtle, airy foreground dusting over lyrics/watermark
        stringLightsEnabled = true,
        activeLineGlowColor = Color(0xFFFFD166),
        sparkleEnabled = true,
        greetingPlaceholder = "Merry Christmas from ___",
        greetingFadeInSec = 2.8f,
        seed = 12.25f,
    )

    companion object {
        // Edit these 4 numbers to adjust when the Christmas toggle appears.
        val CHRISTMAS_DATE_WINDOW = SeasonalDateWindow(
            startMonth = 12,
            startDay = 1,
            endMonth = 1,
            endDay = 6,
        )

        private val allSeasonalThemes: List<ShareSeasonalTheme> = listOf(
            Christmas,
        )

        fun fromId(id: String?): ShareSeasonalTheme =
            allSeasonalThemes.firstOrNull { it.id == id } ?: None

        fun availableThemes(calendar: Calendar = Calendar.getInstance()): List<ShareSeasonalTheme> =
            allSeasonalThemes.filter { theme ->
                val window = theme.visibilityWindow
                window == null || window.isActiveOn(calendar)
            }

        /**
         * Deterministic fade-in alpha (0f..1f) for the optional seasonal greeting shown during the
         * final [fadeInSec] seconds of a clip. Returns 0f whenever [greetingText] is blank.
         */
        fun greetingFadeAlpha(
            posMs: Long,
            clipEndMs: Long,
            fadeInSec: Float,
            greetingText: String,
        ): Float {
            if (greetingText.isBlank() || fadeInSec <= 0f) return 0f
            val fadeInMs = (fadeInSec * 1000f).toLong().coerceAtLeast(300L)
            val fadeStartMs = clipEndMs - fadeInMs
            if (posMs <= fadeStartMs) return 0f
            if (posMs >= clipEndMs) return 1f
            // Complete fade across the first 65% of the window so users have time to read it
            val rampMs = (fadeInMs * 0.65f).coerceAtLeast(250f)
            val t = ((posMs - fadeStartMs) / rampMs).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
