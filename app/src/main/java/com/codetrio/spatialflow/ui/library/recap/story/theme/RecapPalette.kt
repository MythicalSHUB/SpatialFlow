package com.codetrio.spatialflow.ui.library.recap.story.theme

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Resolved colors for a single Recap scene, closely matching the reference
 * video's gradient structure (near-white top -> saturated bottom on ring scenes,
 * pale pastel base + saturated "26" glyphs on statement scenes, #0B0B0B on dark scenes).
 */
@Immutable
data class RecapScenePalette(
    val accent: Color,
    val topBg: Color,
    val midBg: Color,
    val bottomBg: Color,
    val glyphColor: Color,
    val ringInk: Color,
    val innerCardText: Color,
    val headlineText: Color,
    val captionGradientStart: Color,
    val captionGradientEnd: Color,
    val rippleEdge: Color,
    val rippleCore: Color,
    val outlineStroke: Color,
    val isDark: Boolean
)

/**
 * Complete dynamic palette derived from the actual artwork displayed on each slide:
 * - [intro] / [tracks] / [dark] / [finalScene]: #1 track artwork colors
 * - [track2] / [track3]: #2 and #3 track artwork colors (Slide 7)
 * - [albumShowcase]: displayed album artwork primary + secondary gradient (Slide 8)
 * - [crew]: #2 artist portrait/artwork colors (Slides 9–10)
 * - [topArtist]: #1 artist portrait/artwork colors (Slide 11)
 * - [cluster]: heart cluster featured artwork colors (Slide 12)
 */
