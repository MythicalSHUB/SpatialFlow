@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.data.sourcepool.adaptive.HealthVerdict
import com.codetrio.spatialflow.data.sourcepool.adaptive.ProviderEndpoint
import com.codetrio.spatialflow.data.sourcepool.adaptive.ProviderPingResult
import com.codetrio.spatialflow.ui.theme.concentricInner

@Composable
fun CheckProvidersScreen(
    navController: NavController,
    viewModel: CheckProvidersViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val haptic = LocalHapticFeedback.current
    val resultsMap by viewModel.pingResults.collectAsStateWithLifecycle()
    val isPingingAll by viewModel.isPingingAll.collectAsStateWithLifecycle()
    val pingingIds by viewModel.pingingIds.collectAsStateWithLifecycle()
    val currentFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()

    val groupedByProvider = remember(resultsMap, currentFilter) {
        val allResults = resultsMap.values
        val filtered = when (currentFilter) {
            ProviderFilter.ALL -> allResults.toList()
            ProviderFilter.LIVE -> allResults.filter { it.verdict == HealthVerdict.LIVE }
            ProviderFilter.ISSUES -> allResults.filter {
                it.verdict == HealthVerdict.DEAD ||
                    it.verdict == HealthVerdict.RATE_LIMITED ||
                    it.verdict == HealthVerdict.NOT_CONFIGURED
            }
        }
        filtered.groupBy { it.endpoint.groupName }
    }

    SettingsScaffold(
        title = "Check Providers",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Top Summary Header Card ──────────────────────────────
            item(key = "diagnostic_header", contentType = "diagnostic_header") {
                DiagnosticHeaderCard(
                    stats = stats,
                    isPingingAll = isPingingAll,
                    onPingAll = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.pingAll()
                    }
                )
            }

            // ── Material 3 Expressive Connected Filter Bar ───────────
            item(key = "filter_bar", contentType = "filter_bar") {
                FilterTabBar(
                    selectedFilter = currentFilter,
                    stats = stats,
                    onSelectFilter = { filter ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setFilter(filter)
                    }
                )
            }

            // ── Grouped Provider Cards (SettingsGroupCard) ───────────
            if (groupedByProvider.isEmpty()) {
                item(key = "empty_state", contentType = "empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (currentFilter) {
                                ProviderFilter.LIVE -> "No endpoints are currently live."
                                ProviderFilter.ISSUES -> "No issues detected. All providers are healthy!"
                                ProviderFilter.ALL -> "No providers registered."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                groupedByProvider.forEach { (groupName, items) ->
                    item(key = "header_$groupName", contentType = "group_header") {
                        SettingsHeader(groupName)
                    }

                    item(key = "card_$groupName", contentType = "group_card") {
                        ProviderGroupCard(
                            items = items,
                            pingingIds = pingingIds,
                            isPingingAll = isPingingAll,
                            onRePing = { endpointId ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.pingSingle(endpointId)
                            }
                        )
                    }
                }
            }

            item(key = "bottom_space", contentType = "bottom_spacer") {
                Spacer(modifier = Modifier.height(100.dp))
            }
        }
    }
}

/**
 * Modern Material 3 Expressive Telemetry Header Card.
 * Prominently displays the big number of active providers with real-time latency and quick benchmark action.
 */
