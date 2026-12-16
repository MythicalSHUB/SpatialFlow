package com.codetrio.spatialflow.data.sourcepool.extensions

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.codetrio.spatialflow.SpatialFlowApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Clean-room repository managing installed lossless provider extension addons.
 * Persists addon configurations into local SharedPreferences and publishes reactive StateFlows.
 */
object SpatialAddonRepository {

    private const val TAG = "SpatialAddonRepo"
    private const val PREFS_NAME = "spatial_addon_storage"
    private const val KEY_ADDONS = "installed_addons_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _installedAddons = MutableStateFlow<List<SpatialAddonDescriptor>>(emptyList())
    val installedAddons: StateFlow<List<SpatialAddonDescriptor>> = _installedAddons.asStateFlow()

    private val prefs: SharedPreferences by lazy {
        SpatialFlowApplication.instance.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    init {
        loadFromStorage()
    }

    @Synchronized
    private fun loadFromStorage() {
        try {
            val jsonStr = prefs.getString(KEY_ADDONS, null)
            if (jsonStr.isNullOrBlank()) {
                _installedAddons.value = emptyList()
                return
            }

            val array = JSONArray(jsonStr)
            val list = mutableListOf<SpatialAddonDescriptor>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                try {
                    list.add(SpatialAddonDescriptor.fromJson(obj))
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse stored addon at index $i: ${e.message}")
                }
            }
            _installedAddons.value = list
            Log.d(TAG, "Loaded ${list.size} spatial addons from storage")
        } catch (e: Exception) {
            Log.e(TAG, "Error loading addons: ${e.message}")
            _installedAddons.value = emptyList()
        }
    }

    @Synchronized
    private fun persistToStorage(addons: List<SpatialAddonDescriptor>) {
        try {
            val array = JSONArray()
            addons.forEach { array.put(it.toJson()) }
            prefs.edit().putString(KEY_ADDONS, array.toString()).apply()
            _installedAddons.value = addons
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving addons to storage: ${e.message}")
        }
    }

    /**
     * Verifies the target URL using [SpatialAddonEngine] and installs it if valid.
     */
    suspend fun addAddon(rawUrl: String): Result<SpatialAddonDescriptor> = withContext(Dispatchers.IO) {
        val verification = SpatialAddonEngine.verifyEndpoint(rawUrl)
        if (verification.isFailure) {
            return@withContext Result.failure(
                verification.exceptionOrNull() ?: IllegalStateException("Addon validation failed")
            )
        }

        val descriptor = verification.getOrThrow()
        val current = _installedAddons.value.toMutableList()

        // Replace existing if id matches, or append
        val existingIndex = current.indexOfFirst { it.id == descriptor.id || it.baseUrl == descriptor.baseUrl }
        if (existingIndex >= 0) {
            current[existingIndex] = descriptor
        } else {
            current.add(descriptor)
        }

        persistToStorage(current)
        Log.i(TAG, "Successfully installed addon: ${descriptor.name} (${descriptor.baseUrl})")
        Result.success(descriptor)
    }

    /**
     * Uninstalls an addon by ID.
     */
    fun removeAddon(id: String) {
        val filtered = _installedAddons.value.filterNot { it.id == id }
        persistToStorage(filtered)
        Log.i(TAG, "Removed addon: $id")
    }

    /**
     * Toggles an addon's active status.
     */
    fun toggleAddon(id: String, enabled: Boolean) {
        val updated = _installedAddons.value.map { addon ->
            if (addon.id == id) addon.copy(isEnabled = enabled) else addon
        }
        persistToStorage(updated)
    }

    /**
     * Updates preferred quality parameter for a specific addon.
     */
    fun setAddonQuality(id: String, quality: String) {
        val updated = _installedAddons.value.map { addon ->
            if (addon.id == id) addon.copy(preferredQuality = quality) else addon
        }
        persistToStorage(updated)
    }

    /**
     * Probes ping latency for an installed addon and updates the state.
     */
    suspend fun pingAddon(id: String): Long = withContext(Dispatchers.IO) {
        val addon = _installedAddons.value.find { it.id == id } ?: return@withContext -1L
        val probe = SpatialAddonEngine.verifyEndpoint(addon.baseUrl)
        val latency = probe.getOrNull()?.pingLatencyMs ?: -1L
        if (latency >= 0) {
            val updated = _installedAddons.value.map {
                if (it.id == id) it.copy(pingLatencyMs = latency) else it
            }
            persistToStorage(updated)
        }
        latency
    }

    /**
     * Probes all enabled addons asynchronously in parallel.
     */
    fun refreshAllPings() {
        scope.launch {
            val addons = _installedAddons.value.filter { it.isEnabled }
            addons.forEach { addon ->
                launch { pingAddon(addon.id) }
            }
        }
    }

    /**
     * Returns the currently active and enabled addons for playback resolution.
     */
    fun getActiveAddons(): List<SpatialAddonDescriptor> {
        return _installedAddons.value.filter { it.isEnabled }
    }
}

