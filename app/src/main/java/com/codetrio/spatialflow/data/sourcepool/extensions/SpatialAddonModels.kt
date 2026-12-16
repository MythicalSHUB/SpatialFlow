package com.codetrio.spatialflow.data.sourcepool.extensions

import org.json.JSONObject

/**
 * Metadata and configuration for an installed SpatialFlow lossless extension addon.
 */
data class SpatialAddonDescriptor(
    val id: String,
    val name: String,
    val version: String,
    val baseUrl: String,
    val isEnabled: Boolean = true,
    val preferredQuality: String? = null,
    val availableQualities: List<String> = emptyList(),
    val supportsDolbyAtmos: Boolean = false,
    val supportsHiRes: Boolean = false,
    val allowDownloads: Boolean = true,
    val pingLatencyMs: Long = -1L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("version", version)
        put("baseUrl", baseUrl)
        put("isEnabled", isEnabled)
        put("preferredQuality", preferredQuality ?: "")
        put("availableQualities", org.json.JSONArray(availableQualities))
        put("supportsDolbyAtmos", supportsDolbyAtmos)
        put("supportsHiRes", supportsHiRes)
        put("allowDownloads", allowDownloads)
        put("pingLatencyMs", pingLatencyMs)
    }

    companion object {
        fun fromJson(json: JSONObject): SpatialAddonDescriptor {
            val qualities = mutableListOf<String>()
            val array = json.optJSONArray("availableQualities")
            if (array != null) {
                for (i in 0 until array.length()) {
                    qualities.add(array.optString(i))
                }
            }
            return SpatialAddonDescriptor(
                id = json.optString("id"),
                name = json.optString("name", "Lossless Addon"),
                version = json.optString("version", "1.0"),
                baseUrl = json.optString("baseUrl"),
                isEnabled = json.optBoolean("isEnabled", true),
                preferredQuality = json.optString("preferredQuality").takeIf { it.isNotBlank() },
                availableQualities = qualities,
                supportsDolbyAtmos = json.optBoolean("supportsDolbyAtmos", false),
                supportsHiRes = json.optBoolean("supportsHiRes", false),
                allowDownloads = json.optBoolean("allowDownloads", true),
                pingLatencyMs = json.optLong("pingLatencyMs", -1L)
            )
        }
    }
}

/**
 * Matched track record returned by an extension's search endpoint.
 */
data class SpatialAddonTrackMatch(
    val trackId: String,
    val title: String,
    val artist: String,
    val durationSeconds: Int,
    val directStreamUrl: String? = null,
    val formatTag: String = "FLAC",
    val bitDepth: Int = 16,
    val sampleRateHz: Int = 44100
)

/**
 * High-fidelity playable stream descriptor resolved from an extension.
 */
data class SpatialAddonStreamResult(
    val streamUrl: String,
    val formatTag: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val isAtmos: Boolean,
    val isDash: Boolean,
    val isHls: Boolean,
    val customHeaders: Map<String, String> = emptyMap()
)

