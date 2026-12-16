package com.codetrio.spatialflow.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.shashwat.liquidass.effects.Ios27GlassLook

enum class LiquidGlassShaderStyle(val key: String, val label: String) {
    CLASSIC_LENS("classic", "Classic Optical Lens"),
    IOS27_GLASS("ios27", "iOS 27 Liquid Glass");

    companion object {
        fun fromKey(key: String?): LiquidGlassShaderStyle =
            entries.firstOrNull { it.key == key } ?: CLASSIC_LENS
    }
}

enum class LiquidGlassPreset(val id: String, val title: String, val subtitle: String) {
    SPATIAL_DEFAULT("spatial_default", "SpatialFlow Classic", "Original vibrancy, 1.65x saturation & 100% crispness"),
    IOS27_CRYSTAL("ios27_crystal", "iOS 27 Crystal", "Paraxial prism, meniscus edge & rim light"),
    FROSTED_VELVET("frosted_velvet", "Frosted Velvet", "Softer blur & subtle dispersion"),
    PERFORMANCE("performance", "Performance 0.5x", "50% backdrop scale & 30 FPS cap")
}

@Immutable
data class LiquidGlassSettings(
    val shaderStyle: LiquidGlassShaderStyle = LiquidGlassShaderStyle.CLASSIC_LENS,
    val vibrancy: Boolean = true,
    val blurRadiusDp: Float = 4.0f,
    val refractionHeightDp: Float = 14.0f,
    val refractionAmountDp: Float = 24.0f,
    val depthEffect: Boolean = true,
    val chromaticAberration: Boolean = true,
    val dispersion: Float = 1.0f,
    val saturation: Float = 1.65f,
    val contrast: Float = 1.15f,
    val brightness: Float = 0.04f,
    val surfaceOpacity: Float = 0.50f,
    val borderOpacity: Float = 0.38f,
    // iOS 27 Glass parameters
    val ios27MaterialFace: Boolean = true,
    val ios27Thickness: Float = 32f,
    val ios27RefractiveIndex: Float = 1.24f,
    val ios27RimLight: Float = 1.15f,
    val ios27RimShade: Float = 1.0f,
    val ios27BodyShade: Float = 0.55f,
    val ios27FrostRadius: Float = 8f,
    val ios27FrostOpacity: Float = 0.65f,
    val ios27EdgeAbsorption: Float = 0.035f,
    // Performance engine parameters (downscaled backdrop cuts GPU fill-rate by ~75% with identical blur look)
    val backdropScale: Float = 0.5f,
    val throttleIntervalMs: Long = 33L,
    val fpsLimit: Float = 60f
) {
    fun toIos27Look(isDark: Boolean): Ios27GlassLook = Ios27GlassLook(
        materialFace = ios27MaterialFace,
        saturation = saturation,
        thickness = ios27Thickness,
        refractiveIndex = ios27RefractiveIndex,
        lightFromTop = !isDark,
        rimLight = ios27RimLight,
        rimShade = ios27RimShade,
        rimShadeEnds = if (isDark) 0f else 0.3f,
        bodyShade = if (isDark) ios27BodyShade else 0f,
        frostRadius = ios27FrostRadius,
        frostOpacity = if (isDark) ios27FrostOpacity else (ios27FrostOpacity * 0.77f).coerceIn(0f, 1f),
        frostClamp = if (isDark) -0.45f else 0.4f,
        blurWeight = if (isDark) 2.5f else 0.8f,
        edgeAbsorption = ios27EdgeAbsorption
    )
}

object LiquidGlassPrefs {
    private const val PREFIX = "lg_"
    const val KEY_SHADER_STYLE = "lg_shader_style"
    const val KEY_VIBRANCY = "lg_vibrancy"
    const val KEY_BLUR_RADIUS_DP = "lg_blur_radius_dp"
    const val KEY_REFRACTION_HEIGHT_DP = "lg_refraction_height_dp"
    const val KEY_REFRACTION_AMOUNT_DP = "lg_refraction_amount_dp"
    const val KEY_DEPTH_EFFECT = "lg_depth_effect"
    const val KEY_CHROMATIC_ABERRATION = "lg_chromatic_aberration"
    const val KEY_DISPERSION = "lg_dispersion"
    const val KEY_SATURATION = "lg_saturation"
    const val KEY_CONTRAST = "lg_contrast"
    const val KEY_BRIGHTNESS = "lg_brightness"
    const val KEY_SURFACE_OPACITY = "lg_surface_opacity"
    const val KEY_BORDER_OPACITY = "lg_border_opacity"