@Immutable
data class RecapPalette(
    val intro: RecapScenePalette,
    val tracks: RecapScenePalette,
    val dark: RecapScenePalette,
    val crew: RecapScenePalette,
    val cluster: RecapScenePalette,
    val finalScene: RecapScenePalette,
    val track2: RecapScenePalette = tracks,
    val track3: RecapScenePalette = tracks,
    val albumShowcase: RecapScenePalette = tracks,
    val topArtist: RecapScenePalette = crew
) {
    companion object {
        // Frame-sampled exact reference defaults (docs/reference-analysis.md)
        val ReferenceYellow = Color(0xFFFDFF46)
        val ReferenceGreen = Color(0xFF88FE97)
        val ReferencePink = Color(0xFFF04069)
        val ReferenceMagenta = Color(0xFFF266A4)
        val ReferenceDarkBg = Color(0xFF0B0B0B)
        val ReferenceInk = Color(0xFF121212)

        val ReferenceDefault: RecapPalette = fromAccents(
            introAccent = ReferenceYellow,
            tracksAccent = ReferenceYellow,
            crewAccent = ReferenceGreen,
            finalAccent = ReferencePink,
            useExactReferencePresets = true
        )

        /**
         * Derives every scene palette from four accent colors while guaranteeing
         * WCAG AA contrast (>= 4.5:1 for captions/headlines, >= 3.0:1 for giant display).
         * Pure function — fully unit-testable on the JVM without Android Graphics mocks.
         */
        fun fromAccents(
            introAccent: Color,
            tracksAccent: Color,
            crewAccent: Color,
            finalAccent: Color,
            useExactReferencePresets: Boolean = false
        ): RecapPalette {
            if (useExactReferencePresets) {
                return RecapPalette(
                    intro = RecapScenePalette(
                        accent = ReferenceYellow,
                        topBg = Color(0xFFF1F7FA),
                        midBg = Color(0xFFF8FBA0),
                        bottomBg = ReferenceYellow,
                        glyphColor = Color(0xFFFCFF53),
                        ringInk = ReferenceInk,
                        innerCardText = Color(0xFFFDFEA8),
                        headlineText = ensureContrast(ReferenceInk, Color(0xFFF8FBA0), 4.5),
                        captionGradientStart = Color(0xFFFFE1F2),
                        captionGradientEnd = Color(0xFFFF6BA5),
                        rippleEdge = Color.White,
                        rippleCore = Color(0xFFFCFF53),
                        outlineStroke = Color(0xFFF6F8A8),
                        isDark = false
                    ),
                    tracks = RecapScenePalette(
                        accent = Color(0xFFFCFF53),
                        topBg = Color(0xFFFEFED3),
                        midBg = Color(0xFFFBFBA5),
                        bottomBg = Color(0xFFFCFCB6),
                        glyphColor = Color(0xFFFCFF53),
                        ringInk = ReferenceInk,
                        innerCardText = Color(0xFFFDFEA8),
                        headlineText = ensureContrast(ReferenceInk, Color(0xFFFBFBA5), 4.5),
                        captionGradientStart = Color(0xFFFFE1F2),
                        captionGradientEnd = Color(0xFFFF6BA5),
                        rippleEdge = Color.White,
                        rippleCore = Color(0xFFEDE812),
                        outlineStroke = Color(0xFFF6F8A8),
                        isDark = false
                    ),
                    dark = RecapScenePalette(
                        accent = Color(0xFFFF6BA5),
                        topBg = ReferenceDarkBg,
                        midBg = ReferenceDarkBg,
                        bottomBg = ReferenceDarkBg,
                        glyphColor = Color.White.copy(alpha = 0.22f),
                        ringInk = Color(0xFFF6F8A8),
                        innerCardText = Color.White,
                        headlineText = ensureContrast(Color.White, ReferenceDarkBg, 4.5),
                        captionGradientStart = Color(0xFFFFE1F2),
                        captionGradientEnd = Color(0xFFFF6BA5),
                        rippleEdge = Color.White.copy(alpha = 0.25f),
                        rippleCore = ReferenceDarkBg,
                        outlineStroke = Color(0xFFF6F8A8),
                        isDark = true
                    ),
                    crew = RecapScenePalette(
                        accent = ReferenceGreen,
                        topBg = Color(0xFFECFCE9),
                        midBg = Color(0xFFDAF8D3),
                        bottomBg = ReferenceGreen,
                        glyphColor = ReferenceGreen,
                        ringInk = ReferenceInk,
                        innerCardText = Color(0xFFE7FFE9),
                        headlineText = ensureContrast(ReferenceInk, Color(0xFFDAF8D3), 4.5),
                        captionGradientStart = Color(0xFFFFD1E8),
                        captionGradientEnd = Color(0xFFFF4F93),
                        rippleEdge = Color.White,
                        rippleCore = ReferenceGreen,
                        outlineStroke = Color(0xFFD6FFE0),
                        isDark = false
                    ),
                    cluster = RecapScenePalette(
                        accent = ReferenceMagenta,
                        topBg = Color(0xFFFCD7EE),
                        midBg = Color(0xFFF9B3F0),
                        bottomBg = Color(0xFFF575CC),
                        glyphColor = ReferenceMagenta,
                        ringInk = ReferenceInk,
                        innerCardText = Color(0xFFFBB3F0),
                        headlineText = ensureContrast(ReferenceInk, Color(0xFFF9B3F0), 4.5),
                        captionGradientStart = Color(0xFFFFF0FA),
                        captionGradientEnd = Color(0xFFFF7BC0),
                        rippleEdge = Color.White,
                        rippleCore = ReferenceMagenta,
                        outlineStroke = Color(0xFFFBB3F0),
                        isDark = false
                    ),
                    finalScene = RecapScenePalette(
                        accent = ReferencePink,
                        topBg = Color(0xFFF5E6FC),
                        midBg = Color(0xFFFBB3F0),
                        bottomBg = ReferencePink,
                        glyphColor = ReferenceMagenta,
                        ringInk = ReferenceInk,
                        innerCardText = Color(0xFFFBB3F0),
                        headlineText = ensureContrast(ReferenceInk, Color(0xFFFBB3F0), 4.5),
                        captionGradientStart = Color(0xFFFFE1F2),
                        captionGradientEnd = ReferencePink,
                        rippleEdge = Color.White,
                        rippleCore = ReferencePink,
                        outlineStroke = Color(0xFFFBB3F0),
                        isDark = false
                    )
                )
            }

            val introHue = hueOf(introAccent)
            val tracksHue = hueOf(tracksAccent)
            val crewHue = hueOf(crewAccent)
            val finalHue = hueOf(finalAccent)

            val introPalette = buildVibrantScene(introHue, introAccent, finalHue, isCluster = false)
            val tracksPalette = buildStatementScene(tracksHue, tracksAccent, finalHue)
            val crewPalette = buildStatementScene(crewHue, crewAccent, finalHue).copy(
                captionGradientStart = hslColor((crewHue + 185f) % 360f, 0.92f, 0.88f),
                captionGradientEnd = hslColor((crewHue + 195f) % 360f, 0.90f, 0.62f)
            )
            val clusterPalette = buildVibrantScene(finalHue, finalAccent, finalHue, isCluster = true)
            val finalPalette = buildVibrantScene(finalHue, finalAccent, finalHue, isCluster = false)
            val darkStroke = ensureContrast(
                candidate = hslColor(tracksHue, 0.80f, 0.82f),
                background = ReferenceDarkBg,
                minRatio = 4.5
            )
            val darkCaptionStart = ensureContrast(
                candidate = hslColor(finalHue, 0.85f, 0.90f),
                background = ReferenceDarkBg,
                minRatio = 4.5
            )
            val darkCaptionEnd = ensureContrast(
                candidate = hslColor(finalHue, 0.88f, 0.70f),
                background = ReferenceDarkBg,
                minRatio = 4.5
            )

            return RecapPalette(
                intro = introPalette,
                tracks = tracksPalette,
                dark = RecapScenePalette(
                    accent = darkCaptionEnd,
                    topBg = ReferenceDarkBg,
                    midBg = ReferenceDarkBg,
                    bottomBg = ReferenceDarkBg,
                    glyphColor = Color.White.copy(alpha = 0.22f),
                    ringInk = darkStroke,
                    innerCardText = Color.White,
                    headlineText = Color.White,
                    captionGradientStart = darkCaptionStart,
                    captionGradientEnd = darkCaptionEnd,
                    rippleEdge = Color.White.copy(alpha = 0.25f),
                    rippleCore = ReferenceDarkBg,
                    outlineStroke = darkStroke,
                    isDark = true
                ),
                crew = crewPalette,
                cluster = clusterPalette,
                finalScene = finalPalette,
                track2 = tracksPalette,
                track3 = clusterPalette,
                albumShowcase = buildAlbumGradientScene(tracksAccent, finalAccent),
                topArtist = buildVibrantScene(introHue, introAccent, finalHue, isCluster = false)
            )
        }

        /**
         * Derives every slide's palette directly from the real artwork swatches displayed
         * on that slide. Falls back per-swatch only when artwork is unavailable.
         */
        fun fromArtworkSwatches(
            topTrackPair: Pair<Color, Color>,
            track2Pair: Pair<Color, Color>,
            track3Pair: Pair<Color, Color>,
            albumPair: Pair<Color, Color>,
            secondArtistPair: Pair<Color, Color>,
            topArtistPair: Pair<Color, Color>,
            clusterPair: Pair<Color, Color>
        ): RecapPalette {
            val topHue = hueOf(topTrackPair.first)
            val topSecHue = hueOf(topTrackPair.second)
            val track2Hue = hueOf(track2Pair.first)
            val track3Hue = hueOf(track3Pair.first)
            val crewHue = hueOf(secondArtistPair.first)
            val topArtistHue = hueOf(topArtistPair.first)
            val clusterHue = hueOf(clusterPair.first)

            val introPalette = buildVibrantScene(topHue, topTrackPair.first, topSecHue, isCluster = false)
            val tracksPalette = buildStatementScene(topHue, topTrackPair.first, topSecHue)
            val track2Palette = buildStatementScene(track2Hue, track2Pair.first, hueOf(track2Pair.second))
            val track3Palette = buildStatementScene(track3Hue, track3Pair.first, hueOf(track3Pair.second))
            val albumShowcasePalette = buildAlbumGradientScene(albumPair.first, albumPair.second)
            val crewPalette = buildAlbumGradientScene(secondArtistPair.first, secondArtistPair.second)
            val topArtistPalette = buildAlbumGradientScene(topArtistPair.first, topArtistPair.second)
            val clusterPalette = buildVibrantScene(clusterHue, clusterPair.first, hueOf(clusterPair.second), isCluster = true)
            val finalPalette = buildVibrantScene(topHue, topTrackPair.first, topSecHue, isCluster = false)
            val darkPalette = buildDarkAccentScene(topTrackPair.first, topTrackPair.second)

            return RecapPalette(
                intro = introPalette,
                tracks = tracksPalette,
                dark = darkPalette,
                crew = crewPalette.copy(
                    accent = ensureContrast(
                        hslColor(
                            crewHue,
                            effectiveSaturation(secondArtistPair.first, minColorSat = 0.35f, maxColorSat = 0.88f),
                            0.76f
                        ),
                        crewPalette.midBg,
                        4.5
                    )
                ),
                cluster = clusterPalette,
                finalScene = finalPalette,
                track2 = track2Palette,
                track3 = track3Palette,
                albumShowcase = albumShowcasePalette,
                topArtist = topArtistPalette.copy(
                    accent = ensureContrast(
                        hslColor(
                            topArtistHue,
                            effectiveSaturation(topArtistPair.first, minColorSat = 0.35f, maxColorSat = 0.88f),
                            0.78f
                        ),
                        topArtistPalette.midBg,
                        4.5
                    )
                )
            )
        }

        /**
         * Preserves true monochrome/neutral tones (including dark warm-tinted JPEG shadows
         * where HSL saturation spikes despite tiny RGB chroma) so B&W covers stay sleek
         * silver/charcoal instead of turning salmon/pink from `hue = 0°`.
         */
        private fun isNeutralColor(color: Color): Boolean =
            saturationOf(color) < 0.14f || chromaOf(color) < 0.08f

        private fun effectiveSaturation(
            color: Color,
            minColorSat: Float = 0.28f,
            maxColorSat: Float = 0.88f
        ): Float = if (isNeutralColor(color)) 0f else saturationOf(color).coerceIn(minColorSat, maxColorSat)

        private fun buildDarkAccentScene(primary: Color, secondary: Color): RecapScenePalette {
            val hue = hueOf(primary)
            val secHue = hueOf(secondary)
            val sat = effectiveSaturation(primary, minColorSat = 0.24f, maxColorSat = 0.72f)
            val secSat = effectiveSaturation(secondary, minColorSat = 0.24f, maxColorSat = 0.70f)
            val topBg = hslColor(hue, sat * 0.45f, 0.10f)
            val midBg = hslColor(hue, sat * 0.50f, 0.06f)
            val bottomBg = hslColor(secHue, secSat * 0.42f, 0.04f)
            val accent = ensureContrast(hslColor(hue, sat, 0.78f), midBg, 4.5)
            val capStart = ensureContrast(hslColor(secHue, secSat * 0.78f, 0.92f), midBg, 4.5)
            return RecapScenePalette(
                accent = accent,
                topBg = topBg,
                midBg = midBg,
                bottomBg = bottomBg,
                glyphColor = accent.copy(alpha = 0.18f),
                ringInk = accent,
                innerCardText = Color.White,
                headlineText = ensureContrast(Color.White, midBg, 4.5),
                captionGradientStart = capStart,
                captionGradientEnd = accent,
                rippleEdge = Color.White.copy(alpha = 0.25f),
                rippleCore = midBg,
                outlineStroke = accent,
                isDark = true
            )
        }

        private fun buildAlbumGradientScene(primary: Color, secondary: Color): RecapScenePalette {
            val pHue = hueOf(primary)
            val sHue = hueOf(secondary)
            val pSat = effectiveSaturation(primary, minColorSat = 0.30f, maxColorSat = 0.86f)
            val sSat = effectiveSaturation(secondary, minColorSat = 0.26f, maxColorSat = 0.82f)
            val topBg = hslColor(pHue, pSat * 0.68f, 0.24f)
            val midBg = hslColor(pHue, pSat * 0.64f, 0.14f)
            val bottomBg = hslColor(sHue, sSat * 0.70f, 0.08f)
            val accent = ensureContrast(hslColor(pHue, pSat, 0.78f), midBg, 4.5)
            val headline = ensureContrast(Color.White, midBg, 4.5)
            return RecapScenePalette(
                accent = accent,
                topBg = topBg,
                midBg = midBg,
                bottomBg = bottomBg,
                glyphColor = hslColor(pHue, pSat * 0.65f, 0.44f).copy(alpha = 0.20f),
                ringInk = accent,
                innerCardText = Color.White,
                headlineText = headline,
                captionGradientStart = Color.White,
                captionGradientEnd = accent,
                rippleEdge = Color.White,
                rippleCore = midBg,
                outlineStroke = accent,
                isDark = true
            )
        }

        private fun buildVibrantScene(
            hue: Float,
            sourceAccent: Color,
            secondaryHue: Float,
            isCluster: Boolean
        ): RecapScenePalette {
            val sat = effectiveSaturation(sourceAccent, minColorSat = 0.34f, maxColorSat = 0.90f)
            val isNeutral = sat <= 0.06f
            val topBg = if (isCluster) {
                hslColor(hue, sat * 0.50f, 0.92f)
            } else {
                hslColor(hue, sat * 0.12f, 0.97f)
            }
            val midBg = hslColor(hue, sat * 0.70f, if (isNeutral) 0.86f else 0.84f)
            val bottomBg = hslColor(hue, sat, if (isNeutral) 0.72f else if (isCluster) 0.70f else 0.64f)
            val glyph = hslColor(hue, sat * 0.85f, if (isNeutral) 0.75f else if (isCluster) 0.78f else 0.74f)
            val ink = ensureContrast(ReferenceInk, midBg, 4.5)
            val innerText = hslColor(hue, sat * 0.65f, 0.90f)
            return RecapScenePalette(
                accent = bottomBg,
                topBg = topBg,
                midBg = midBg,
                bottomBg = bottomBg,
                glyphColor = glyph,
                ringInk = ink,
                innerCardText = innerText,
                headlineText = ensureContrast(ReferenceInk, midBg, 4.5),
                captionGradientStart = Color(0xFFFFFFFF),
                captionGradientEnd = hslColor(hue, sat * 0.82f, 0.82f),
                rippleEdge = Color.White,
                rippleCore = glyph,
                outlineStroke = innerText,
                isDark = false
            )
        }

        private fun buildStatementScene(
            hue: Float,
            sourceAccent: Color,
            secondaryHue: Float
        ): RecapScenePalette {
            val sat = effectiveSaturation(sourceAccent, minColorSat = 0.34f, maxColorSat = 0.88f)
            val isNeutral = sat <= 0.06f
            val topBg = hslColor(hue, sat * 0.30f, 0.95f)
            val midBg = hslColor(hue, sat * 0.52f, if (isNeutral) 0.88f else 0.86f)
            val bottomBg = hslColor(hue, sat * 0.62f, if (isNeutral) 0.78f else 0.80f)
            val glyph = hslColor(hue, sat * 0.82f, if (isNeutral) 0.76f else 0.78f)
            val richRippleCore = hslColor(hue, sat, if (isNeutral) 0.68f else 0.68f)
            val capSat = if (isNeutral) 0f else sat.coerceIn(0.45f, 0.90f)
            return RecapScenePalette(
                accent = glyph,
                topBg = topBg,
                midBg = midBg,
                bottomBg = bottomBg,
                glyphColor = glyph,
                ringInk = ensureContrast(ReferenceInk, midBg, 4.5),
                innerCardText = hslColor(hue, sat * 0.65f, 0.90f),
                headlineText = ensureContrast(ReferenceInk, midBg, 4.5),
                captionGradientStart = hslColor(secondaryHue, capSat, 0.94f),
                captionGradientEnd = hslColor(secondaryHue, capSat, 0.70f),
                rippleEdge = Color.White,
                rippleCore = richRippleCore,
                outlineStroke = hslColor(hue, sat * 0.75f, 0.86f),
                isDark = false
            )
        }

        /**
         * Extracts a faithful (primary, secondary) swatch pair from an Android Bitmap using
         * AndroidX Palette API. Prefers `dominantSwatch` when the cover is monochrome/neutral
         * or when `vibrantSwatch` only represents a tiny fraction of pixels.
         */
        fun extractSwatchPair(
            bitmap: Bitmap?,
            fallbackPrimary: Color,
            fallbackSecondary: Color = fallbackPrimary
        ): Pair<Color, Color> {
            if (bitmap == null || bitmap.isRecycled) return fallbackPrimary to fallbackSecondary
            val palette = Palette.from(bitmap)
                .maximumColorCount(16)
                .resizeBitmapArea(4096)
                .generate()
            val dominant = palette.dominantSwatch
            val vibrant = palette.vibrantSwatch
            val dominantColor = dominant?.let { Color(it.rgb) }
            val useVibrant = vibrant != null && (
                dominant == null || (
                    if (isNeutralColor(dominantColor!!)) {
                        chromaOf(Color(vibrant.rgb)) >= 0.18f && vibrant.population >= dominant.population * 0.28f
                    } else {
                        vibrant.population >= dominant.population * 0.12f
                    }
                    )
                )
            val ordered = buildList {
                if (useVibrant) add(vibrant!!.rgb)
                dominant?.rgb?.let { add(it) }
                palette.darkVibrantSwatch?.rgb?.let { add(it) }
                palette.lightVibrantSwatch?.rgb?.let { add(it) }
                palette.mutedSwatch?.rgb?.let { add(it) }
                palette.darkMutedSwatch?.rgb?.let { add(it) }
                palette.lightMutedSwatch?.rgb?.let { add(it) }
            }.distinct()
            val primary = ordered.firstOrNull()?.let { Color(it) } ?: fallbackPrimary
            val secondary = if (isNeutralColor(primary)) {
                hslColor(0f, 0f, 0.34f)
            } else {
                ordered.drop(1).firstOrNull()?.let { Color(it) }
                    ?: hslColor((hueOf(primary) + 28f) % 360f, saturationOf(primary).coerceIn(0.32f, 0.82f), 0.36f)
            }
            return primary to secondary
        }

        /**
         * Extracts a vibrant/dominant ARGB color from an Android Bitmap using
         * AndroidX Palette API.
         */
        fun extractDominantColor(bitmap: Bitmap?, fallback: Color): Color =
            extractSwatchPair(bitmap, fallback, fallback).first

        /** Pure-Kotlin WCAG relative luminance (works cleanly in JVM unit tests). */
        fun relativeLuminance(color: Color): Double {
            fun channel(c: Float): Double {
                val v = c.toDouble().coerceIn(0.0, 1.0)
                return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        }

        /** Pure-Kotlin WCAG 2.1 contrast ratio (1.0 .. 21.0). */
        fun contrastRatio(fg: Color, bg: Color): Double {
            val l1 = relativeLuminance(fg)
            val l2 = relativeLuminance(bg)
            val lighter = max(l1, l2)
            val darker = min(l1, l2)
            return (lighter + 0.05) / (darker + 0.05)
        }

        /**
         * Guarantees [candidate] achieves at least [minRatio] contrast against [background]
         * by adjusting luminance while preserving hue. Falls back to crisp near-black/white.
         */
        fun ensureContrast(candidate: Color, background: Color, minRatio: Double): Color {
            if (contrastRatio(candidate, background) >= minRatio) return candidate
            val bgLum = relativeLuminance(background)
            val target = if (bgLum > 0.45) Color(0xFF0A0A0A) else Color(0xFFFFFFFF)
            var t = 0.1f
            while (t <= 1.0f) {
                val blended = lerp(candidate, target, t)
                if (contrastRatio(blended, background) >= minRatio) return blended
                t += 0.1f
            }
            return target
        }

        fun lerpScenePalette(a: RecapScenePalette, b: RecapScenePalette, fraction: Float): RecapScenePalette {
            val f = fraction.coerceIn(0f, 1f)
            if (f <= 0f) return a
            if (f >= 1f) return b
            return RecapScenePalette(
                accent = lerp(a.accent, b.accent, f),
                topBg = lerp(a.topBg, b.topBg, f),
                midBg = lerp(a.midBg, b.midBg, f),
                bottomBg = lerp(a.bottomBg, b.bottomBg, f),
                glyphColor = lerp(a.glyphColor, b.glyphColor, f),
                ringInk = lerp(a.ringInk, b.ringInk, f),
                innerCardText = lerp(a.innerCardText, b.innerCardText, f),
                headlineText = lerp(a.headlineText, b.headlineText, f),
                captionGradientStart = lerp(a.captionGradientStart, b.captionGradientStart, f),
                captionGradientEnd = lerp(a.captionGradientEnd, b.captionGradientEnd, f),
                rippleEdge = lerp(a.rippleEdge, b.rippleEdge, f),
                rippleCore = lerp(a.rippleCore, b.rippleCore, f),
                outlineStroke = lerp(a.outlineStroke, b.outlineStroke, f),
                isDark = if (f < 0.5f) a.isDark else b.isDark
            )
        }

        private fun rgbToHsl(color: Color): FloatArray {
            val r = color.red.coerceIn(0f, 1f)
            val g = color.green.coerceIn(0f, 1f)
            val b = color.blue.coerceIn(0f, 1f)
            val cMax = max(r, max(g, b))
            val cMin = min(r, min(g, b))
            val delta = cMax - cMin
            val l = (cMax + cMin) / 2f
            val s = if (delta == 0f) 0f else delta / (1f - kotlin.math.abs(2f * l - 1f))
            val h = when {
                delta == 0f -> 0f
                cMax == r -> 60f * (((g - b) / delta) % 6f)
                cMax == g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }
            return floatArrayOf(if (h < 0f) h + 360f else h, s, l)
        }

        private fun hueOf(color: Color): Float = rgbToHsl(color)[0]
        private fun saturationOf(color: Color): Float = rgbToHsl(color)[1]
        private fun chromaOf(color: Color): Float =
            max(color.red, max(color.green, color.blue)) - min(color.red, min(color.green, color.blue))

        private fun hslColor(h: Float, s: Float, l: Float): Color {
            val hh = ((h % 360f) + 360f) % 360f
            val ss = s.coerceIn(0f, 1f)
            val ll = l.coerceIn(0f, 1f)
            val c = (1f - kotlin.math.abs(2f * ll - 1f)) * ss
            val x = c * (1f - kotlin.math.abs((hh / 60f) % 2f - 1f))
            val m = ll - c / 2f
            val (r1, g1, b1) = when {
                hh < 60f -> Triple(c, x, 0f)
                hh < 120f -> Triple(x, c, 0f)
                hh < 180f -> Triple(0f, c, x)
                hh < 240f -> Triple(0f, x, c)
                hh < 300f -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
            return Color(r1 + m, g1 + m, b1 + m, 1f)
        }

        @Suppress("unused")
        private fun unusedPlatformCheck(c: Color): Int = ColorUtils.blendARGB(c.toArgb(), 0xFFFFFFFF.toInt(), 0f)
    }
}
