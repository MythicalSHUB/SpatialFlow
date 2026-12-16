package com.shashwat.liquidass.effects

import androidx.compose.ui.graphics.RenderEffect
import com.shashwat.liquidass.BackdropEffectScope
import com.shashwat.liquidass.RuntimeShader
import com.shashwat.liquidass.internal.RuntimeShaderEffect
import com.shashwat.liquidass.internal.chain
import com.shashwat.liquidass.isRenderEffectSupported
import com.shashwat.liquidass.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language
import kotlin.contracts.ExperimentalContracts

fun BackdropEffectScope.effect(effect: RenderEffect) {
    if (!isRenderEffectSupported()) return

    renderEffect = renderEffect.chain(effect)
}
