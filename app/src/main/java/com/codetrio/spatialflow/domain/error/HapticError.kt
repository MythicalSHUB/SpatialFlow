package com.codetrio.spatialflow.domain.error

import com.codetrio.spatialflow.ui.UiText

/**
 * Typed haptic subsystem errors for clean UI reporting via [Result].
 */
enum class HapticError : Error {
    NO_VIBRATOR,
    BATTERY_SAVER_ACTIVE,
    BACKGROUND_PAUSED,
    STRENGTH_MUTED,
    DISPATCH_FAILED,
}

fun HapticError.toUiText(): UiText = when (this) {
    HapticError.NO_VIBRATOR -> UiText.DynamicString("This device does not expose a controllable vibration motor")
    HapticError.BATTERY_SAVER_ACTIVE -> UiText.DynamicString("Paused while Android Battery Saver is active")
    HapticError.BACKGROUND_PAUSED -> UiText.DynamicString("Paused while playback is in the background")
    HapticError.STRENGTH_MUTED -> UiText.DynamicString("Vibration strength is set to 0%")
    HapticError.DISPATCH_FAILED -> UiText.DynamicString("Could not dispatch haptic effect to system vibrator")
}
