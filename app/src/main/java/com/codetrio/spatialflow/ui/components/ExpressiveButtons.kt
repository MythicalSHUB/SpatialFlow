@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared Material 3 Expressive button tokens and interaction helpers.
 * Uses explicit resting (CircleShape) -> pressed (squircle) shapes so press-state
 * morphing is unmistakable under MaterialExpressiveTheme(MotionScheme.expressive()).
 */
object ExpressiveButtonTokens {
    private val DefaultPressedShape = RoundedCornerShape(12.dp)
    private val CompactPressedShape = RoundedCornerShape(10.dp)

    @Composable
    fun shapes(
        pressedShape: RoundedCornerShape = DefaultPressedShape
    ): ButtonShapes = ButtonDefaults.shapes(
        shape = CircleShape,
        pressedShape = pressedShape
    )

    @Composable
    fun iconShapes(
        pressedShape: RoundedCornerShape = CompactPressedShape
    ): IconButtonShapes = IconButtonDefaults.shapes(
        shape = CircleShape,
        pressedShape = pressedShape
    )
}

/**
 * Expressive multi-button container with spring-driven neighbor-pushing width expansion.
 */
@Composable
fun ExpressiveActionButtonGroup(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    expandedRatio: Float = 0.20f,
    content: ButtonGroupScope.() -> Unit
) {
    ButtonGroup(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        expandedRatio = expandedRatio,
        overflowIndicator = {},
        content = content
    )
}

fun ButtonGroupScope.expressiveItem(
    interactionSource: MutableInteractionSource,
    weight: Float = 1f,
    content: @Composable RowScope.() -> Unit
) {
    customItem(
        buttonGroupContent = {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .animateWidth(interactionSource)
                    .weight(weight),
                content = content
            )
        },
        menuContent = {}
    )
}
