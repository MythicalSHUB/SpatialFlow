package com.codetrio.spatialflow.ui.theme

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier

/**
 * Stable system bar insets that ignore live status bar hide/show toggles.
 *
 * FullPlayer hides the Android status bar when expanded. Standard screens that read
 * live `WindowInsets.statusBars` or `statusBarsPadding()` would jump by ~36dp whenever the
 * status bar hides and reappears, causing the Explore top gradient, search bar, and lists to jitter.
 * `WindowInsets.stableStatusBars` stays constant at the status bar's natural shown height.
 */
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.stableStatusBars: WindowInsets
    @Composable
    @NonRestartableComposable
    get() = WindowInsets.statusBarsIgnoringVisibility

@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.stableSystemBars: WindowInsets
    @Composable
    @NonRestartableComposable
    get() = WindowInsets.systemBarsIgnoringVisibility

@Composable
fun Modifier.stableStatusBarsPadding(): Modifier = windowInsetsPadding(WindowInsets.stableStatusBars)
