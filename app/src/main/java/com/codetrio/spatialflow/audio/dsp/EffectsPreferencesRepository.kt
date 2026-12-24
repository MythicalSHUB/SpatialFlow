package com.codetrio.spatialflow.audio.dsp

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists the entire [EffectsSettingsState] cleanly inside `AppSettings` using non-blocking
 * `SharedPreferences.edit { ... }` (`.apply()`), fixing the previous bug where EQ and effects
 * reset to defaults on ViewModel recreation.
 */
object EffectsPreferencesRepository {
    private const val PREFS_NAME = "AppSettings"
    private const val KEY_EFFECTS_JSON = "studio_dsp_effects_v2"

    fun load(context: Context): EffectsSettingsState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_EFFECTS_JSON, null) ?: return migrateLegacy(prefs)
        return runCatching { decodeState(JSONObject(raw)) }.getOrDefault(migrateLegacy(prefs))
    }

    fun save(context: Context, state: EffectsSettingsState) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = runCatching { encodeState(state).toString() }.getOrNull() ?: return
        prefs.edit {
            putString(KEY_EFFECTS_JSON, json)
            putBoolean("spatial_audio_enabled", state.isSpatialAudioEnabled)
        }
    }

    private fun migrateLegacy(prefs: SharedPreferences): EffectsSettingsState =
        EffectsSettingsState(
            isSpatialAudioEnabled = prefs.getBoolean("spatial_audio_enabled", false)
        )

    private fun encodeState(s: EffectsSettingsState): JSONObject = JSONObject().apply {
        put("masterEnabled", s.masterEnabled)
        put("isEqualizerEnabled", s.isEqualizerEnabled)
        put("eqMode", s.eqMode.name)
        put("eqPreampDb", s.eqPreampDb.toDouble())
        put("bands10", JSONArray(s.bands10.map { it.toDouble() }))
        put("bands20", JSONArray(s.bands20.map { it.toDouble() }))
        put("parametricBands", JSONArray().apply {
            s.parametricBands.forEach { b ->
                put(JSONObject().apply {
                    put("index", b.index)
                    put("freqHz", b.freqHz.toDouble())
                    put("gainDb", b.gainDb.toDouble())
                    put("q", b.q.toDouble())
                    put("type", b.type.name)
                    put("enabled", b.enabled)
                })
            }
        })
        put("activePresetId", s.activePresetId)
        put("customPresets", JSONArray().apply {
            s.customPresets.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("mode", p.mode.name)
                    put("preampDb", p.preampDb.toDouble())
                    put("bands10", JSONArray(p.bands10.map { it.toDouble() }))
                    put("bands20", JSONArray(p.bands20.map { it.toDouble() }))
                    put("parametricBands", JSONArray().apply {
                        p.parametricBands.forEach { b ->
                            put(JSONObject().apply {
                                put("index", b.index)
                                put("freqHz", b.freqHz.toDouble())
                                put("gainDb", b.gainDb.toDouble())
                                put("q", b.q.toDouble())
                                put("type", b.type.name)
                                put("enabled", b.enabled)
                            })
                        }
                    })
                })
            }
        })
        put("isAutoEqEnabled", s.isAutoEqEnabled)
        put("autoEqProfileId", s.autoEqProfileId ?: "")
        put("autoEqProfileName", s.autoEqProfileName)
        put("autoEqStrength", s.autoEqStrength.toDouble())
        put("autoEqPreampDb", s.autoEqPreampDb.toDouble())
        put("autoEqBands", JSONArray().apply {
            s.autoEqBands.forEach { b ->
                put(JSONObject().apply {
                    put("type", b.type.name)
                    put("freqHz", b.freqHz.toDouble())
                    put("gainDb", b.gainDb.toDouble())
                    put("q", b.q.toDouble())
                })
            }
        })
        put("isDeepBassEnabled", s.isDeepBassEnabled)
        put("deepBassLevel", s.deepBassLevel.toDouble())
        put("isWarmEnabled", s.isWarmEnabled)
        put("warmLevel", s.warmLevel.toDouble())
        put("isBrightEnabled", s.isBrightEnabled)
        put("brightLevel", s.brightLevel.toDouble())
        put("isClearAudioEnabled", s.isClearAudioEnabled)
        put("clearAudioLevel", s.clearAudioLevel.toDouble())
        put("isLoudnessEnabled", s.isLoudnessEnabled)
        put("loudnessGainDb", s.loudnessGainDb.toDouble())
        put("isSpatialAudioEnabled", s.isSpatialAudioEnabled)
        put("isCrossfeedEnabled", s.isCrossfeedEnabled)
        put("crossfeedPreset", s.crossfeedPreset.name)
        put("is8DEnabled", s.is8DEnabled)
        put("speed8D", s.speed8D.toDouble())
        put("reverb8D", s.reverb8D.toDouble())
        put("isReverbEnabled", s.isReverbEnabled)
        put("reverbPreset", s.reverbPreset)
        put("reverbIntensity", s.reverbIntensity.toDouble())
        put("isCompressorEnabled", s.isCompressorEnabled)
        put("compressorThresholdDb", s.compressorThresholdDb.toDouble())
        put("compressorRatio", s.compressorRatio.toDouble())
        put("compressorAttackMs", s.compressorAttackMs.toDouble())
        put("compressorReleaseMs", s.compressorReleaseMs.toDouble())
        put("compressorMakeupDb", s.compressorMakeupDb.toDouble())
        put("compressorKneeDb", s.compressorKneeDb.toDouble())
        put("isSmartVolumeEnabled", s.isSmartVolumeEnabled)
        put("smartVolumeStrength", s.smartVolumeStrength.name)
        put("replayGainMode", s.replayGainMode.name)
        put("replayGainPreampDb", s.replayGainPreampDb.toDouble())
        put("replayGainUntaggedPreampDb", s.replayGainUntaggedPreampDb.toDouble())
        put("replayGainPreventClipping", s.replayGainPreventClipping)
        put("isBalanceEnabled", s.isBalanceEnabled)
        put("balancePosition", s.balancePosition.toDouble())
        put("isSpeedEnabled", s.isSpeedEnabled)
        put("playbackSpeed", s.playbackSpeed.toDouble())
        put("isPitchMatched", s.isPitchMatched)
    }

    private fun decodeState(o: JSONObject): EffectsSettingsState {
        fun readFloatList(key: String, fallback: List<Float>): List<Float> {
            val arr = o.optJSONArray(key) ?: return fallback
            if (arr.length() != fallback.size) return fallback
            return List(arr.length()) { idx -> arr.optDouble(idx, 0.0).toFloat() }
        }
        fun readPeq(arr: JSONArray?): List<ParametricBand> {
            if (arr == null || arr.length() == 0) return EqualizerDefaults.defaultParametricBands()
            return List(arr.length()) { idx ->
                val b = arr.getJSONObject(idx)
                ParametricBand(
                    index = b.optInt("index", idx),
                    freqHz = b.optDouble("freqHz", 1000.0).toFloat(),
                    gainDb = b.optDouble("gainDb", 0.0).toFloat(),
                    q = b.optDouble("q", 1.4).toFloat(),
                    type = runCatching { EqFilterType.valueOf(b.optString("type")) }.getOrDefault(EqFilterType.PEAKING),
                    enabled = b.optBoolean("enabled", true)
                )
            }
        }
        val customPresets = o.optJSONArray("customPresets")?.let { arr ->
            List(arr.length()) { i ->
                val p = arr.getJSONObject(i)
                EqPreset(
                    id = p.getString("id"),
                    name = p.getString("name"),
                    mode = runCatching { EqMode.valueOf(p.optString("mode")) }.getOrDefault(EqMode.GRAPHIC_10),
                    bands10 = p.optJSONArray("bands10")?.let { a -> List(a.length()) { a.optDouble(it).toFloat() } } ?: EqualizerDefaults.ZERO_10,
                    bands20 = p.optJSONArray("bands20")?.let { a -> List(a.length()) { a.optDouble(it).toFloat() } } ?: EqualizerDefaults.ZERO_20,
                    parametricBands = readPeq(p.optJSONArray("parametricBands")),
                    preampDb = p.optDouble("preampDb", 0.0).toFloat(),
                    isCustom = true
                )
            }
        } ?: emptyList()

        val autoEqBands = o.optJSONArray("autoEqBands")?.let { arr ->
            List(arr.length()) { i ->
                val b = arr.getJSONObject(i)
                AutoEqBandSpec(
                    type = runCatching { EqFilterType.valueOf(b.optString("type")) }.getOrDefault(EqFilterType.PEAKING),
                    freqHz = b.optDouble("freqHz", 1000.0).toFloat(),
                    gainDb = b.optDouble("gainDb", 0.0).toFloat(),
                    q = b.optDouble("q", 1.4).toFloat()
                )
            }
        } ?: emptyList()

        return EffectsSettingsState(
            masterEnabled = o.optBoolean("masterEnabled", true),
            isEqualizerEnabled = o.optBoolean("isEqualizerEnabled", false),
            eqMode = runCatching { EqMode.valueOf(o.optString("eqMode")) }.getOrDefault(EqMode.GRAPHIC_10),
            eqPreampDb = o.optDouble("eqPreampDb", 0.0).toFloat(),
            bands10 = readFloatList("bands10", EqualizerDefaults.ZERO_10),
            bands20 = readFloatList("bands20", EqualizerDefaults.ZERO_20),
            parametricBands = readPeq(o.optJSONArray("parametricBands")),
            activePresetId = o.optString("activePresetId", "flat"),
            customPresets = customPresets,
            isAutoEqEnabled = o.optBoolean("isAutoEqEnabled", false),
            autoEqProfileId = o.optString("autoEqProfileId", "").takeIf { it.isNotBlank() },
            autoEqProfileName = o.optString("autoEqProfileName", ""),
            autoEqStrength = o.optDouble("autoEqStrength", 1.0).toFloat(),
            autoEqPreampDb = o.optDouble("autoEqPreampDb", 0.0).toFloat(),
            autoEqBands = autoEqBands,
            isDeepBassEnabled = o.optBoolean("isDeepBassEnabled", false),
            deepBassLevel = o.optDouble("deepBassLevel", 0.55).toFloat(),
            isWarmEnabled = o.optBoolean("isWarmEnabled", false),
            warmLevel = o.optDouble("warmLevel", 0.45).toFloat(),
            isBrightEnabled = o.optBoolean("isBrightEnabled", false),
            brightLevel = o.optDouble("brightLevel", 0.40).toFloat(),
            isClearAudioEnabled = o.optBoolean("isClearAudioEnabled", false),
            clearAudioLevel = o.optDouble("clearAudioLevel", 0.45).toFloat(),
            isLoudnessEnabled = o.optBoolean("isLoudnessEnabled", false),
            loudnessGainDb = o.optDouble("loudnessGainDb", 4.0).toFloat(),
            isSpatialAudioEnabled = o.optBoolean("isSpatialAudioEnabled", false),
            isCrossfeedEnabled = o.optBoolean("isCrossfeedEnabled", false),
            crossfeedPreset = runCatching { CrossfeedPreset.valueOf(o.optString("crossfeedPreset")) }.getOrDefault(CrossfeedPreset.NATURAL),
            is8DEnabled = o.optBoolean("is8DEnabled", false),
            speed8D = o.optDouble("speed8D", 0.15).toFloat(),
            reverb8D = o.optDouble("reverb8D", 0.12).toFloat(),
            isReverbEnabled = o.optBoolean("isReverbEnabled", false),
            reverbPreset = o.optInt("reverbPreset", 1),
            reverbIntensity = o.optDouble("reverbIntensity", 0.50).toFloat(),
            isCompressorEnabled = o.optBoolean("isCompressorEnabled", false),
            compressorThresholdDb = o.optDouble("compressorThresholdDb", -18.0).toFloat(),
            compressorRatio = o.optDouble("compressorRatio", 3.0).toFloat(),
            compressorAttackMs = o.optDouble("compressorAttackMs", 12.0).toFloat(),
            compressorReleaseMs = o.optDouble("compressorReleaseMs", 180.0).toFloat(),
            compressorMakeupDb = o.optDouble("compressorMakeupDb", 2.0).toFloat(),
            compressorKneeDb = o.optDouble("compressorKneeDb", 6.0).toFloat(),
            isSmartVolumeEnabled = o.optBoolean("isSmartVolumeEnabled", false),
            smartVolumeStrength = runCatching { SmartVolumeStrength.valueOf(o.optString("smartVolumeStrength")) }.getOrDefault(SmartVolumeStrength.BALANCED),
            replayGainMode = runCatching { ReplayGainMode.valueOf(o.optString("replayGainMode")) }.getOrDefault(ReplayGainMode.OFF),
            replayGainPreampDb = o.optDouble("replayGainPreampDb", 0.0).toFloat(),
            replayGainUntaggedPreampDb = o.optDouble("replayGainUntaggedPreampDb", -2.0).toFloat(),
            replayGainPreventClipping = o.optBoolean("replayGainPreventClipping", true),
            isBalanceEnabled = o.optBoolean("isBalanceEnabled", false),
            balancePosition = o.optDouble("balancePosition", 0.0).toFloat(),
            isSpeedEnabled = o.optBoolean("isSpeedEnabled", false),
            playbackSpeed = o.optDouble("playbackSpeed", 1.0).toFloat(),
            isPitchMatched = o.optBoolean("isPitchMatched", true)
        )
    }
}