    const val KEY_IOS27_MATERIAL_FACE = "lg_ios27_material_face"
    const val KEY_IOS27_THICKNESS = "lg_ios27_thickness"
    const val KEY_IOS27_REFRACTIVE_INDEX = "lg_ios27_refractive_index"
    const val KEY_IOS27_RIM_LIGHT = "lg_ios27_rim_light"
    const val KEY_IOS27_RIM_SHADE = "lg_ios27_rim_shade"
    const val KEY_IOS27_BODY_SHADE = "lg_ios27_body_shade"
    const val KEY_IOS27_FROST_RADIUS = "lg_ios27_frost_radius"
    const val KEY_IOS27_FROST_OPACITY = "lg_ios27_frost_opacity"
    const val KEY_IOS27_EDGE_ABSORPTION = "lg_ios27_edge_absorption"

    const val KEY_BACKDROP_SCALE = "lg_backdrop_scale"
    const val KEY_THROTTLE_MS = "lg_throttle_ms"
    const val KEY_FPS_LIMIT = "lg_fps_limit"

    fun isLiquidGlassKey(key: String?): Boolean = key != null && key.startsWith(PREFIX)

    fun read(prefs: SharedPreferences): LiquidGlassSettings {
        val d = LiquidGlassSettings()
        return LiquidGlassSettings(
            shaderStyle = LiquidGlassShaderStyle.fromKey(prefs.getString(KEY_SHADER_STYLE, d.shaderStyle.key)),
            vibrancy = prefs.getBoolean(KEY_VIBRANCY, d.vibrancy),
            blurRadiusDp = prefs.getFloat(KEY_BLUR_RADIUS_DP, d.blurRadiusDp).coerceIn(0f, 24f),
            refractionHeightDp = prefs.getFloat(KEY_REFRACTION_HEIGHT_DP, d.refractionHeightDp).coerceIn(0f, 28f),
            refractionAmountDp = prefs.getFloat(KEY_REFRACTION_AMOUNT_DP, d.refractionAmountDp).coerceIn(0f, 40f),
            depthEffect = prefs.getBoolean(KEY_DEPTH_EFFECT, d.depthEffect),
            chromaticAberration = prefs.getBoolean(KEY_CHROMATIC_ABERRATION, d.chromaticAberration),
            dispersion = prefs.getFloat(KEY_DISPERSION, d.dispersion).coerceIn(0f, 1f),
            saturation = prefs.getFloat(KEY_SATURATION, d.saturation).coerceIn(0.5f, 2.5f),
            contrast = prefs.getFloat(KEY_CONTRAST, d.contrast).coerceIn(0.8f, 1.6f),
            brightness = prefs.getFloat(KEY_BRIGHTNESS, d.brightness).coerceIn(-0.2f, 0.2f),
            surfaceOpacity = prefs.getFloat(KEY_SURFACE_OPACITY, d.surfaceOpacity).coerceIn(0f, 0.9f),
            borderOpacity = prefs.getFloat(KEY_BORDER_OPACITY, d.borderOpacity).coerceIn(0f, 1f),
            ios27MaterialFace = prefs.getBoolean(KEY_IOS27_MATERIAL_FACE, d.ios27MaterialFace),
            ios27Thickness = prefs.getFloat(KEY_IOS27_THICKNESS, d.ios27Thickness).coerceIn(8f, 48f),
            ios27RefractiveIndex = prefs.getFloat(KEY_IOS27_REFRACTIVE_INDEX, d.ios27RefractiveIndex).coerceIn(1f, 1.5f),
            ios27RimLight = prefs.getFloat(KEY_IOS27_RIM_LIGHT, d.ios27RimLight).coerceIn(0f, 2f),
            ios27RimShade = prefs.getFloat(KEY_IOS27_RIM_SHADE, d.ios27RimShade).coerceIn(0f, 2f),
            ios27BodyShade = prefs.getFloat(KEY_IOS27_BODY_SHADE, d.ios27BodyShade).coerceIn(0f, 1f),
            ios27FrostRadius = prefs.getFloat(KEY_IOS27_FROST_RADIUS, d.ios27FrostRadius).coerceIn(0f, 20f),
            ios27FrostOpacity = prefs.getFloat(KEY_IOS27_FROST_OPACITY, d.ios27FrostOpacity).coerceIn(0f, 1f),
            ios27EdgeAbsorption = prefs.getFloat(KEY_IOS27_EDGE_ABSORPTION, d.ios27EdgeAbsorption).coerceIn(0f, 0.1f),
            backdropScale = prefs.getFloat(KEY_BACKDROP_SCALE, d.backdropScale).coerceIn(0.35f, 1f),
            throttleIntervalMs = prefs.getLong(KEY_THROTTLE_MS, d.throttleIntervalMs).coerceIn(0L, 250L),
            fpsLimit = prefs.getFloat(KEY_FPS_LIMIT, d.fpsLimit).coerceIn(0f, 60f)
        )
    }

