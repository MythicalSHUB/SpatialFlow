package com.codetrio.spatialflow.data.innertube

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

@Immutable
data class YtmRegion(
    val code: String, // ISO 3166-1 alpha-2, or "SYSTEM"
    val name: String
)

/**
 * Manages the YouTube Music Content Region / Geolocation (`gl`) parameter.
 * Allows users in countries where YouTube Music is restricted or catalog-blocked
 * to manually select any supported country to unlock global catalogs, charts, and streams.
 */
object YtmRegionManager {

    private const val PREFS_NAME = "AppSettings"
    const val KEY_YTM_REGION = "ytm_content_region"
    const val REGION_SYSTEM = "SYSTEM"

    // Curated high-popularity music regions
    val POPULAR_REGIONS = listOf(
        YtmRegion("US", "United States"),
        YtmRegion("GB", "United Kingdom"),
        YtmRegion("JP", "Japan"),
        YtmRegion("DE", "Germany"),
        YtmRegion("IN", "India"),
        YtmRegion("CA", "Canada"),
        YtmRegion("FR", "France"),
        YtmRegion("AU", "Australia"),
        YtmRegion("KR", "South Korea"),
        YtmRegion("BR", "Brazil"),
        YtmRegion("IT", "Italy"),
        YtmRegion("ES", "Spain"),
        YtmRegion("NL", "Netherlands"),
        YtmRegion("SE", "Sweden"),
        YtmRegion("MX", "Mexico"),
        YtmRegion("PL", "Poland"),
        YtmRegion("ID", "Indonesia"),
        YtmRegion("TR", "Turkey"),
        YtmRegion("NO", "Norway"),
        YtmRegion("FI", "Finland"),
        YtmRegion("DK", "Denmark"),
        YtmRegion("NZ", "New Zealand"),
        YtmRegion("SG", "Singapore"),
        YtmRegion("ZA", "South Africa"),
        YtmRegion("AR", "Argentina")
    )

    private val _currentRegionFlow = MutableStateFlow(REGION_SYSTEM)
    val currentRegionFlow: StateFlow<String> = _currentRegionFlow.asStateFlow()

    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _currentRegionFlow.value = prefs.getString(KEY_YTM_REGION, REGION_SYSTEM) ?: REGION_SYSTEM
        isInitialized = true
    }

    /**
     * Resolves the active 2-letter ISO country code to pass as the `gl` parameter in InnerTube requests.
     */
    fun getRegionCode(context: Context? = null): String {
        val selected = context?.let { ctx ->
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_YTM_REGION, REGION_SYSTEM)
        } ?: _currentRegionFlow.value

        return if (!selected.isNullOrBlank() && selected != REGION_SYSTEM) {
            selected.uppercase(Locale.ROOT)
        } else {
            Locale.getDefault().country.takeIf { it.isNotBlank() } ?: "US"
        }
    }

    /**
     * Resolves the user-facing display label for the currently selected region.
     */
    @Suppress("DEPRECATION")
    fun getRegionDisplayName(context: Context): String {
        val selected = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_YTM_REGION, REGION_SYSTEM) ?: REGION_SYSTEM

        if (selected == REGION_SYSTEM) {
            val systemCountry = Locale.getDefault().country.ifEmpty { "US" }
            val systemLocale = Locale("", systemCountry)
            return "System Default (${systemCountry.uppercase(Locale.ROOT)} - ${systemLocale.displayCountry})"
        }

        val match = POPULAR_REGIONS.find { it.code.equals(selected, ignoreCase = true) }
        return if (match != null) {
            "${match.name} (${match.code})"
        } else {
            val loc = Locale("", selected)
            "${loc.displayCountry.ifBlank { selected }} (${selected.uppercase(Locale.ROOT)})"
        }
    }

    /**
     * Sets the active region and invalidates all InnerTube client caches so new requests
     * immediately pick up the updated geolocation parameters.
     */
    fun setRegion(context: Context, regionCode: String) {
        val clean = regionCode.trim().uppercase(Locale.ROOT)
        val target = if (clean.isBlank()) REGION_SYSTEM else clean
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_YTM_REGION, target) }
        _currentRegionFlow.value = target

        // Sync InnerTubeX locale and invalidate visitor session
        InnerTubeBase.onRegionChanged(
            regionCode = getRegionCode(context),
            isOverride = target != REGION_SYSTEM,
        )
    }

    fun countryCodeToEmoji(countryCode: String): String {
        val code = countryCode.trim().uppercase(Locale.ROOT)
        if (code.length != 2) return "🌐"
        val firstChar = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
        val secondChar = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
    }
}

