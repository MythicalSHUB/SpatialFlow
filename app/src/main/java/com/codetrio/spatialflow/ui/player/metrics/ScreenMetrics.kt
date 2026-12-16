package com.codetrio.spatialflow.ui.player.metrics

import android.content.res.Configuration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp

/**
 * Responsive Screen Metrics data class calculating dynamic UI dimensions, font scales,
 * and layout gap multipliers across portrait AND landscape, for phones, tablets & foldables.
 *
 * Device size buckets are keyed on smallestScreenWidthDp so a phone stays classified as a
 * phone in landscape (widthDp would otherwise balloon past the tablet threshold). Two-pane
 * layouts are driven by [isLandscape] || [isTablet], not by isTablet alone.
 */
@Immutable
data class ScreenMetrics(
    val screenWidth: Dp,
    val screenHeight: Dp,
    val isLandscape: Boolean,      // orientation == landscape
    val isSmallPhone: Boolean,     // < 360dp
    val isNormalPhone: Boolean,    // 360-412dp
    val isLargePhone: Boolean,     // 412-480dp
    val isTablet: Boolean,         // > 480dp / tablet
    val isHeightConstrained: Boolean = false,
    
    val marginHorizontal: Dp,      // 12dp, 16dp, 18dp, 20dp
    val albumArtSize: Dp,          // 160dp..360dp
    val topGap: Dp,                // 8dp..20dp
    val albumGap: Dp,              // 8dp..32dp
    val metadataGap: Dp,           // 6dp..16dp
    val chipGap: Dp,               // 8dp..20dp
    val seekbarGap: Dp,            // 8dp..20dp
    val buttonGap: Dp,             // 6dp..16dp
    
    val buttonHeight: Dp,          // 56dp, 62dp, 64dp, 72dp, 80dp
    val playIconSize: Dp,          // 34dp, 36dp, 40dp, 44dp
    val skipIconSize: Dp,          // 26dp, 28dp, 32dp, 36dp
    
    val titleFontSize: TextUnit,   // 22sp, 26sp, 28sp
    val artistFontSize: TextUnit,  // 16sp, 20sp, 24sp
    
    val chipHeight: Dp,            // 28dp, 32dp, 36dp
    val chipSpacing: Dp,           // 6dp, 8dp, 10dp
    val maxVisibleChips: Int       // 3, 5, 6
)

