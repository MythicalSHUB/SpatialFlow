package com.codetrio.spatialflow.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/**
 * Global singleton that holds the reactive palette color slots and regional backdrop luminances
 * extracted from the current album artwork or Animated Canvas frame.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object PlayerPaletteState {
    // Initialized to Color.Black; updated by LaunchedEffect in FullPlayer
    val vibrantColor: MutableState<Color> = mutableStateOf(Color.Black)
    val darkVibrantColor: MutableState<Color> = mutableStateOf(Color.Black)
    val darkMutedColor: MutableState<Color> = mutableStateOf(Color.Black)
    val topRegionLuminance: MutableFloatState = mutableFloatStateOf(0.15f)
    val topLeftLuminance: MutableFloatState = mutableFloatStateOf(0.15f)
    val lowerRegionLuminance: MutableFloatState = mutableFloatStateOf(0.15f)
    val lowerRegionColor: MutableState<Color> = mutableStateOf(Color.Black)
    val canvasFrameBitmap: MutableState<android.graphics.Bitmap?> = mutableStateOf(null)

    @Composable
    fun animatedVibrantColor(): State<Color> = animateColorAsState(
        targetValue = vibrantColor.value,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "animatedVibrantColor"
    )

    @Composable
    fun animatedDarkVibrantColor(): State<Color> = animateColorAsState(
        targetValue = darkVibrantColor.value,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "animatedDarkVibrantColor"
    )

    @Composable
    fun animatedDarkMutedColor(): State<Color> = animateColorAsState(
        targetValue = darkMutedColor.value,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "animatedDarkMutedColor"
    )

    @Composable
    fun animatedTopRegionLuminance(): State<Float> = animateFloatAsState(
        targetValue = topRegionLuminance.floatValue,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "animatedTopRegionLuminance"
    )

    @Composable
    fun animatedTopLeftLuminance(): State<Float> = animateFloatAsState(
        targetValue = topLeftLuminance.floatValue,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "animatedTopLeftLuminance"
    )

    @Composable
    fun animatedLowerRegionLuminance(): State<Float> = animateFloatAsState(
        targetValue = lowerRegionLuminance.floatValue,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "animatedLowerRegionLuminance"
    )

    @Composable
    fun animatedLowerRegionColor(): State<Color> = animateColorAsState(
        targetValue = lowerRegionColor.value,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "animatedLowerRegionColor"
    )
}
