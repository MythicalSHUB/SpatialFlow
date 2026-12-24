@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class
)

package com.codetrio.spatialflow.ui.muzocloud

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import com.codetrio.spatialflow.ui.components.SegmentedItemPosition
import com.codetrio.spatialflow.ui.components.damageBoundary
import com.codetrio.spatialflow.ui.components.segmentedItemShape
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.ui.theme.SpatialShapes
import com.codetrio.spatialflow.ui.theme.stableStatusBars
import com.codetrio.spatialflow.ui.theme.stableStatusBarsPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val QuickReactionEmojis = listOf("❤️", "🔥", "😂", "👍", "🎵", "😮")

data class MessageOverlayAction(
    val icon: ImageVector,
    val label: String,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Resolves `data:image/...;base64,...` strings asynchronously on [Dispatchers.Default]
 * via an in-memory bounded LRU cache; passes `https://` URLs through immediately.
 */
@Composable
internal fun rememberChatImageModel(mediaUrl: String): Any? {
    val isDataUri = remember(mediaUrl) { mediaUrl.startsWith("data:image/", ignoreCase = true) }
    val decoded by produceState<Any?>(
        initialValue = if (isDataUri) null else mediaUrl,
        key1 = mediaUrl
    ) {
        value = if (isDataUri) {
            ChatMediaHelper.decodeDataImageBytes(mediaUrl)
        } else {
            mediaUrl
        }
    }
    return decoded
}

@Composable
internal fun ChatMediaBubbleContent(
    mediaUrl: String,
    mediaType: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ephemeralOnly: Boolean = false
) {
    val appContext = LocalContext.current.applicationContext
    val model = rememberChatImageModel(mediaUrl)
    val isGif = remember(mediaUrl, mediaType) { ChatMediaHelper.isGifMimeOrUrl(mediaType, mediaUrl) }

    val imageRequest = remember(model, ephemeralOnly, isGif, appContext) {
        if (model == null) null
        else ImageRequest.Builder(appContext)
            .data(model)
            .size(ImageSemanticSize.ThumbnailLarge.pxSize, ImageSemanticSize.ThumbnailLarge.pxSize)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(if (isGif) 0 else ImageSemanticSize.ThumbnailLarge.crossfadeDurationMs)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(if (ephemeralOnly) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .build()
    }

    val mediaShape = SpatialShapes.MediumLarge
    Box(
        modifier = modifier
            .widthIn(min = 120.dp, max = 248.dp)
            .heightIn(min = 110.dp, max = 260.dp)
            .clip(mediaShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
    ) {
        if (imageRequest != null) {
            SpatialImage(
                model = imageRequest,
                contentDescription = if (isGif) "GIF attachment" else "Image attachment",
                size = ImageSemanticSize.ThumbnailLarge,
                shape = mediaShape,
                contentScale = ContentScale.Crop,
                crossfade = !isGif,
                showShimmer = !isGif,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 110.dp, max = 260.dp)
                    .then(if (isGif) Modifier.damageBoundary() else Modifier)
            )
        } else {
            Box(
                modifier = Modifier.size(160.dp, 110.dp),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator(modifier = Modifier.size(24.dp).damageBoundary())
            }
        }
        if (isGif) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.68f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = "GIF",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun ChatMediaLightboxDialog(
    mediaUrl: String,
    mediaType: String?,
    onDismiss: () -> Unit,
    ephemeralOnly: Boolean = false
) {
    val appContext = LocalContext.current.applicationContext
    val model = rememberChatImageModel(mediaUrl)
    val isGif = remember(mediaUrl, mediaType) { ChatMediaHelper.isGifMimeOrUrl(mediaType, mediaUrl) }
    val imageRequest = remember(model, ephemeralOnly, isGif, appContext) {
        if (model == null) null
        else ImageRequest.Builder(appContext)
            .data(model)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(if (isGif) 0 else 140)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(if (ephemeralOnly) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .build()
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                        onTap = { if (scale <= 1.05f) onDismiss() }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = nextScale
                        offset = if (nextScale > 1f) offset + pan else Offset.Zero
                    }
                }
        ) {
            if (imageRequest != null) {
                SpatialImage(
                    model = imageRequest,
                    contentDescription = if (isGif) "Full GIF preview" else "Full image preview",
                    size = ImageSemanticSize.Original,
                    innerBorder = null,
                    showShimmer = false,
                    showBackground = false,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.Center)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .then(if (isGif) Modifier.damageBoundary() else Modifier)
                )
            }

            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.56f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .stableStatusBarsPadding()
                    .padding(12.dp)
                    .size(48.dp),
                shapes = ExpressiveButtonTokens.iconShapes()
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close preview")
            }
        }
    }
}

