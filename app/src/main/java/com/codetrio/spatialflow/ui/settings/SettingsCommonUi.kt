@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.Alignment
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val SmoothSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow
)

@Composable
fun SettingsDetailTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    onBack: () -> Unit
) {
    LargeTopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack, shapes = ExpressiveButtonTokens.iconShapes()) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            titleContentColor = MaterialTheme.colorScheme.primary,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

/**
 * Material 3 Expressive Settings Scaffold with automatic exitUntilCollapsed scroll behavior.
 * Automatically connects the LargeTopAppBar with the scrolling content list below it.
 */
@Composable
fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SettingsDetailTopBar(
                title = title,
                scrollBehavior = scrollBehavior,
                onBack = onBack
            )
        },
        content = content
    )
}

@Composable
fun SettingsHeader(
    text: String,
    badge: (@Composable () -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 24.dp, bottom = 12.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary
        )
        if (badge != null) {
            Spacer(modifier = Modifier.width(8.dp))
            badge()
        }
    }
}

@Composable
fun SettingsGroupCard(
    items: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier,
    containerColors: List<Color>? = null,
    defaultContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        items.forEachIndexed { index, item ->
            val shape = getSettingsSegmentedShape(index, items.size)
            val containerColor = containerColors?.getOrNull(index) ?: defaultContainerColor
            Surface(
                shape = shape,
                color = containerColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                item()
            }
        }
    }
}

private val SettingsSegmentedSingleShape = RoundedCornerShape(24.dp)
private val SettingsSegmentedTopShape = RoundedCornerShape(
    topStart = 24.dp,
    topEnd = 24.dp,
    bottomStart = 4.dp,
    bottomEnd = 4.dp
)
private val SettingsSegmentedBottomShape = RoundedCornerShape(
    topStart = 4.dp,
    topEnd = 4.dp,
    bottomStart = 24.dp,
    bottomEnd = 24.dp
)
private val SettingsSegmentedMiddleShape = RoundedCornerShape(4.dp)

fun getSettingsSegmentedShape(index: Int, total: Int): Shape {
    return when {
        total <= 1 -> SettingsSegmentedSingleShape
        index <= 0 -> SettingsSegmentedTopShape
        index >= total - 1 -> SettingsSegmentedBottomShape
        else -> SettingsSegmentedMiddleShape
    }
}

@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    shape: Shape = SettingsSegmentedSingleShape,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

data class SelectionOption<T>(
    val key: T,
    val title: String,
    val description: String? = null,
    val icon: ImageVector? = null
)

/**
 * Segmented connected selection list for bottom sheets and dialogs.
 * Features:
 * - Connected morphing shapes via getSettingsSegmentedShape
 * - Material 3 Expressive List Selected State (secondaryContainer on selected, surfaceContainer on unselected)
 * - Zero borders (border = null)
 * - Smooth animated color transitions
 * - Tactile haptic feedback on row and radio button taps
 */
@Composable
fun <T> SegmentedSelectionList(
    options: List<SelectionOption<T>>,
    selectedKey: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    unselectedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainer
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option.key == selectedKey
            val shape = getSettingsSegmentedShape(index, options.size)
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) selectedContainerColor else unselectedContainerColor,
                label = "segmentedSelectionContainerColor"
            )
            val headlineColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                label = "segmentedSelectionHeadlineColor"
            )
            val supportingColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "segmentedSelectionSupportingColor"
            )
            val iconTint by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "segmentedSelectionIconTint"
            )

            Surface(
                shape = shape,
                color = containerColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                ListItem(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option.key)
                        },
                    headlineContent = {
                        Text(
                            text = option.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = headlineColor
                        )
                    },
                    supportingContent = option.description?.let { desc ->
                        {
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = supportingColor
                            )
                        }
                    },
                    leadingContent = option.icon?.let { icon ->
                        {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    trailingContent = {
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(option.key)
                            }
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
}

/**
 * Canonical Material 3 Expressive Connected Button Group.
 * Features:
 *  - Official ButtonGroup with pushing neighbor effect via with(scope) { Modifier.animateWidth(interactionSource) }
 *  - Organic spring physics (expandedRatio = 0.25f)
 *  - Dynamic connected leading, middle, and trailing ToggleButton shapes without hardcoded corner radii
 *  - Native Material 3 Expressive theming tokens
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ExpressiveConnectedButtonGroup(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    buttonHeight: Dp = 48.dp,
    expandedRatio: Float = 0.25f,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    animatePressing: Boolean = true,
    itemContent: @Composable (item: T, checked: Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    ButtonGroup(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        expandedRatio = if (animatePressing) expandedRatio else 0.0f,
        overflowIndicator = {}
    ) {
        val scope = this
        items.forEachIndexed { index, item ->
            val checked = item == selectedItem
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember(item) { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()

                    val shapes = when {
                        items.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }

                    ToggleButton(
                        checked = if (animatePressing) (checked || isPressed) else checked,
                        onCheckedChange = {
                            if (!checked) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onItemSelected(item)
                            }
                        },
                        interactionSource = interactionSource,
                        modifier = with(scope) {
                            if (animatePressing) {
                                Modifier
                                    .animateWidth(interactionSource)
                                    .weight(1f)
                                    .height(buttonHeight)
                            } else {
                                Modifier
                                    .weight(1f)
                                    .height(buttonHeight)
                            }
                        },
                        shapes = shapes,
                        colors = ToggleButtonDefaults.toggleButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        contentPadding = contentPadding
                    ) {
                        itemContent(item, checked)
                    }
                },
                menuContent = {}
            )
        }
    }
}

