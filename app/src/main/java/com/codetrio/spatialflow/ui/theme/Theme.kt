@file:Suppress("UNCHECKED_CAST")

package com.codetrio.spatialflow.ui.theme

import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowCompat.getInsetsController

private fun <T> SharedPreferences.readKey(key: String, defaultValue: T): T = when (defaultValue) {
    is Boolean -> getBoolean(key, defaultValue) as T
    is String -> getString(key, defaultValue) as T
    is Float -> getFloat(key, defaultValue) as T
    is Int -> getInt(key, defaultValue) as T
    is Long -> getLong(key, defaultValue) as T
    else -> defaultValue
}

@Composable
fun <T> SharedPreferences.observeKey(key: String, defaultValue: T): State<T> {
    val state = remember(this, key) { mutableStateOf(readKey(key, defaultValue)) }
    DisposableEffect(this, key) {
        val current = readKey(key, defaultValue)
        if (state.value != current) {
            state.value = current
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key) {
                val updated = prefs.readKey(key, defaultValue)
                if (state.value != updated) {
                    state.value = updated
                }
            }
        }
        registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return state
}

/**
 * SpatialFlow's root composable theme.
 *
 * @param darkTheme       Whether to use dark mode colors.
 * @param content         The composable content.
 */
@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpatialFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicAlbumColor: Int? = null,
    windowSizeClass: WindowSizeClass? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("AppSettings", android.content.Context.MODE_PRIVATE)
    }
    val amoledEnabled by prefs.observeKey("amoled_black", false)
    val albumArtThemeEnabled by prefs.observeKey("dynamic_album_theme", true)
    val appFontKey by prefs.observeKey(FontManager.KEY_APP_FONT, "google_sans_flex")

    val immediateTypography = remember(appFontKey) {
        FontManager.getCachedTypographyOrNull(appFontKey)
    }
    var loadedTypography by remember(appFontKey) {
        mutableStateOf<androidx.compose.material3.Typography?>(null)
    }
    LaunchedEffect(appFontKey, immediateTypography) {
        if (immediateTypography == null) {
            loadedTypography = FontManager.getAppTypographyAsync(context, appFontKey)
        }
    }
    val currentTypography = immediateTypography ?: loadedTypography ?: Typography

    val colorScheme = remember(darkTheme, amoledEnabled, albumArtThemeEnabled, dynamicAlbumColor) {
        val baseScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (darkTheme) dynamicDarkColorScheme(context)
            else dynamicLightColorScheme(context)
        } else {
            if (darkTheme) expressiveSchemeFromSeed(Primary.toArgb(), darkTheme = true)
            else expressiveLightColorScheme()
        }

        val resolvedScheme = if (albumArtThemeEnabled && dynamicAlbumColor != null) {
            expressiveSchemeFromSeed(dynamicAlbumColor, darkTheme)
        } else {
            baseScheme
        }

        if (darkTheme && amoledEnabled) {
            resolvedScheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color.Black,
                surfaceContainer = Color.Black
            )
        } else {
            resolvedScheme
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            activity?.window?.let { window ->
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    val dimens = when (windowSizeClass?.widthSizeClass) {
        WindowWidthSizeClass.Medium -> MediumDimens
        WindowWidthSizeClass.Expanded -> ExpandedDimens
        else -> CompactDimens
    }

    CompositionLocalProvider(LocalDimens provides dimens) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = currentTypography,
            motionScheme = MotionScheme.expressive(),
        ) {
            androidx.compose.material3.ProvideTextStyle(value = currentTypography.bodyLarge) {
                content()
            }
        }
    }
}



@SuppressLint("RestrictedApi")
internal fun expressiveSchemeFromSeed(seedArgb: Int, darkTheme: Boolean): ColorScheme {
    // SchemeContent preserves the exact album hue and keeps B&W covers neutral monochrome
    // (SchemeExpressive rotates primary +240° away from the artwork and tints gray yellow).
    val scheme = SchemeContent(Hct.fromInt(seedArgb), darkTheme, 0.0)
    val c = MaterialDynamicColors()
    return ColorScheme(
        primary = Color(c.primary().getArgb(scheme)),
        onPrimary = Color(c.onPrimary().getArgb(scheme)),
        primaryContainer = Color(c.primaryContainer().getArgb(scheme)),
        onPrimaryContainer = Color(c.onPrimaryContainer().getArgb(scheme)),
        inversePrimary = Color(c.inversePrimary().getArgb(scheme)),
        secondary = Color(c.secondary().getArgb(scheme)),
        onSecondary = Color(c.onSecondary().getArgb(scheme)),
        secondaryContainer = Color(c.secondaryContainer().getArgb(scheme)),
        onSecondaryContainer = Color(c.onSecondaryContainer().getArgb(scheme)),
        tertiary = Color(c.tertiary().getArgb(scheme)),
        onTertiary = Color(c.onTertiary().getArgb(scheme)),
        tertiaryContainer = Color(c.tertiaryContainer().getArgb(scheme)),
        onTertiaryContainer = Color(c.onTertiaryContainer().getArgb(scheme)),
        background = Color(c.background().getArgb(scheme)),
        onBackground = Color(c.onBackground().getArgb(scheme)),
        surface = Color(c.surface().getArgb(scheme)),
        onSurface = Color(c.onSurface().getArgb(scheme)),
        surfaceVariant = Color(c.surfaceVariant().getArgb(scheme)),
        onSurfaceVariant = Color(c.onSurfaceVariant().getArgb(scheme)),
        surfaceTint = Color(c.surfaceTint().getArgb(scheme)),
        inverseSurface = Color(c.inverseSurface().getArgb(scheme)),
        inverseOnSurface = Color(c.inverseOnSurface().getArgb(scheme)),
        error = Color(c.error().getArgb(scheme)),
        onError = Color(c.onError().getArgb(scheme)),
        errorContainer = Color(c.errorContainer().getArgb(scheme)),
        onErrorContainer = Color(c.onErrorContainer().getArgb(scheme)),
        outline = Color(c.outline().getArgb(scheme)),
        outlineVariant = Color(c.outlineVariant().getArgb(scheme)),
        scrim = Color(c.scrim().getArgb(scheme)),
        surfaceBright = Color(c.surfaceBright().getArgb(scheme)),
        surfaceDim = Color(c.surfaceDim().getArgb(scheme)),
        surfaceContainer = Color(c.surfaceContainer().getArgb(scheme)),
        surfaceContainerLowest = Color(c.surfaceContainerLowest().getArgb(scheme)),
        surfaceContainerLow = Color(c.surfaceContainerLow().getArgb(scheme)),
        surfaceContainerHigh = Color(c.surfaceContainerHigh().getArgb(scheme)),
        surfaceContainerHighest = Color(c.surfaceContainerHighest().getArgb(scheme)),
    )
}

internal tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}