package com.codetrio.spatialflow.ui.animation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch

@Composable
fun animateFloatOnChange(target: Float, spec: AnimationSpec<Float>): State<Float> {
    val animatable = remember { Animatable(target) }
    val scope = rememberCoroutineScope()
    val lastTarget = remember { mutableFloatStateOf(target) }
    SideEffect {
        if (lastTarget.floatValue != target) {
            lastTarget.floatValue = target
            scope.launch { animatable.animateTo(target, spec) }
        }
    }
    return animatable.asState()
}

@Composable
fun animateColorOnChange(target: Color, spec: AnimationSpec<Color>): State<Color> {
    val animatable = remember { androidx.compose.animation.Animatable(target) }
    val scope = rememberCoroutineScope()
    val lastTarget = remember { mutableStateOf(target) }
    SideEffect {
        if (lastTarget.value != target) {
            lastTarget.value = target
            scope.launch { animatable.animateTo(target, spec) }
        }
    }
    return animatable.asState()
}
