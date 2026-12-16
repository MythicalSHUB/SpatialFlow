@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.Context
import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codetrio.spatialflow.ui.components.LiquidGlassActionButton
import com.codetrio.spatialflow.ui.components.LiquidGlassActionPill
import com.codetrio.spatialflow.ui.components.LiquidGlassPillIconButton
import com.codetrio.spatialflow.ui.components.LiquidGlassPrefs
import com.codetrio.spatialflow.ui.components.LiquidGlassPreset
import com.codetrio.spatialflow.ui.components.LiquidGlassSettings
import com.codetrio.spatialflow.ui.components.LiquidGlassShaderStyle
import com.codetrio.spatialflow.ui.components.rememberLiquidGlassSettings
import com.codetrio.spatialflow.ui.components.rememberThrottledBackdrop
import com.codetrio.spatialflow.ui.components.throttledLayerBackdrop
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LiquidGlassSettingsScreen(
    navController: NavController
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val settings = rememberLiquidGlassSettings()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun update(transform: (LiquidGlassSettings) -> LiquidGlassSettings) {
        LiquidGlassPrefs.write(prefs, transform(settings))
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Liquid Glass") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { LiquidGlassPrefs.write(prefs, LiquidGlassSettings()) }, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset defaults")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "preview", contentType = "preview") {
                LiquidGlassNativePreview()
            }

            item(key = "presets_engine", contentType = "connected_groups") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val presets = remember {
                        listOf(
                            LiquidGlassPreset.SPATIAL_DEFAULT to "Classic",
                            LiquidGlassPreset.IOS27_CRYSTAL to "iOS 27",
                            LiquidGlassPreset.FROSTED_VELVET to "Frosted",
                            LiquidGlassPreset.PERFORMANCE to "0.5x Fast"
                        )
                    }
                    val activePresetIndex = presets.indexOfFirst { (preset, _) ->
                        settings == LiquidGlassPrefs.settingsForPreset(preset)
                    }
                    ConnectedToggleRow(
                        items = presets,
                        selectedIndex = activePresetIndex,
                        labelFor = { it.second },
                        onSelect = { idx ->
                            LiquidGlassPrefs.write(prefs, LiquidGlassPrefs.settingsForPreset(presets[idx].first))
                        }
                    )

                    Text(
                        text = "Shader Engine",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ConnectedToggleRow(
                        items = LiquidGlassShaderStyle.entries,
                        selectedIndex = LiquidGlassShaderStyle.entries.indexOf(settings.shaderStyle),
                        labelFor = { it.label },
                        onSelect = { idx -> update { it.copy(shaderStyle = LiquidGlassShaderStyle.entries[idx]) } }
                    )
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Text(
                            text = "AGSL shaders require Android 13 (API 33+). Using RenderEffect blur fallback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "optics", contentType = "optics_card") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Optics & Refraction",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsGroupCard(buildList {
                        add {
                            NativeSliderItem(
                                title = "Blur Radius",
                                valueText = "${formatFloat(settings.blurRadiusDp, 1)} dp",
                                value = settings.blurRadiusDp,
                                valueRange = 0f..24f,
                                onValueChange = { v -> update { it.copy(blurRadiusDp = v) } }
                            )
                        }
                        if (settings.shaderStyle == LiquidGlassShaderStyle.CLASSIC_LENS) {
                            add {
                                NativeSliderItem(
                                    title = "Refraction Height",
                                    valueText = "${formatFloat(settings.refractionHeightDp, 1)} dp",
                                    value = settings.refractionHeightDp,
                                    valueRange = 0f..28f,
                                    onValueChange = { v -> update { it.copy(refractionHeightDp = v) } }
                                )
                            }
                            add {
                                NativeSliderItem(
                                    title = "Refraction Amount",
                                    valueText = "${formatFloat(settings.refractionAmountDp, 1)} dp",
                                    value = settings.refractionAmountDp,
                                    valueRange = 0f..40f,
                                    onValueChange = { v -> update { it.copy(refractionAmountDp = v) } }
                                )
                            }
                            add {
                                NativeGlassSwitchItem(
                                    title = "Depth Effect",
                                    subtitle = "Edge depth shading along curved glass",
                                    checked = settings.depthEffect,
                                    onCheckedChange = { c -> update { it.copy(depthEffect = c) } }
                                )
                            }
                            add {
                                NativeGlassSwitchItem(
                                    title = "Chromatic Aberration",
                                    subtitle = "RGB prism dispersion at glass edges",
                                    checked = settings.chromaticAberration,
                                    onCheckedChange = { c -> update { it.copy(chromaticAberration = c) } }
                                )
                            }
                            if (settings.chromaticAberration) {
                                add {
                                    NativeSliderItem(
                                        title = "Dispersion",
                                        valueText = formatFloat(settings.dispersion, 2),
                                        value = settings.dispersion,
                                        valueRange = 0f..1f,
                                        onValueChange = { v -> update { it.copy(dispersion = v) } }
                                    )
                                }
                            }
                        } else {
                            add {
                                NativeGlassSwitchItem(
                                    title = "Material Face",
                                    subtitle = "Size-adaptive CoreAnimation tone mapping",
                                    checked = settings.ios27MaterialFace,
                                    onCheckedChange = { c -> update { it.copy(ios27MaterialFace = c) } }
                                )
                            }
                            add {
                                NativeSliderItem(
                                    title = "Thickness",
                                    valueText = "${formatFloat(settings.ios27Thickness, 1)} dp",
                                    value = settings.ios27Thickness,
                                    valueRange = 8f..48f,
                                    onValueChange = { v -> update { it.copy(ios27Thickness = v) } }
                                )
                            }
                            add {
                                NativeSliderItem(
                                    title = "Frost Radius",
                                    valueText = "${formatFloat(settings.ios27FrostRadius, 1)} dp",
                                    value = settings.ios27FrostRadius,
                                    valueRange = 0f..20f,
                                    onValueChange = { v -> update { it.copy(ios27FrostRadius = v) } }
                                )
                            }
                            add {
                                NativeSliderItem(
                                    title = "Frost Opacity",
                                    valueText = "${(settings.ios27FrostOpacity * 100).roundToInt()}%",
                                    value = settings.ios27FrostOpacity,
                                    valueRange = 0f..1f,
                                    onValueChange = { v -> update { it.copy(ios27FrostOpacity = v) } }
                                )
                            }
                        }
                    })
                }
            }

            item(key = "color_surface", contentType = "color_card") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Color & Surface",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsGroupCard(buildList {
                        if (settings.shaderStyle == LiquidGlassShaderStyle.CLASSIC_LENS) {
                            add {
                                NativeGlassSwitchItem(
                                    title = "Vibrancy Boost",
                                    subtitle = "1.5x pre-filter saturation boost",
                                    checked = settings.vibrancy,
                                    onCheckedChange = { c -> update { it.copy(vibrancy = c) } }
                                )
                            }
                        }
                        add {
                            NativeSliderItem(
                                title = "Saturation",
                                valueText = "${formatFloat(settings.saturation, 2)}x",
                                value = settings.saturation,
                                valueRange = 0.5f..2.5f,
                                onValueChange = { v -> update { it.copy(saturation = v) } }
                            )
                        }
                        add {
                            NativeSliderItem(
                                title = "Surface Tint Opacity",
                                valueText = "${(settings.surfaceOpacity * 100).roundToInt()}%",
                                value = settings.surfaceOpacity,
                                valueRange = 0f..0.9f,
                                onValueChange = { v -> update { it.copy(surfaceOpacity = v) } }
                            )
                        }
                        add {
                            NativeSliderItem(
                                title = "Border Opacity",
                                valueText = "${(settings.borderOpacity * 100).roundToInt()}%",
                                value = settings.borderOpacity,
                                valueRange = 0f..1f,
                                onValueChange = { v -> update { it.copy(borderOpacity = v) } }
                            )
                        }
                    })
                }
            }

            item(key = "performance", contentType = "perf_card") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Performance",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsGroupCard(
                        items = listOf(
                            {
                                NativeSliderItem(
                                    title = "Backdrop Scale",
                                    valueText = "${(settings.backdropScale * 100).roundToInt()}%",
                                    value = settings.backdropScale,
                                    valueRange = 0.5f..1f,
                                    onValueChange = { v -> update { it.copy(backdropScale = v) } }
                                )
                            },
                            {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Source Throttle", style = MaterialTheme.typography.bodyLarge)
                                    Spacer(Modifier.height(10.dp))
                                    val intervals = remember { listOf(0L to "0 ms", 33L to "33 ms", 100L to "100 ms") }
                                    ConnectedToggleRow(
                                        items = intervals,
                                        selectedIndex = intervals.indexOfFirst { it.first == settings.throttleIntervalMs }.coerceAtLeast(0),
                                        labelFor = { it.second },
                                        onSelect = { idx -> update { it.copy(throttleIntervalMs = intervals[idx].first) } }
                                    )
                                }
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassNativePreview() {
    val previewBackdrop = rememberThrottledBackdrop(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        minIntervalMillis = 0L
    )
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val primary = MaterialTheme.colorScheme.primary
            val tertiary = MaterialTheme.colorScheme.tertiary
            val secondary = MaterialTheme.colorScheme.secondary
            val previewBrush = remember(primary, tertiary, secondary) {
                Brush.linearGradient(
                    colors = listOf(primary, tertiary, secondary)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .throttledLayerBackdrop(previewBackdrop)
                    .background(previewBrush)
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SPATIALFLOW",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Live Liquid Glass surface preview",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassActionPill(backdrop = previewBackdrop) {
                    LiquidGlassPillIconButton(
                        onClick = {},
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null
                    )
                    Text(
                        text = "Live Pill",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }

                LiquidGlassActionButton(
                    onClick = {},
                    icon = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    backdrop = previewBackdrop
                )
            }
        }
    }
}

@Composable
private fun NativeSliderItem(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}

@Composable
private fun NativeGlassSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { onCheckedChange(!checked) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    )
}

private fun formatFloat(value: Float, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)
