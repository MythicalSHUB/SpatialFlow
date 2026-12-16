@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings.sourcepool

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import androidx.compose.ui.res.painterResource
import com.codetrio.spatialflow.data.sourcepool.HealthVerdict
import com.codetrio.spatialflow.data.sourcepool.SourcePoolClient
import com.codetrio.spatialflow.data.sourcepool.SourcePoolSummary
import com.codetrio.spatialflow.ui.components.SegmentedGroup
import com.codetrio.spatialflow.ui.components.SegmentedRow
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexDisplay
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexUI

@Composable
fun SourcePoolStatusScreen(
    navController: NavController,
    viewModel: SourcePoolViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isQuotaExceeded by viewModel.isQuotaExceeded.collectAsStateWithLifecycle()
    val isRefreshing = (uiState as? SourcePoolUiState.Success)?.isRefreshing == true

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_archivetune),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "Source Pool",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = GoogleSansFlexTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp
                            )
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier.size(52.dp),
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                },
                actions = {
                    val rotationAngleState: State<Float>? = if (isRefreshing) {
                        val rotateTransition = rememberInfiniteTransition(label = "rotate_refresh")
                        rotateTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(900, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "spin"
                        )
                    } else {
                        null
                    }

                    IconButton(
                        onClick = { viewModel.refresh() },
                        enabled = !isRefreshing,
                        modifier = Modifier.size(52.dp),
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh source pool status",
                            modifier = Modifier
                                .size(26.dp)
                                .graphicsLayer {
                                    rotationZ = rotationAngleState?.value ?: 0f
                                }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.surface
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = uiState,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(400, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) +
                     slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) { it / 10 })
                    .togetherWith(
                        fadeOut(animationSpec = tween(220, easing = FastOutLinearInEasing)) +
                        slideOutVertically(animationSpec = spring(stiffness = Spring.StiffnessMedium)) { -it / 16 }
                    )
                },
                label = "source_pool_state_transition",
                modifier = Modifier.fillMaxSize()
            ) { targetState ->
                when (targetState) {
                    is SourcePoolUiState.Loading -> {
                        SourcePoolSkeletonDashboard()
                    }

                    is SourcePoolUiState.Error -> {
                        val fallbackSummary = SourcePoolSummary(
                            totalEntries = 0,
                            totalAlive = 0,
                            totalPremium = 0,
                            totalDead = 0,
                            totalPending = 0,
                            averageUptimePct = null,
                            overallHealth = HealthVerdict.DEGRADED,
                            lastGeneratedAt = null
                        )
                        CompactDashboardContent(
                            state = SourcePoolUiState.Success(
                                summary = fallbackSummary,
                                categories = emptyList(),
                                isKeyConfigured = false,
                                isRefreshing = false,
                                errorMessage = targetState.message
                            ),
                            isRefreshing = isRefreshing,
                            isQuotaExceeded = isQuotaExceeded,
                            onRetry = { viewModel.refresh() }
                        )
                    }

                    is SourcePoolUiState.Success -> {
                        CompactDashboardContent(
                            state = targetState,
                            isRefreshing = isRefreshing,
                            isQuotaExceeded = isQuotaExceeded,
                            onRetry = { viewModel.refresh() }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isRefreshing,
                enter = fadeIn() + expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut() + shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearWavyProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }
    }
}

@Composable
private fun QuotaExceededBanner(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Daily Lossless Quota Exceeded",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = GoogleSansFlexTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Daily limit reached • Refills tomorrow. Standard high quality streaming continues seamlessly.",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = GoogleSansFlexBody,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GatewayErrorBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Gateway Rate Limited",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = GoogleSansFlexTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (message.contains("429")) {
                        "Cloudflare free daily limit hit (Error 1027). Reconnecting via upstream fallback."
                    } else {
                        message
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = GoogleSansFlexBody,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FilledTonalButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                shapes = ExpressiveButtonTokens.shapes()
            ) {
                Text(
                    text = "Retry",
                    fontFamily = GoogleSansFlexUI,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun CompactDashboardContent(
    state: SourcePoolUiState.Success,
    isRefreshing: Boolean,
    isQuotaExceeded: Boolean,
    onRetry: () -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (state.errorMessage != null) {
            item(key = "gateway_error_banner", contentType = "error_banner") {
                Box(modifier = Modifier.animateItem()) {
                    GatewayErrorBanner(
                        message = state.errorMessage,
                        onRetry = onRetry,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            }
        }

        if (isQuotaExceeded) {
            item(key = "quota_exceeded_banner", contentType = "quota_banner") {
                Box(modifier = Modifier.animateItem()) {
                    QuotaExceededBanner(
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            }
        }

        item(key = "compact_hero", contentType = "hero_banner") {
            Box(modifier = Modifier.animateItem()) {
                CompactHeroBanner(
                    summary = state.summary,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            }
        }

        item(key = "group_mode", contentType = "mode_group") {
            Box(modifier = Modifier.animateItem()) {
                SegmentedGroup(title = "Mode & Access") {
                item {
                    SegmentedRow(
                        minHeight = 72.dp,
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF2E7D32).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    tint = Color(0xFF2E7D32),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        },
                        title = {
                            Text(
                                text = "Community Gateway",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = GoogleSansFlexTitle,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 17.sp
                                )
                            )
                        },
                        subtitle = {
                            Text(
                                text = "Cloudflare Edge Gateway • Active",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = GoogleSansFlexBody,
                                    fontSize = 14.sp
                                )
                            )
                        },
                        trailingContent = {
                            TonalPill(
                                text = "Active",
                                color = Color(0xFF2E7D32),
                                icon = Icons.Rounded.CheckCircle
                            )
                        }
                    )
                }
            }
        }
    }

        if (state.categories.isNotEmpty()) {
            item(key = "group_services_compact", contentType = "services_group") {
                Box(modifier = Modifier.animateItem()) {
                    SegmentedGroup(title = "Services") {
                    state.categories.forEach { category ->
                        val s = category.service.lowercase()
                        val (serviceColor, serviceDrawable) = when {
                            s.contains("qobuz") -> Pair(Color(0xFF0288D1), R.drawable.ic_qobuz)
                            s.contains("tidal") -> Pair(Color(0xFF00ACC1), R.drawable.ic_tidal)
                            s.contains("apple") -> Pair(Color(0xFFE53935), R.drawable.ic_apple_music)
                            s.contains("deezer") -> Pair(Color(0xFF8E24AA), R.drawable.ic_deezer)
                            s.contains("spotify") -> Pair(Color(0xFF1DB954), R.drawable.ic_spotify_logo)
                            s.contains("youtube") || s.contains("ytm") -> Pair(Color(0xFFFF0000), R.drawable.ic_youtube_music)
                            else -> Pair(MaterialTheme.colorScheme.primary, R.drawable.ic_archivetune)
                        }

                        val (healthColor, healthIcon) = when {
                            category.isOperational -> Pair(Color(0xFF2E7D32), Icons.Rounded.CheckCircle)
                            category.isDown -> Pair(MaterialTheme.colorScheme.error, Icons.Rounded.ErrorOutline)
                            else -> Pair(MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.Sensors)
                        }

                        item {
                            SegmentedRow(
                                minHeight = 68.dp,
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(serviceColor.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = serviceDrawable),
                                            contentDescription = null,
                                            tint = serviceColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                },
                                title = {
                                    Text(
                                        text = category.label.ifBlank {
                                            "${category.service.uppercase()} ${category.kind.uppercase()}"
                                        },
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = GoogleSansFlexTitle,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp
                                        )
                                    )
                                },
                                subtitle = {
                                    val details = buildString {
                                        append("${category.alive}/${category.total} Online")
                                        if (category.premium > 0) {
                                            append(" • ${category.premium} Premium")
                                        }
                                        category.uptimePct?.let {
                                            append(" • %.0f%% Uptime".format(it))
                                        }
                                    }
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = GoogleSansFlexBody,
                                            fontSize = 13.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                trailingContent = {
                                    TonalPill(
                                        text = category.health.uppercase(),
                                        color = healthColor,
                                        icon = healthIcon
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun rememberSkeletonAlpha(): State<Float> {
    val transition = rememberInfiniteTransition(label = "source_pool_skeleton")
    return transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.70f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )
}

private fun Modifier.skeletonPulse(baseColor: Color, alphaState: State<Float>): Modifier =
    drawBehind {
        drawRect(color = baseColor, alpha = alphaState.value)
    }

@Composable
private fun SourcePoolSkeletonDashboard(
    modifier: Modifier = Modifier
) {
    val skeletonBaseColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val skeletonAlphaState = rememberSkeletonAlpha()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        userScrollEnabled = false
    ) {
        // Skeleton Hero Card
        item(key = "skeleton_hero", contentType = "skeleton_hero") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 120.dp, height = 22.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(width = 80.dp, height = 12.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 90.dp, height = 28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                            )
                        }
                    }
                }
            }
        }

        // Skeleton Mode & Access Group
        item(key = "skeleton_mode", contentType = "skeleton_mode") {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 110.dp, height = 14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 140.dp, height = 18.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 180.dp, height = 12.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 64.dp, height = 26.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                        )
                    }
                }
            }
        }

        // Skeleton Services Group
        item(key = "skeleton_services", contentType = "skeleton_services") {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 80.dp, height = 14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    Column {
                        repeat(4) { index ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = (90 + (index * 20)).dp, height = 16.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(width = (130 + (index * 15)).dp, height = 12.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = 68.dp, height = 24.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .skeletonPulse(skeletonBaseColor, skeletonAlphaState)
                                )
                            }
                            if (index < 3) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 70.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactHeroBanner(
    summary: SourcePoolSummary,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier
) {
    val (statusText, statusColor, statusIcon) = when (summary.overallHealth) {
        HealthVerdict.OPERATIONAL -> Triple("Operational", Color(0xFF2E7D32), Icons.Rounded.CheckCircle)
        HealthVerdict.DEGRADED -> Triple("Degraded", Color(0xFFE65100), Icons.Rounded.WarningAmber)
        HealthVerdict.DOWN -> Triple("Outage", MaterialTheme.colorScheme.error, Icons.Rounded.ErrorOutline)
        HealthVerdict.UNKNOWN -> Triple("Checking…", MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.Refresh)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    AnimatedContent(
                        targetState = if (isRefreshing) "Refreshing…" else statusText,
                        transitionSpec = {
                            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 })
                                .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) + slideOutVertically(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 2 })
                        },
                        label = "status_text_transition"
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = GoogleSansFlexTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                AnimatedContent(
                    targetState = "${summary.totalAlive}/${summary.totalEntries} Sources",
                    transitionSpec = {
                        fadeIn(spring(stiffness = Spring.StiffnessMediumLow))
                            .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMediumLow)))
                    },
                    label = "sources_count_pill"
                ) { countText ->
                    TonalPill(
                        text = countText,
                        color = statusColor,
                        icon = Icons.Rounded.Sensors
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatChip(
                    label = "ONLINE",
                    value = "${summary.totalAlive}",
                    icon = Icons.Rounded.Sensors,
                    color = Color(0xFF2E7D32),
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "PREMIUM",
                    value = "${summary.totalPremium}",
                    icon = Icons.Rounded.Star,
                    color = Color(0xFF8E24AA),
                    modifier = Modifier.weight(1f)
                )
                StatChip(
                    label = "UPTIME",
                    value = summary.averageUptimePct?.let { "%.0f%%".format(it) } ?: "—",
                    icon = Icons.Rounded.Speed,
                    color = Color(0xFF0288D1),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(20.dp)
            )
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    (slideInVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn())
                        .togetherWith(slideOutVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { -it } + fadeOut())
                },
                label = "stat_value_ticker"
            ) { targetVal ->
                Text(
                    text = targetVal,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = GoogleSansFlexDisplay,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                        fontSize = 22.sp
                    ),
                    color = color
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = GoogleSansFlexLabel,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TonalPill(
    text: String,
    color: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.12f),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = GoogleSansFlexUI,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                ),
                color = color
            )
        }
    }
}