@Composable
private fun DiagnosticHeaderCard(
    stats: CheckProvidersStats,
    isPingingAll: Boolean,
    onPingAll: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Big Prominent Counter & Live Telemetry
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${stats.liveCount}",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (stats.liveCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            lineHeight = 44.sp
                        )
                        Text(
                            text = "/ ${stats.total}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val statusDotColor = when {
                            isPingingAll -> MaterialTheme.colorScheme.primary
                            stats.deadCount > 0 || stats.rateLimitedCount > 0 -> MaterialTheme.colorScheme.error
                            stats.liveCount > 0 -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )

                        Text(
                            text = if (isPingingAll) {
                                "Benchmarking..."
                            } else if (stats.deadCount > 0 || stats.rateLimitedCount > 0) {
                                "Active • ${stats.deadCount + stats.rateLimitedCount} Issues"
                            } else if (stats.liveCount > 0) {
                                "Active Providers • All Live"
                            } else {
                                "Providers Registered"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (stats.avgLatencyMs > 0) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Text(
                                text = "${stats.avgLatencyMs} ms avg",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Right: Compact Material 3 Expressive Action Button
                Button(
                    onClick = onPingAll,
                    enabled = !isPingingAll,
                    modifier = Modifier.height(44.dp),
                    shapes = ExpressiveButtonTokens.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isPingingAll) {
                            CircularWavyProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = if (isPingingAll) "Probing" else "Ping All",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (isPingingAll) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Filter Bar using Material 3 Expressive connected ToggleButtons.
 */
@Composable
private fun FilterTabBar(
    selectedFilter: ProviderFilter,
    stats: CheckProvidersStats,
    onSelectFilter: (ProviderFilter) -> Unit
) {
    val filters = listOf(
        ProviderFilter.ALL to "All (${stats.total})",
        ProviderFilter.LIVE to "Live (${stats.liveCount})",
        ProviderFilter.ISSUES to "Issues (${stats.deadCount + stats.rateLimitedCount + stats.notConfiguredCount})"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        filters.forEachIndexed { index, (filter, label) ->
            val checked = selectedFilter == filter
            val shapes = when {
                filters.size == 1 -> ToggleButtonDefaults.shapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == filters.size - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }

            ToggleButton(
                checked = checked,
                onCheckedChange = { onSelectFilter(filter) },
                shapes = shapes,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Sleek row item inside Settings group card with parent/child adaptive styling.
 * Note: Never displays or exposes any URL string.
 */
@Composable
private fun ProviderRowItem(
    pingResult: ProviderPingResult,
    isPinging: Boolean,
    isChild: Boolean = false,
    onRePing: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var isErrorExpanded by remember { mutableStateOf(false) }

    val endpoint = pingResult.endpoint
    val hasError = pingResult.exactError != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (hasError) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isErrorExpanded = !isErrorExpanded
                }
            }
    ) {
        ListItem(
            headlineContent = {
                Text(
                    text = endpoint.displayName,
                    style = if (isChild) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isChild) FontWeight.Medium else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            supportingContent = {
                Text(
                    text = endpoint.qualityLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingContent = {
                if (!isChild) {
                    val iconCorner = 24.dp.concentricInner(12.dp)
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(iconCorner))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = endpoint.iconRes),
                            contentDescription = endpoint.displayName,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CurvedBranchConnector(
                            modifier = Modifier.size(width = 22.dp, height = 32.dp)
                        )

                        val iconCorner = 18.dp.concentricInner(8.dp)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(iconCorner))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = endpoint.iconRes),
                                contentDescription = endpoint.displayName,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusBadge(pingResult = pingResult, isPinging = isPinging)

                    IconButton(
                        onClick = onRePing,
                        enabled = !isPinging,
                        modifier = Modifier.size(if (isChild) 32.dp else 36.dp),
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        if (isPinging) {
                            CircularWavyProgressIndicator(
                                modifier = Modifier.size(if (isChild) 16.dp else 18.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Re-test ${endpoint.displayName}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (isChild) 16.dp else 18.dp)
                            )
                        }
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        // Expandable Error Detail Card (Click-to-view, never clutters UI by default)
        AnimatedVisibility(
            visible = isErrorExpanded && hasError,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (pingResult.verdict == HealthVerdict.RATE_LIMITED) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                        }
                    )
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (pingResult.verdict == HealthVerdict.RATE_LIMITED) {
                                    Icons.Rounded.WarningAmber
                                } else {
                                    Icons.Rounded.ErrorOutline
                                },
                                contentDescription = null,
                                tint = if (pingResult.verdict == HealthVerdict.RATE_LIMITED) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (pingResult.verdict == HealthVerdict.RATE_LIMITED) "Rate Limit Active" else "Diagnostic Detail",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (pingResult.verdict == HealthVerdict.RATE_LIMITED) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }

                        IconButton(
                            onClick = {
                                val errorDetails = buildString {
                                    appendLine("Provider: ${endpoint.displayName}")
                                    appendLine("Status: ${pingResult.verdict.name}")
                                    pingResult.httpCode?.let { appendLine("HTTP Code: $it") }
                                    pingResult.exactError?.let { appendLine("Error: $it") }
                                    pingResult.rawException?.let { appendLine("Details: $it") }
                                }
                                clipboardManager.setText(AnnotatedString(errorDetails))
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                Toast.makeText(context, "Diagnostic error copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(28.dp),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy Error Details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = pingResult.exactError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (!pingResult.rawException.isNullOrBlank()) {
                        Text(
                            text = pingResult.rawException,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact Status Badge Pill.
 */
@Composable
private fun StatusBadge(
    pingResult: ProviderPingResult,
    isPinging: Boolean
) {
    if (isPinging || pingResult.verdict == HealthVerdict.PENDING) {
        BetaPill(
            text = "TESTING...",
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
        return
    }

    when (pingResult.verdict) {
        HealthVerdict.LIVE -> {
            val text = "${pingResult.latencyMs ?: 0} ms"
            BetaPill(
                text = text,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        HealthVerdict.RATE_LIMITED -> {
            BetaPill(
                text = "RATE LIMITED",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
        HealthVerdict.DEAD -> {
            val codeText = pingResult.httpCode?.let { "HTTP $it" } ?: "OFFLINE"
            BetaPill(
                text = codeText,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        }
        HealthVerdict.NOT_CONFIGURED -> {
            BetaPill(
                text = "NOT SET",
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HealthVerdict.IDLE -> {
            BetaPill(
                text = "READY",
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Material 3 Expressive curved branch connector (╰──) that elegantly links
 * a child/mirror provider node to its parent hierarchy.
 * Formed with continuous quadratic curve and rounded stroke terminals.
 */
@Composable
private fun ProviderGroupCard(
    items: List<ProviderPingResult>,
    pingingIds: Set<String>,
    isPingingAll: Boolean,
    onRePing: (String) -> Unit
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        items.forEachIndexed { index, pingResult ->
            val endpoint = pingResult.endpoint
            key(endpoint.id) {
                val isSinglePinging = pingingIds.contains(endpoint.id)
                val isPinging = isSinglePinging || (isPingingAll && pingResult.verdict == HealthVerdict.PENDING)
                Surface(
                    shape = getSettingsSegmentedShape(index, items.size),
                    color = containerColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ProviderRowItem(
                        pingResult = pingResult,
                        isPinging = isPinging,
                        isChild = endpoint.isChild,
                        onRePing = { onRePing(endpoint.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CurvedBranchConnector(
    modifier: Modifier = Modifier,
    strokeColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
    strokeWidth: Dp = 2.dp
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val strokePx = strokeWidth.toPx()
            val cornerRadius = 9.dp.toPx()
            val lineX = 4.dp.toPx()
            val branchY = size.height / 2
            val startY = 2.dp.toPx()
            val endX = size.width

            val path = Path().apply {
                moveTo(lineX, startY)
                lineTo(lineX, branchY - cornerRadius)
                quadraticTo(lineX, branchY, lineX + cornerRadius, branchY)
                lineTo(endX, branchY)
            }
            val strokeStyle = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            onDrawBehind {
                drawPath(
                    path = path,
                    color = strokeColor,
                    style = strokeStyle
                )
            }
        }
    )
}
