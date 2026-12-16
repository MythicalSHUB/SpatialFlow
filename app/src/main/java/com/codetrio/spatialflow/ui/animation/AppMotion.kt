package com.codetrio.spatialflow.ui.animation

import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.navigation.NavBackStackEntry

val AnimationSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

object AppMotion {
    const val KEY_ANIMATIONS_ENABLED = "animations_enabled"
    const val KEY_ANIMATION_SPEED = "animation_speed"
    const val KEY_ELEMENT_BLUR = "navigation_blur"

    const val CONTAINER_OPEN_DAMPING = 0.88f
    const val CONTAINER_OPEN_STIFFNESS = 150f

    const val CONTAINER_CLOSE_MILLIS = 560
    val ContainerCloseEasing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

    fun <T> openSpring() = spring<T>(
        dampingRatio = CONTAINER_OPEN_DAMPING,
        stiffness = CONTAINER_OPEN_STIFFNESS,
    )

    fun <T> closeTween() = tween<T>(
        durationMillis = CONTAINER_CLOSE_MILLIS,
        easing = ContainerCloseEasing,
    )

    var enabled by mutableStateOf(true)
    var speed by mutableFloatStateOf(1f)
    var elementBlur by mutableStateOf(true)

    private var systemScale by mutableFloatStateOf(1f)

    val durationScale: MotionDurationScale = object : MotionDurationScale {
        override val scaleFactor: Float
            get() = if (!enabled) 0f else systemScale / speed.coerceAtLeast(0.1f)
    }

    fun syncFromPrefs(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(KEY_ANIMATIONS_ENABLED, true)
        speed = prefs.getFloat(KEY_ANIMATION_SPEED, 1f).coerceIn(0.5f, 2f)
        elementBlur = prefs.getBoolean(KEY_ELEMENT_BLUR, true)
    }

    fun followSystemScale(context: Context): ContentObserver {
        val resolver = context.contentResolver
        fun read() = Settings.Global.getFloat(
            resolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        systemScale = read()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                systemScale = read()
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        return observer
    }
}

fun animationSpeedLabel(speed: Float): String {
    val text = if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')
    return "${text}x"
}

fun AnimatedContentTransitionScope<NavBackStackEntry>.motionEnter(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition?,
): EnterTransition? = if (AppMotion.enabled) transition() else EnterTransition.None

fun AnimatedContentTransitionScope<NavBackStackEntry>.motionExit(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition?,
): ExitTransition? = if (AppMotion.enabled) transition() else ExitTransition.None

fun AnimatedContentTransitionScope<NavBackStackEntry>.defaultMotionEnter(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
): EnterTransition = if (AppMotion.enabled) transition() else EnterTransition.None

fun AnimatedContentTransitionScope<NavBackStackEntry>.defaultMotionExit(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
): ExitTransition = if (AppMotion.enabled) transition() else ExitTransition.None
