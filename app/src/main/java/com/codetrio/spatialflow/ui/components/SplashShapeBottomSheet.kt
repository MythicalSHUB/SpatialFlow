@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.components

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import android.graphics.Path as AndroidPath

/**
 * Pixel-perfect standalone real vector preview for any [SplashShape].
 * Reads directly from precomputed [SplashShapeCache]; zero allocations during frame draw or scroll.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplashShapePreview(
    shape: SplashShape,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val bounds = remember(shape) { SplashShapeCache.getBounds(shape) }
    val path = remember(shape) { SplashShapeCache.getPath(shape) }
    val colorArgb = color.toArgb()
    val paint = remember(colorArgb) {
        Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
            this.color = colorArgb
        }
    }

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val targetDim = minOf(size.width, size.height) * 0.80f
        val scale = targetDim / bounds[2]

        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            nativeCanvas.save()
            nativeCanvas.translate(cx, cy)
            nativeCanvas.scale(scale, scale)
            nativeCanvas.translate(-bounds[0], -bounds[1])
            nativeCanvas.drawPath(path, paint)
            nativeCanvas.restore()
        }
    }
}

/**
 * Material 3 Expressive Bottom Sheet for selecting the SpatialFlow splash shape.
 * Features:
 * - Live interactive Hero Preview showing real dual-tone ambient and hero containers with dynamic logo colors.
 * - Interactive Motion Preview test runner with proper coroutine cancellation.
 * - Responsive 3-column grid displaying all 35 official Material 3 Expressive shapes.
 * - Recomposition-isolated [SplashShapeGridCard] for fluid 120 FPS scrolling.
 * - Tactile spring-press scaling, haptic feedback, and dynamic selected indicators.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplashShapeBottomSheet(
    onDismissRequest: () -> Unit,
    currentShapeId: String,
    onShapeSelect: (SplashShape) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shapes = remember { SplashShape.entries }
    val isDark = isSystemInDarkTheme()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var activePreviewShape by remember(currentShapeId) {
        mutableStateOf(SplashShape.fromId(currentShapeId))
    }

    // Hero interactive animation drivers
    val heroScale = remember { Animatable(1.0f) }
    val heroRotation = remember { Animatable(0f) }
    val heroReveal = remember { Animatable(0f) }
    val heroAlpha = remember { Animatable(1.0f) }

    var animationJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            animationJob?.cancel()
        }
    }

    fun playHeroAnimation() {
        animationJob?.cancel()
        animationJob = scope.launch {
            heroScale.snapTo(1.0f)
            heroRotation.snapTo(0f)
            heroReveal.snapTo(0f)
            heroAlpha.snapTo(0.0f)

            // Single unbroken continuous spin (starts slow, cruises with momentum, smooth deceleration)
            launch {
                heroRotation.animateTo(
                    targetValue = 180f,
                    animationSpec = tween(
                        durationMillis = 1320,
                        easing = CubicBezierEasing(0.30f, 0.0f, 0.20f, 1.0f)
                    )
                )
            }

            // Soft fade-in at full size (no coming from center)
            launch {
                heroAlpha.animateTo(
                    targetValue = 1.0f,
                    animationSpec = tween(
                        durationMillis = 450,
                        easing = FastOutSlowInEasing
                    )
                )
            }

            // Subtle decaying pulse (organic micro-bounce)
            launch {
                heroScale.animateTo(
                    targetValue = 1.04f,
                    animationSpec = tween(
                        durationMillis = 220,
                        easing = FastOutSlowInEasing
                    )
                )
                heroScale.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(
                        dampingRatio = 0.50f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }

            delay(880)

            // Grand Reveal & exit
            launch {
                heroReveal.animateTo(
                    targetValue = 1.0f,
                    animationSpec = tween(440, easing = CubicBezierEasing(0.3f, 0.0f, 0.7f, 0.45f))
                )
            }
            launch {
                heroScale.animateTo(
                    targetValue = 1.15f,
                    animationSpec = tween(360, easing = FastOutSlowInEasing)
                )
            }
            launch {
                heroAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(280, delayMillis = 60, easing = FastOutSlowInEasing)
                )
            }

            delay(440)
            // Reset to steady state
            heroScale.snapTo(1.0f)
            heroRotation.snapTo(0f)
            heroReveal.snapTo(0f)
            heroAlpha.snapTo(1.0f)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            // ── Section 1: Header ──
            Column(modifier = Modifier.padding(bottom = 12.dp)) {
                Text(
                    text = "Splash Animation Shape",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Select a Material 3 Expressive shape for splash screen animation",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ── Section 2: Interactive Hero Live Preview ──
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Live Dual-Tone Preview Canvas
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        val activePath = remember(activePreviewShape) {
                            SplashShapeCache.getPath(activePreviewShape)
                        }
                        val shapeBounds = remember(activePreviewShape) {
                            SplashShapeCache.getBounds(activePreviewShape)
                        }
                        val revealPath = remember { AndroidPath() }

                        val surfaceColor = MaterialTheme.colorScheme.surface
                        val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
                        val primaryColor = MaterialTheme.colorScheme.primary
                        val logoColor = MaterialTheme.colorScheme.onPrimaryContainer

                        val bgPaint = remember(surfaceColor) {
                            Paint().apply {
                                isAntiAlias = true
                                color = surfaceColor.toArgb()
                                style = Paint.Style.FILL
                            }
                        }
                        val ambientPaint = remember(primaryContainerColor) {
                            Paint().apply {
                                isAntiAlias = true
                                color = primaryContainerColor.toArgb()
                                style = Paint.Style.FILL
                            }
                        }
                        val heroPaint = remember(primaryColor) {
                            Paint().apply {
                                isAntiAlias = true
                                color = primaryColor.toArgb()
                                style = Paint.Style.FILL
                            }
                        }

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val cx = w / 2f
                            val cy = h / 2f
                            val scale = heroScale.value
                            val rot = heroRotation.value
                            val reveal = heroReveal.value
                            val alpha = heroAlpha.value

                            // Portal cutout (hardware-accelerated Even-Odd fill, 0 stencil switches)
                            if (reveal > 0f) {
                                val maxR = hypot(cx, cy) * 1.05f
                                val startR = (w * 0.43f * scale)
                                val portalR = startR + (maxR - startR) * reveal

                                bgPaint.alpha = if (reveal > 0.85f) {
                                    (255 * (1f - (reveal - 0.85f) / 0.15f)).toInt().coerceIn(0, 255)
                                } else {
                                    255
                                }

                                revealPath.rewind()
                                revealPath.fillType = AndroidPath.FillType.EVEN_ODD
                                revealPath.addRect(0f, 0f, w, h, AndroidPath.Direction.CW)
                                revealPath.addCircle(cx, cy, portalR, AndroidPath.Direction.CW)
                                drawIntoCanvas {
                                    it.nativeCanvas.drawPath(revealPath, bgPaint)
                                }
                            } else {
                                bgPaint.alpha = 255
                                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, w, h, bgPaint) }
                            }

                            if (scale > 0.01f && alpha > 0.01f) {
                                ambientPaint.alpha = (255 * alpha * 0.65f).toInt().coerceIn(0, 255)
                                heroPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)

                                val shapeCx = shapeBounds[0]
                                val shapeCy = shapeBounds[1]
                                val baseDim = shapeBounds[2]

                                drawIntoCanvas { canvas ->
                                    val nc = canvas.nativeCanvas

                                    // Outer ambient layer (Large shape rotates DOWN)
                                    val ambScale = (w * 0.86f * scale) / baseDim
                                    nc.save()
                                    nc.translate(cx, cy)
                                    nc.rotate(-rot)
                                    nc.scale(ambScale, ambScale)
                                    nc.translate(-shapeCx, -shapeCy)
                                    nc.drawPath(activePath, ambientPaint)
                                    nc.restore()

                                    // Inner hero layer (Smaller shape rotates UP)
                                    val hScale = (w * 0.64f * scale) / baseDim
                                    nc.save()
                                    nc.translate(cx, cy)
                                    nc.rotate(rot)
                                    nc.scale(hScale, hScale)
                                    nc.translate(-shapeCx, -shapeCy)
                                    nc.drawPath(activePath, heroPaint)
                                    nc.restore()
                                }
                            }
                        }

                        // Dynamic Color Brand Logo over center
                        Image(
                            painter = painterResource(
                                if (isDark) R.drawable.splash_logo_static_dark else R.drawable.splash_logo_static_light
                            ),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(logoColor),
                            modifier = Modifier
                                .size(54.dp)
                                .graphicsLayer {
                                    this.alpha = heroAlpha.value
                                }
                        )
                    }

                    Spacer(Modifier.width(14.dp))

                    // Right: Info & Play Animation Button
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activePreviewShape.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (activePreviewShape.id == currentShapeId) "Active Selection" else "Previewing Shape",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (activePreviewShape.id == currentShapeId) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (activePreviewShape.id == currentShapeId) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playHeroAnimation()
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shapes = ExpressiveButtonTokens.shapes()) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play Preview",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Test Motion", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // ── Section 3: 3-Column Expressive Shape Grid ──
            Text(
                text = "All Shapes (${shapes.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            val gridState = rememberLazyGridState()
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(
                    items = shapes,
                    key = { it.id },
                    contentType = { "SplashShapeCard" }
                ) { shape ->
                    SplashShapeGridCard(
                        shape = shape,
                        isSelected = shape.id == currentShapeId,
                        isPreviewed = shape == activePreviewShape,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activePreviewShape = shape
                            onShapeSelect(shape)
                            playHeroAnimation()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Isolated grid item card for [SplashShapeBottomSheet].
 * Isolated composable with stable parameters allows Compose to skip recomposition for unchanged cards.
 */
@Composable
private fun SplashShapeGridCard(
    shape: SplashShape,
    isSelected: Boolean,
    isPreviewed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "shapeCardScale"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            isPreviewed -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = when {
            isSelected -> androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            isPreviewed -> androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            else -> androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        },
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .height(106.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            // Checkmark badge for selected item
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            // Center column: Real Vector Shape + Label
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                SplashShapePreview(
                    shape = shape,
                    modifier = Modifier.size(46.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = shape.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