@Composable
fun computeScreenMetrics(): ScreenMetrics {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize

    val statusBarHeightPx = WindowInsets.statusBars.getTop(density)
    val cutoutHeightPx = WindowInsets.displayCutout.getTop(density)
    val navBarHeightPx = WindowInsets.navigationBars.getBottom(density)

    return remember(
        containerSize,
        configuration.smallestScreenWidthDp,
        configuration.orientation,
        density.density,
        density.fontScale,
        statusBarHeightPx,
        cutoutHeightPx,
        navBarHeightPx
    ) {
        val widthDp = with(density) { containerSize.width.toDp() }
        val heightDp = with(density) { containerSize.height.toDp() }
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        // Device class is based on the *smallest* width so a phone stays a phone in landscape
        // (screenWidthDp would otherwise balloon past the tablet threshold when rotated).
        val swDp = configuration.smallestScreenWidthDp
        val isSmall = swDp < 360
        val isNormal = swDp >= 360 && swDp < 412
        val isLarge = swDp >= 412 && swDp < 600
        val isTablet = swDp >= 600

        val scaleFactor = ((widthDp.value - 360f) / 120f).coerceIn(0f, 1f)
        val spacingMultiplier = 0.80f + (scaleFactor * 0.55f)
        
        val marginH = when {
            isSmall -> 12.dp
            isNormal -> 16.dp
            isLarge -> 18.dp
            else -> 20.dp
        }
        
        val statusBarHeight = with(density) { statusBarHeightPx.toDp() }
        val cutoutHeight = with(density) { cutoutHeightPx.toDp() }
        val navBarHeight = with(density) { navBarHeightPx.toDp() }
        val safeTop = maxOf(statusBarHeight, cutoutHeight) + 8.dp
        
        val usableHeight = heightDp - safeTop - navBarHeight
        val isHeightConstrained = !isLandscape && (usableHeight < 640.dp || heightDp < 730.dp)

        val btnHeight = when {
            isLandscape && !isTablet -> 56.dp
            isHeightConstrained -> 62.dp
            isSmall -> 64.dp
            isNormal -> 72.dp
            else -> 80.dp
        }
        
        val playIcon = when {
            isHeightConstrained -> 34.dp
            isSmall -> 36.dp
            isNormal -> 40.dp
            else -> 44.dp
        }
        
        val skipIcon = when {
            isHeightConstrained -> 26.dp
            isSmall -> 28.dp
            isNormal -> 32.dp
            else -> 36.dp
        }
        
        val titleSize = when {
            isHeightConstrained -> 22.sp
            isSmall -> 26.sp
            isNormal -> 28.sp
            else -> 26.sp
        }
        
        val artistSize = when {
            isHeightConstrained -> 16.sp
            isSmall -> 20.sp
            isNormal -> 24.sp
            else -> 22.sp
        }
        
        val (chipH, chipSpace, maxChips) = when {
            isHeightConstrained || isSmall -> Triple(28.dp, 6.dp, 3)
            isNormal -> Triple(32.dp, 8.dp, 5)
            else -> Triple(36.dp, 10.dp, 6)
        }

        val topGapVal = if (isHeightConstrained) 8.dp else (16.dp * spacingMultiplier).coerceIn(12.dp, 20.dp)
        val albumGapVal = if (isHeightConstrained) 8.dp else (24.dp * spacingMultiplier).coerceIn(16.dp, 32.dp)
        val metadataGapVal = if (isHeightConstrained) 6.dp else (12.dp * spacingMultiplier).coerceIn(8.dp, 16.dp)
        val chipGapVal = if (isHeightConstrained) 8.dp else (16.dp * spacingMultiplier).coerceIn(12.dp, 20.dp)
        val seekbarGapVal = if (isHeightConstrained) 8.dp else (12.dp * spacingMultiplier).coerceIn(8.dp, 16.dp)
        val buttonGapVal = if (isHeightConstrained) 6.dp else (12.dp * spacingMultiplier).coerceIn(8.dp, 16.dp)

        val maxArtworkWidth = widthDp - (marginH * 2)
        val twoPane = isLandscape
        val computedAlbumArtSize = if (twoPane) {
            val paneArtworkHeight = (heightDp - statusBarHeight - navBarHeight - 24.dp).coerceAtLeast(160.dp)
            val paneArtworkWidth = (widthDp * 0.5f) - (marginH * 2)
            min(paneArtworkHeight, paneArtworkWidth).coerceIn(160.dp, 420.dp)
        } else {
            // Calculate accurate non-artwork budget:
            // 1. Header (56dp) + top spacer (6-16dp)
            val headerSection = 56.dp + (if (isHeightConstrained) 6.dp else 16.dp)
            // 2. Metadata (title ~26-32dp + gap 4dp + artist ~18-24dp)
            val metadataSection = if (isHeightConstrained) 48.dp else 58.dp
            // 3. Spacers & Gaps: art-to-metadata spacer, metadata-to-chip, chip-to-seekbar, seekbar-to-buttons, buttons-to-output, bottom spacer
            val spacersTotal = albumGapVal + metadataGapVal + chipGapVal + seekbarGapVal + buttonGapVal + (if (isHeightConstrained) 8.dp else 16.dp)
            // 4. Pill chips height (32-36dp)
            val pillSection = chipH + 4.dp
            // 5. Seekbar (42-52dp)
            val seekbarSection = if (isHeightConstrained) 42.dp else 52.dp
            // 6. Transport buttons (btnHeight) + audio output (28dp)
            val controlsSection = btnHeight + 28.dp
            
            val fixedOverhead = safeTop + navBarHeight + headerSection + metadataSection + spacersTotal + pillSection + seekbarSection + controlsSection
            val availableArtworkHeight = (heightDp - fixedOverhead).coerceIn(160.dp, 400.dp)
            min(availableArtworkHeight, maxArtworkWidth).coerceIn(160.dp, if (isTablet) 460.dp else 400.dp)
        }
        
        ScreenMetrics(
            screenWidth = widthDp,
            screenHeight = heightDp,
            isLandscape = isLandscape,
            isSmallPhone = isSmall,
            isNormalPhone = isNormal,
            isLargePhone = isLarge,
            isTablet = isTablet,
            isHeightConstrained = isHeightConstrained,
            marginHorizontal = marginH,
            albumArtSize = computedAlbumArtSize,
            topGap = topGapVal,
            albumGap = albumGapVal,
            metadataGap = metadataGapVal,
            chipGap = chipGapVal,
            seekbarGap = seekbarGapVal,
            buttonGap = buttonGapVal,
            buttonHeight = btnHeight,
            playIconSize = playIcon,
            skipIconSize = skipIcon,
            titleFontSize = titleSize,
            artistFontSize = artistSize,
            chipHeight = chipH,
            chipSpacing = chipSpace,
            maxVisibleChips = maxChips
        )
    }
}

val LocalScreenMetrics = compositionLocalOf<ScreenMetrics> {
    error("LocalScreenMetrics not provided")
}
