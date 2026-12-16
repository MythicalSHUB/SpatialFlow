package com.codetrio.spatialflow.ui.animation

import android.content.Context
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.currentBackStackEntryAsState
import com.codetrio.spatialflow.ui.theme.observeKey

val LocalNavController = compositionLocalOf<NavController?> { null }

@Composable
fun ScreenWrapper(
    navController: NavController? = LocalNavController.current,
    modifier: Modifier = Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    enableBlur: Boolean = true,
    content: @Composable () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    // Lifecycle State
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isResumed = true
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                isResumed = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val isBlurEnabled by prefs.observeKey(AppMotion.KEY_ELEMENT_BLUR, true)
    val disableBlur = !isBlurEnabled || !AppMotion.elementBlur || !enableBlur

    val shouldRunDepthEffects: Boolean
    val shouldDim: Boolean

    if (navController != null) {
        // Collect states to subscribe Compose to their updates. Every event that changes the back
        // stack (navigate / pop commit) emits currentBackStackEntry, so reading these here is what
        // triggers recomposition; the synchronous navController properties below are then re-read
        // with frame-perfect values.
        val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
        val currentBackStackEntryState by navController.currentBackStackEntryAsState()

        val myEntry = lifecycleOwner as? NavBackStackEntry
        val myRoute = myEntry?.destination?.route
        val isMainRoot = isMainRootRoute(myRoute)
        val hasVisibleNonMainRootScreen = visibleEntries.any { entry ->
            entry.destination.route?.let { route -> !isMainRootRoute(route) } == true
        }
        shouldRunDepthEffects = !isMainRoot || hasVisibleNonMainRootScreen

        // Dim/Blur Logic: the screen "behind" during any transition — forward push, committed pop,
        // or an in-progress predictive back gesture — is always the entry directly below the top of
        // the back stack, i.e. previousBackStackEntry. The incoming screen of a committed pop is
        // currentBackStackEntry (never previous), so it stays clear, and the exiting screen of a pop
        // is no longer in the back stack at all, so it stays clear too.
        //
        // We deliberately do NOT detect "behind" through visibleEntries: when a predictive back
        // gesture starts, prepareForTransition() raises the previous entry to STARTED without
        // re-emitting the visibleEntries StateFlow (NavHost composes the previous entry directly,
        // bypassing visibleEntries — see the comment inside NavHost's AnimatedContent). On a clean
        // gesture the behind screen therefore never appeared in visibleEntries, but after a
        // CANCELLED gesture the entry lingered in the transition set and the next flow emission
        // included it — which made the blur/dim work only on every other back gesture.
        //
        // previousBackStackEntry is a plain synchronous property; the currentBackStackEntryState
        // reference makes Compose re-read it on every navigate/pop commit (both change together).
        val previousEntryId = navController.previousBackStackEntry?.id.also { _ -> currentBackStackEntryState }
        shouldDim = myEntry != null && previousEntryId == myEntry.id
    } else {
        shouldRunDepthEffects = false
        shouldDim = false
    }

    val transition = animatedVisibilityScope?.transition

    // Declarative Animations (held as State<Float> so Draw phase reads skip Composition)
    val targetRadius = if (shouldRunDepthEffects && !isResumed) 32f else 0f
    val animatedCornerRadiusState: State<Float> = if (transition != null) {
        transition.animateFloat(
            transitionSpec = { tween(durationMillis = AppMotion.CONTAINER_CLOSE_MILLIS, easing = AppMotion.ContainerCloseEasing) },
            label = "cornerRadius"
        ) { state ->
            if (shouldRunDepthEffects && (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)) {
                32f
            } else {
                0f
            }
        }
    } else {
        val fallbackCornerRadius = remember { Animatable(targetRadius) }
        LaunchedEffect(targetRadius) {
            fallbackCornerRadius.animateTo(
                targetRadius,
                animationSpec = tween(durationMillis = AppMotion.CONTAINER_CLOSE_MILLIS, easing = AppMotion.ContainerCloseEasing)
            )
        }
        fallbackCornerRadius.asState()
    }

    // Dim: If strictly behind Top -> 0.4f (or 0.75f if blur is disabled). Else -> 0f.
    val targetDim = if (shouldRunDepthEffects && shouldDim) {
        if (disableBlur) 0.75f else 0.4f
    } else {
        0f
    }
    val animatedDimAlphaState: State<Float> = if (transition != null) {
        transition.animateFloat(
            transitionSpec = { tween(durationMillis = AppMotion.CONTAINER_CLOSE_MILLIS, easing = AppMotion.ContainerCloseEasing) },
            label = "dimAlpha"
        ) { state ->
            if (shouldRunDepthEffects && shouldDim && (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)) {
                if (disableBlur) 0.75f else 0.4f
            } else {
                0f
            }
        }
    } else {
        val fallbackDimAlpha = remember { Animatable(targetDim) }
        LaunchedEffect(targetDim) {
            fallbackDimAlpha.animateTo(
                targetDim,
                animationSpec = tween(durationMillis = AppMotion.CONTAINER_CLOSE_MILLIS, easing = AppMotion.ContainerCloseEasing)
            )
        }
        fallbackDimAlpha.asState()
    }

    // Blur: If strictly behind Top -> 24dp. Else -> 0dp. Disabled if disableBlur is true.
    val targetBlur = if (shouldRunDepthEffects && shouldDim && !disableBlur) 24f else 0f
    val animatedBlurRadiusState: State<Float> = if (transition != null) {
        transition.animateFloat(
            transitionSpec = { tween(durationMillis = AppMotion.CONTAINER_CLOSE_MILLIS, easing = AppMotion.ContainerCloseEasing) },
            label = "blurRadius"
        ) { state ->
            if (shouldRunDepthEffects && shouldDim && !disableBlur && (state == EnterExitState.PostExit || state == EnterExitState.PreEnter)) {
                24f
            } else {
                0f
            }
        }
    } else {
        val fallbackBlurRadius = remember { Animatable(targetBlur) }
        LaunchedEffect(targetBlur) {
            fallbackBlurRadius.animateTo(
                targetBlur,
                animationSpec = tween(durationMillis = AppMotion.CONTAINER_CLOSE_MILLIS, easing = AppMotion.ContainerCloseEasing)
            )
        }
        fallbackBlurRadius.asState()
    }

    val blurModifier = if (shouldRunDepthEffects && shouldDim && !disableBlur) {
        val radius = animatedBlurRadiusState.value
        if (radius > 0f) Modifier.blur(radius.dp) else Modifier
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // Keep both the graphicsLayer modifier AND its compositingStrategy stable across
            // the full lifecycle of the screen. Toggling the strategy between Auto and
            // Offscreen mid-transition (when cornerRadius crosses the threshold) causes the
            // RenderNode's rendering mode to flip for one frame, producing a subtle flash on
            // the outgoing screen right as the animation starts. Main root tab switches are
            // the exception: explore/library/effects/settings keep the same slide/fade transition,
            // but skip the expensive offscreen depth layer while no deeper screen is visible.
            .graphicsLayer {
                val cornerRadius = animatedCornerRadiusState.value
                compositingStrategy = if (shouldRunDepthEffects && (shouldDim || cornerRadius > 0.5f)) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
                if (shouldRunDepthEffects && cornerRadius > 0.5f) {
                    this.shape = RoundedCornerShape(cornerRadius.dp)
                    this.clip = true
                } else {
                    this.clip = false
                }
            }
            .then(blurModifier)
            .background(MaterialTheme.colorScheme.background)
            .drawWithContent {
                drawContent()
                val dimAlpha = animatedDimAlphaState.value
                if (dimAlpha > 0f) {
                    drawRect(Color.Black, alpha = dimAlpha)
                }
            }
    ) {
        content()
    }
}
