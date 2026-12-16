package com.codetrio.spatialflow.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage

/**
 * Renders standard (static) album art as an edge-to-edge immersive visual layer
 * with seamless edge-to-edge cropping and smooth hardware-accelerated crossfade transitions.
 */
@Composable
fun ImmersiveStaticArtwork(
    artworkUrl: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Hardware-accelerated crossfade when track changes
        AnimatedContent(
            targetState = artworkUrl,
            transitionSpec = {
                fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(animationSpec = tween(400, easing = FastOutSlowInEasing))
            },
            label = "immersive_artwork_crossfade",
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize()
        ) { targetModel ->
            if (targetModel != null) {
                SpatialImage(
                    model = targetModel,
                    contentDescription = contentDescription,
                    size = ImageSemanticSize.Cover,
                    shape = RectangleShape,
                    innerBorder = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