@Composable
internal fun ChatSongCardContent(
    songPayload: SharedSongPayload,
    isMine: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
    ) {
        SpatialImage(
            model = songPayload.thumbnailUrl,
            contentDescription = songPayload.title,
            size = ImageSemanticSize.ThumbnailSmall,
            shape = SpatialShapes.concentricRounded(20.dp, 8.dp),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = songPayload.title,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = GoogleSansFlexTitle),
                fontWeight = FontWeight.Bold,
                color = if (isMine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = songPayload.artist,
                style = MaterialTheme.typography.bodySmall,
                color = if (isMine) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play in SpatialFlow",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun ChatReactionBar(
    reactions: Map<String, List<Long>>,
    myUserId: Long,
    isMine: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (reactions.isEmpty()) return
    val sorted = remember(reactions) {
        reactions.entries
            .filter { it.value.isNotEmpty() }
            .sortedByDescending { it.value.size }
    }
    if (sorted.isEmpty()) return

    val chipsContent: @Composable () -> Unit = {
        sorted.forEach { (emoji, userIds) ->
            val reactedByMe = myUserId > 0L && userIds.contains(myUserId)
            Surface(
                shape = CircleShape,
                color = if (reactedByMe) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .then(
                        if (reactedByMe) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        else Modifier
                    )
                    .clip(CircleShape)
                    .clickable { onToggle(emoji) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = emoji, fontSize = 13.sp)
                    Text(
                        text = userIds.size.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (reactedByMe) FontWeight.Bold else FontWeight.Medium,
                        color = if (reactedByMe) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }

    if (sorted.size <= 3) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp, if (isMine) Alignment.End else Alignment.Start),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
        ) {
            chipsContent()
        }
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp, if (isMine) Alignment.End else Alignment.Start),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = modifier
        ) {
            chipsContent()
        }
    }
}

/**
 * Messenger-style press-and-hold floating overlay pairing a staggered emoji reaction pill bar
 * with a segmented action card anchored in a single-pass [Layout] with draw-phase scrim fading.
 */
