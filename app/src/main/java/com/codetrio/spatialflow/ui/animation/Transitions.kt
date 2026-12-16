package com.codetrio.spatialflow.ui.animation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset

enum class BackSwipeEdge {
    LEFT,
    RIGHT
}

object BackGestureTracker {
    var lastEdge by mutableStateOf(BackSwipeEdge.LEFT)
}

val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
const val AOSP_TRANSITION_DURATION = 350

fun aospSharedAxisEnter(): EnterTransition {
    return slideInHorizontally(
        initialOffsetX = { it / 8 },
        animationSpec = AppMotion.openSpring()
    ) + fadeIn(
        animationSpec = tween(durationMillis = 220, easing = M3EmphasizedEasing)
    )
}

fun aospSharedAxisExit(): ExitTransition {
    return slideOutHorizontally(
        targetOffsetX = { -it / 8 },
        animationSpec = AppMotion.closeTween()
    ) + scaleOut(
        targetScale = 0.95f,
        animationSpec = AppMotion.closeTween()
    ) + fadeOut(
        animationSpec = tween(durationMillis = 200, easing = EmphasizedAccelerateEasing)
    )
}

fun aospSharedAxisPopEnter(edge: BackSwipeEdge = BackGestureTracker.lastEdge): EnterTransition {
    val isLeft = edge == BackSwipeEdge.LEFT
    return slideInHorizontally(
        initialOffsetX = { if (isLeft) -it / 8 else it / 8 },
        animationSpec = AppMotion.openSpring()
    ) + fadeIn(
        animationSpec = tween(durationMillis = 220, easing = M3EmphasizedEasing)
    )
}

fun aospSharedAxisPopExit(edge: BackSwipeEdge = BackGestureTracker.lastEdge): ExitTransition {
    val isLeft = edge == BackSwipeEdge.LEFT
    return slideOutHorizontally(
        targetOffsetX = { if (isLeft) it / 2 else -it / 2 },
        animationSpec = AppMotion.closeTween()
    ) + scaleOut(
        targetScale = 0.92f,
        transformOrigin = TransformOrigin(if (isLeft) 0f else 1f, 0.5f),
        animationSpec = AppMotion.closeTween()
    ) + fadeOut(
        animationSpec = tween(durationMillis = 240, easing = AppMotion.ContainerCloseEasing)
    )
}

val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val EmphasizedDecelerateEasing = CubicBezierEasing(0.2f, 0.85f, 0.7f, 1f)
val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
const val TRANSITION_DURATION = 450

fun enterTransition(): EnterTransition = slideInHorizontally(
    animationSpec = AppMotion.openSpring(),
    initialOffsetX = { it / 8 }
) + scaleIn(
    animationSpec = AppMotion.openSpring(),
    initialScale = 0.95f,
    transformOrigin = TransformOrigin(0.5f, 0.5f)
) + fadeIn(
    animationSpec = tween(220, easing = EmphasizedDecelerateEasing)
)

fun exitTransition(): ExitTransition = slideOutHorizontally(
    animationSpec = AppMotion.closeTween(),
    targetOffsetX = { -it / 8 }
) + fadeOut(
    animationSpec = tween(200, easing = EmphasizedAccelerateEasing)
)

fun popEnterTransition(edge: BackSwipeEdge = BackGestureTracker.lastEdge): EnterTransition {
    val isLeft = edge == BackSwipeEdge.LEFT
    return slideInHorizontally(
        animationSpec = AppMotion.openSpring(),
        initialOffsetX = { if (isLeft) -it / 8 else it / 8 }
    ) + scaleIn(
        animationSpec = AppMotion.openSpring(),
        initialScale = 0.96f
    ) + fadeIn(
        animationSpec = tween(220, easing = EmphasizedDecelerateEasing)
    )
}

fun popExitTransition(edge: BackSwipeEdge = BackGestureTracker.lastEdge): ExitTransition {
    val isLeft = edge == BackSwipeEdge.LEFT
    return slideOutHorizontally(
        animationSpec = AppMotion.closeTween(),
        targetOffsetX = { if (isLeft) it / 2 else -it / 2 }
    ) + scaleOut(
        animationSpec = AppMotion.closeTween(),
        targetScale = 0.92f,
        transformOrigin = TransformOrigin(if (isLeft) 0f else 1f, 0.5f)
    ) + fadeOut(
        animationSpec = tween(240, easing = AppMotion.ContainerCloseEasing)
    )
}

enum class MainRootDirection {
    FORWARD,
    BACKWARD
}

const val BOTTOM_NAV_TRANSITION_DURATION = 380

val BottomNavEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

val MAIN_ROOT_TRANSITION_SPEC =
    AppMotion.openSpring<IntOffset>()

val MAIN_ROOT_FADE_SPEC =
    tween<Float>(durationMillis = 200, easing = BottomNavEasing)

fun isMainRootRoute(route: String?): Boolean = when (route) {
    "explore",
    "library",
    "effects",
    "settings" -> true
    else -> false
}

fun mainRootRouteIndex(route: String?): Int? = when (route) {
    "explore" -> 0
    "library" -> 1
    "effects" -> 2
    "settings" -> 3
    else -> null
}

fun mainRootDirection(
    fromRoute: String?,
    toRoute: String?
): MainRootDirection? {
    val fromIndex = mainRootRouteIndex(fromRoute) ?: return null
    val toIndex = mainRootRouteIndex(toRoute) ?: return null
    if (fromIndex == toIndex) return null
    return if (toIndex > fromIndex) MainRootDirection.FORWARD else MainRootDirection.BACKWARD
}

fun mainRootEnterTransition(
    fromRoute: String?,
    toRoute: String?,
    fallback: EnterTransition = aospSharedAxisEnter()
): EnterTransition = when (mainRootDirection(fromRoute, toRoute)) {
    MainRootDirection.FORWARD -> {
        slideInHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            initialOffsetX = { it / 8 }
        ) + fadeIn(animationSpec = MAIN_ROOT_FADE_SPEC)
    }
    MainRootDirection.BACKWARD -> {
        slideInHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            initialOffsetX = { -it / 8 }
        ) + fadeIn(animationSpec = MAIN_ROOT_FADE_SPEC)
    }
    null -> fallback
}

fun mainRootExitTransition(
    fromRoute: String?,
    toRoute: String?,
    fallback: ExitTransition = aospSharedAxisExit()
): ExitTransition = when (mainRootDirection(fromRoute, toRoute)) {
    MainRootDirection.FORWARD -> {
        slideOutHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            targetOffsetX = { -it / 8 }
        ) + fadeOut(animationSpec = MAIN_ROOT_FADE_SPEC)
    }
    MainRootDirection.BACKWARD -> {
        slideOutHorizontally(
            animationSpec = MAIN_ROOT_TRANSITION_SPEC,
            targetOffsetX = { it / 8 }
        ) + fadeOut(animationSpec = MAIN_ROOT_FADE_SPEC)
    }
    null -> fallback
}