    fun write(prefs: SharedPreferences, settings: LiquidGlassSettings) {
        prefs.edit {
            putString(KEY_SHADER_STYLE, settings.shaderStyle.key)
            putBoolean(KEY_VIBRANCY, settings.vibrancy)
            putFloat(KEY_BLUR_RADIUS_DP, settings.blurRadiusDp)
            putFloat(KEY_REFRACTION_HEIGHT_DP, settings.refractionHeightDp)
            putFloat(KEY_REFRACTION_AMOUNT_DP, settings.refractionAmountDp)
            putBoolean(KEY_DEPTH_EFFECT, settings.depthEffect)
            putBoolean(KEY_CHROMATIC_ABERRATION, settings.chromaticAberration)
            putFloat(KEY_DISPERSION, settings.dispersion)
            putFloat(KEY_SATURATION, settings.saturation)
            putFloat(KEY_CONTRAST, settings.contrast)
            putFloat(KEY_BRIGHTNESS, settings.brightness)
            putFloat(KEY_SURFACE_OPACITY, settings.surfaceOpacity)
            putFloat(KEY_BORDER_OPACITY, settings.borderOpacity)
            putBoolean(KEY_IOS27_MATERIAL_FACE, settings.ios27MaterialFace)
            putFloat(KEY_IOS27_THICKNESS, settings.ios27Thickness)
            putFloat(KEY_IOS27_REFRACTIVE_INDEX, settings.ios27RefractiveIndex)
            putFloat(KEY_IOS27_RIM_LIGHT, settings.ios27RimLight)
            putFloat(KEY_IOS27_RIM_SHADE, settings.ios27RimShade)
            putFloat(KEY_IOS27_BODY_SHADE, settings.ios27BodyShade)
            putFloat(KEY_IOS27_FROST_RADIUS, settings.ios27FrostRadius)
            putFloat(KEY_IOS27_FROST_OPACITY, settings.ios27FrostOpacity)
            putFloat(KEY_IOS27_EDGE_ABSORPTION, settings.ios27EdgeAbsorption)
            putFloat(KEY_BACKDROP_SCALE, settings.backdropScale)
            putLong(KEY_THROTTLE_MS, settings.throttleIntervalMs)
            putFloat(KEY_FPS_LIMIT, settings.fpsLimit)
        }
    }

    fun settingsForPreset(preset: LiquidGlassPreset): LiquidGlassSettings = when (preset) {
        LiquidGlassPreset.SPATIAL_DEFAULT -> LiquidGlassSettings()
        LiquidGlassPreset.IOS27_CRYSTAL -> LiquidGlassSettings(
            shaderStyle = LiquidGlassShaderStyle.IOS27_GLASS,
            blurRadiusDp = 0.8f,
            saturation = 1.50f,
            surfaceOpacity = 0.14f,
            borderOpacity = 0.28f,
            ios27MaterialFace = true,
            ios27Thickness = 32f,
            ios27RefractiveIndex = 1.24f,
            ios27RimLight = 1.15f,
            ios27RimShade = 1.0f,
            ios27BodyShade = 0.55f,
            ios27FrostRadius = 8f,
            ios27FrostOpacity = 0.65f,
            ios27EdgeAbsorption = 0.035f,
            backdropScale = 0.5f,
            throttleIntervalMs = 16L,
            fpsLimit = 60f
        )
        LiquidGlassPreset.FROSTED_VELVET -> LiquidGlassSettings(
            shaderStyle = LiquidGlassShaderStyle.CLASSIC_LENS,
            vibrancy = true,
            blurRadiusDp = 12.0f,
            refractionHeightDp = 10.0f,
            refractionAmountDp = 16.0f,
            depthEffect = true,
            chromaticAberration = true,
            dispersion = 0.35f,
            saturation = 1.25f,
            contrast = 1.10f,
            brightness = 0.03f,
            surfaceOpacity = 0.62f,
            borderOpacity = 0.32f,
            backdropScale = 0.75f,
            throttleIntervalMs = 33L
        )
        LiquidGlassPreset.PERFORMANCE -> LiquidGlassSettings(
            shaderStyle = LiquidGlassShaderStyle.CLASSIC_LENS,
            vibrancy = false,
            blurRadiusDp = 4.0f,
            refractionHeightDp = 12.0f,
            refractionAmountDp = 18.0f,
            depthEffect = false,
            chromaticAberration = false,
            dispersion = 0.0f,
            saturation = 1.35f,
            contrast = 1.12f,
            brightness = 0.03f,
            surfaceOpacity = 0.52f,
            borderOpacity = 0.35f,
            backdropScale = 0.50f,
            throttleIntervalMs = 100L,
            fpsLimit = 30f
        )
    }
}

@Composable
fun rememberLiquidGlassSettings(): LiquidGlassSettings {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
    }
    val state = remember(prefs) { mutableStateOf(LiquidGlassPrefs.read(prefs)) }
    DisposableEffect(prefs) {
        state.value = LiquidGlassPrefs.read(prefs)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPrefs, key ->
            if (LiquidGlassPrefs.isLiquidGlassKey(key)) {
                state.value = LiquidGlassPrefs.read(sharedPrefs)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return state.value
}