@Composable
internal fun MessageReactionOverlay(
    anchorBounds: Rect?,
    isMine: Boolean,
    selectedEmoji: String?,
    onSelectEmoji: (String) -> Unit,
    onDismiss: () -> Unit,
    actions: List<MessageOverlayAction>
) {
    var showCustomEmojiDialog by remember { mutableStateOf(false) }

    if (showCustomEmojiDialog) {
        CustomReactionEmojiDialog(
            onDismiss = { showCustomEmojiDialog = false },
            onConfirm = { emoji ->
                showCustomEmojiDialog = false
                onSelectEmoji(emoji)
            }
        )
    }

    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Popup(
        alignment = Alignment.TopStart,
        properties = PopupProperties(
            focusable = true,
            clippingEnabled = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        ),
        onDismissRequest = onDismiss
    ) {
        BackHandler(onBack = onDismiss)
        val scrimAlpha = remember { Animatable(0f) }
        val cardScale = remember { Animatable(0.88f) }
        val emojiPops = remember { Array(QuickReactionEmojis.size) { Animatable(0f) } }

        // Single LaunchedEffect driving scrim, card scale, and all staggered emoji pops concurrently.
        LaunchedEffect(Unit) {
            launch { scrimAlpha.animateTo(1f, effectsSpec) }
            launch { cardScale.animateTo(1f, spatialSpec) }
            for (i in emojiPops.indices) {
                launch {
                    delay(i * 22L)
                    emojiPops[i].animateTo(1f, spatialSpec)
                }
            }
        }

        val density = LocalDensity.current
        val topSafePx = WindowInsets.stableStatusBars.getTop(density).toFloat() + with(density) { 16.dp.toPx() }
        val bottomSafePx = with(density) { 96.dp.toPx() }
        val marginPx = with(density) { 14.dp.toPx() }
        val gapPx = with(density) { 10.dp.toPx() }

        Layout(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(color = Color.Black, alpha = 0.36f * scrimAlpha.value)
                }
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                },
            content = {
                // Child 0: Floating emoji pill bar
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 12.dp,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = cardScale.value
                            scaleY = cardScale.value
                            alpha = scrimAlpha.value
                        }
                        .pointerInput(Unit) { detectTapGestures { /* absorb tap inside bar */ } }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        QuickReactionEmojis.forEachIndexed { idx, emoji ->
                            val isSelected = selectedEmoji == emoji
                            val popAnim = emojiPops[idx]
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .graphicsLayer {
                                        val p = popAnim.value
                                        val s = 0.35f + 0.65f * p
                                        scaleX = s
                                        scaleY = s
                                        translationY = (1f - p) * 14f
                                        alpha = p.coerceIn(0f, 1f)
                                    }
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                    .clickable { onSelectEmoji(emoji) }
                            ) {
                                Text(text = emoji, fontSize = 23.sp)
                            }
                        }
                        IconButton(
                            onClick = { showCustomEmojiDialog = true },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.size(48.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddReaction,
                                contentDescription = "Choose custom emoji",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Child 1: Paired segmented action menu card
                if (actions.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .width(216.dp)
                            .graphicsLayer {
                                scaleX = cardScale.value
                                scaleY = cardScale.value
                                alpha = scrimAlpha.value
                            }
                            .pointerInput(Unit) { detectTapGestures { /* absorb tap inside menu */ } }
                    ) {
                        actions.forEachIndexed { idx, action ->
                            val position = when {
                                actions.size == 1 -> SegmentedItemPosition.Single
                                idx == 0 -> SegmentedItemPosition.First
                                idx == actions.lastIndex -> SegmentedItemPosition.Last
                                else -> SegmentedItemPosition.Middle
                            }
                            val tint = if (action.isDestructive) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                            Surface(
                                shape = segmentedItemShape(position, large = 20.dp, small = 6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shadowElevation = 8.dp,
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onDismiss()
                                        action.onClick()
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = GoogleSansFlexBody),
                                        fontWeight = FontWeight.Medium,
                                        color = tint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val maxW = constraints.maxWidth
            val maxH = constraints.maxHeight
            val safeInnerMaxW = (maxW - (marginPx * 2f).roundToInt()).coerceAtLeast(1)
            val childConstraints = Constraints(maxWidth = safeInnerMaxW, maxHeight = maxH)

            val pillPlaceable = measurables[0].measure(childConstraints)
            val actionsPlaceable = measurables.getOrNull(1)?.measure(childConstraints)

            val fallbackCenterY = maxH * 0.44f
            val anchorTop = anchorBounds?.top ?: (fallbackCenterY - 28f)
            val anchorBottom = anchorBounds?.bottom ?: (fallbackCenterY + 28f)

            val pillW = pillPlaceable.width
            val pillH = pillPlaceable.height
            val actionsH = actionsPlaceable?.height ?: 0
            val placePillAbove = (anchorTop - gapPx - pillH) >= topSafePx

            val maxPillY = (maxH - bottomSafePx - pillH - if (actionsH > 0) actionsH + gapPx else 0f)
                .coerceAtLeast(topSafePx)
            val pillY = if (placePillAbove) {
                (anchorTop - gapPx - pillH).coerceIn(topSafePx, maxPillY)
            } else {
                (anchorBottom + gapPx).coerceIn(topSafePx, maxPillY)
            }
            val pillX = if (isMine) {
                (maxW - marginPx - pillW).coerceAtLeast(marginPx)
            } else {
                marginPx
            }

            val placeActionsBelow = placePillAbove && (anchorBottom + gapPx + actionsH) <= (maxH - bottomSafePx)
            val actionsY = when {
                actionsPlaceable == null -> 0f
                placeActionsBelow -> anchorBottom + gapPx
                else -> (pillY + pillH + gapPx).coerceAtMost((maxH - bottomSafePx - actionsH).coerceAtLeast(topSafePx))
            }
            val actionsX = if (actionsPlaceable != null && isMine) {
                (maxW - marginPx - actionsPlaceable.width).coerceAtLeast(marginPx)
            } else {
                marginPx
            }

            layout(maxW, maxH) {
                pillPlaceable.placeRelative(pillX.roundToInt(), pillY.roundToInt())
                actionsPlaceable?.placeRelative(actionsX.roundToInt(), actionsY.roundToInt())
            }
        }
    }
}

@Composable
private fun CustomReactionEmojiDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var emojiInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Reaction") },
        text = {
            OutlinedTextField(
                value = emojiInput,
                onValueChange = { emojiInput = ChatMediaHelper.trimEmojiCodePoints(it) },
                singleLine = true,
                placeholder = { Text("Paste or pick an emoji") },
                shape = SpatialShapes.MediumLarge,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = emojiInput.isNotBlank(),
                onClick = { onConfirm(emojiInput) },
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text("React")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ExpressiveButtonTokens.shapes()) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun ChatStagedMediaBar(
    stagedMedia: StagedChatMedia,
    isUploading: Boolean,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGif = remember(stagedMedia) {
        ChatMediaHelper.isGifMimeOrUrl(stagedMedia.mimeType, stagedMedia.uri.toString())
    }
    Surface(
        shape = SpatialShapes.MediumLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                SpatialImage(
                    model = stagedMedia.uri,
                    contentDescription = if (isGif) "Selected GIF" else "Selected image",
                    size = ImageSemanticSize.AvatarSmall,
                    shape = SpatialShapes.concentricRounded(16.dp, 6.dp),
                    showShimmer = false,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (isUploading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(SpatialShapes.concentricRounded(16.dp, 6.dp))
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator(modifier = Modifier.size(22.dp).damageBoundary())
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        isUploading -> "Uploading media…"
                        isGif -> "GIF attached"
                        else -> "Image attached"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "Add a caption or tap Send",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                enabled = !isUploading,
                onClick = onRemove,
                modifier = Modifier.size(48.dp),
                shapes = ExpressiveButtonTokens.iconShapes()
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove attachment")
            }
        }
    }
}

@Composable
internal fun ChatMediaAttachButton(
    enabled: Boolean,
    onMediaPicked: (StagedChatMedia) -> Unit,
    modifier: Modifier = Modifier
) {
    // Avoid synchronous ContentResolver.getType() IPC on Main; MIME is resolved on Dispatchers.IO during upload.
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onMediaPicked(StagedChatMedia(uri = uri, mimeType = null))
        }
    }
    FilledTonalIconButton(
        enabled = enabled,
        onClick = {
            launcher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        modifier = modifier.size(48.dp),
        shapes = ExpressiveButtonTokens.iconShapes()
    ) {
        Icon(Icons.Rounded.Image, contentDescription = "Attach GIF or image")
    }
}

/**
 * Accepts rich content (GIFs, stickers, images) pasted or tapped from Gboard / Samsung Keyboard.
 * Uses only the ClipDescription hint on Main; full MIME probing runs off-main inside readChatMediaFromUri.
 */
@Composable
internal fun rememberChatContentReceiverModifier(
    onMediaReceived: (StagedChatMedia) -> Unit
): Modifier {
    val listener = remember(onMediaReceived) {
        ReceiveContentListener { transferableContent: TransferableContent ->
            if (!transferableContent.hasMediaType(MediaType.Image)) {
                return@ReceiveContentListener transferableContent
            }
            var handled = false
            val clipDesc = transferableContent.clipEntry.clipData.description
            val mimeHint = clipDesc?.takeIf { it.mimeTypeCount > 0 }?.getMimeType(0)
            transferableContent.consume { item ->
                val uri = item.uri ?: return@consume false
                if (!handled) {
                    handled = true
                    onMediaReceived(StagedChatMedia(uri = uri, mimeType = mimeHint))
                }
                true
            }
        }
    }
    return Modifier.contentReceiver(listener)
}
