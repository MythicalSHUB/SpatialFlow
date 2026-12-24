package com.codetrio.spatialflow.audio.autoeq

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.codetrio.spatialflow.audio.dsp.AutoEqBandSpec
import com.codetrio.spatialflow.audio.dsp.AutoEqCatalogEntry
import com.codetrio.spatialflow.audio.dsp.AutoEqProfile
import com.codetrio.spatialflow.audio.dsp.EqFilterType
import com.codetrio.spatialflow.data.network.NetworkHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.ln

data class AutoEqIndexResult(
    val entries: List<AutoEqCatalogEntry>,
    val isOfflineFallback: Boolean,
    val fromStaleCache: Boolean
)

/**
 * Offline + Online AutoEQ / Harman Target headphone compensation repository.
 *
 * - Bundled 34 offline profiles (`assets/autoeq_profiles.json`)
 * - Full 8,850+ online catalog (`jaakkopasanen/AutoEq` `results/INDEX.md`) cached in
 *   `cacheDir/autoeq/` with `ETag` `304 Not Modified` checks and `24h` TTL via `NetworkHub.apiClient`
 * - Persistent Saved / Imported library in `filesDir/autoeq_saved.json` (atomic writes on `Dispatchers.IO`)
 * - Supports EqualizerAPO `ParametricEQ.txt` (up to 20 filters) and Wavelet `GraphicEQ:` (16-band log-interpolated)
 */
object AutoEqRepository {

    private const val ASSET_FILE = "autoeq_profiles.json"
    private const val SAVED_FILE = "autoeq_saved.json"
    private const val CACHE_DIR_NAME = "autoeq"
    private const val INDEX_CACHE_FILE = "index.md"
    private const val INDEX_ETAG_FILE = "index.etag"
    private const val PROFILES_CACHE_DIR = "profiles"

    private const val INDEX_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md"
    private const val RESULTS_BASE_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/"

    private const val INDEX_TTL_MS = 24L * 60L * 60L * 1000L
    private const val MAX_SAVED_PROFILES = 64
    private const val MAX_IMPORT_BYTES = 2 * 1024 * 1024 // 2 MB cap
    private const val MAX_AUTOEQ_BANDS = 20

    @Volatile private var cachedBundled: List<AutoEqProfile>? = null
    @Volatile private var cachedOnlineIndex: List<AutoEqCatalogEntry>? = null
    @Volatile private var cachedSaved: List<AutoEqProfile>? = null

    private val preampRegex = Regex("""Preamp:\s*([+-]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    private val filterRegex = Regex(
        """Filter\s+\d+:\s*ON\s+(PK|LS|LSC|HS|HSC|LP|LPQ|HP|HPQ)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz\s+Gain\s+([+-]?\d+(?:\.\d+)?)\s*dB(?:\s+Q\s+(\d+(?:\.\d+)?))?""",
        RegexOption.IGNORE_CASE
    )
    private val graphicPairRegex = Regex("""(\d+(?:\.\d+)?)\s+([+-]?\d+(?:\.\d+)?)""")

    private val waveletTargetFreqs = floatArrayOf(
        25f, 35f, 50f, 70f, 100f, 145f, 210f, 310f,
        450f, 650f, 950f, 1400f, 2000f, 3200f, 6000f, 12000f
    )

    suspend fun loadBuiltInProfiles(context: Context): List<AutoEqProfile> {
        cachedBundled?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedBundled?.let { return@withContext it }
            val parsed = runCatching {
                val json = context.assets.open(ASSET_FILE).bufferedReader().use { it.readText() }
                parseAssetJson(json)
            }.getOrDefault(emptyList())
            cachedBundled = parsed
            parsed
        }
    }

    suspend fun loadSavedProfiles(context: Context): List<AutoEqProfile> {
        cachedSaved?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedSaved?.let { return@withContext it }
            val file = File(context.filesDir, SAVED_FILE)
            val parsed = if (file.exists()) {
                runCatching { parseSavedJson(file.readText()) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            cachedSaved = parsed
            parsed
        }
    }

    suspend fun saveProfile(context: Context, profile: AutoEqProfile): List<AutoEqProfile> =
        withContext(Dispatchers.IO) {
            val current = loadSavedProfiles(context)
            val updated = buildList(minOf(current.size + 1, MAX_SAVED_PROFILES)) {
                add(profile)
                for (i in current.indices) {
                    val existing = current[i]
                    if (existing.id != profile.id && size < MAX_SAVED_PROFILES) {
                        add(existing)
                    }
                }
            }
            cachedSaved = updated
            writeSavedAtomically(context, updated)
            updated
        }

    suspend fun deleteSavedProfile(context: Context, profileId: String): List<AutoEqProfile> =
        withContext(Dispatchers.IO) {
            val current = loadSavedProfiles(context)
            val updated = current.filterNot { it.id == profileId }
            cachedSaved = updated
            writeSavedAtomically(context, updated)
            updated
        }

    /**
     * Loads the full 8,850+ AutoEQ catalog index using disk TTL (`24h`), `ETag` `304`,
     * streaming line-by-line parsing, and graceful offline fallback.
     */
    suspend fun loadOnlineIndex(
        context: Context,
        forceRefresh: Boolean = false
    ): AutoEqIndexResult = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
        val indexFile = File(dir, INDEX_CACHE_FILE)
        val etagFile = File(dir, INDEX_ETAG_FILE)

        val now = System.currentTimeMillis()
        val cacheFresh = indexFile.exists() && indexFile.length() > 1024L && (now - indexFile.lastModified() < INDEX_TTL_MS)

        if (!forceRefresh) {
            cachedOnlineIndex?.let { mem ->
                if (cacheFresh && mem.isNotEmpty()) {
                    return@withContext AutoEqIndexResult(mem, isOfflineFallback = false, fromStaleCache = false)
                }
            }
            if (cacheFresh) {
                val parsed = runCatching {
                    indexFile.bufferedReader().useLines { parseOnlineIndexSequence(it) }
                }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) {
                    cachedOnlineIndex = parsed
                    return@withContext AutoEqIndexResult(parsed, isOfflineFallback = false, fromStaleCache = false)
                }
            }
        }

        // Network refresh with conditional ETag header
        val prevEtag = if (etagFile.exists() && indexFile.exists() && indexFile.length() > 1024L) {
            runCatching { etagFile.readText().trim() }.getOrNull().takeIf { !it.isNullOrBlank() }
        } else null

        val reqBuilder = Request.Builder().url(INDEX_URL)
        if (prevEtag != null) {
            reqBuilder.header("If-None-Match", prevEtag)
        }

        val networkOutcome = runCatching {
            NetworkHub.apiClient.newCall(reqBuilder.build()).awaitResponse().use { response ->
                when {
                    response.code == 304 && indexFile.exists() -> {
                        indexFile.setLastModified(System.currentTimeMillis())
                        true
                    }
                    response.isSuccessful -> {
                        val body = response.body ?: throw IOException("Empty AutoEQ index body")
                        val tmp = File(dir, "$INDEX_CACHE_FILE.tmp")
                        body.byteStream().use { input ->
                            tmp.outputStream().buffered().use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (!tmp.renameTo(indexFile)) {
                            tmp.copyTo(indexFile, overwrite = true)
                            tmp.delete()
                        }
                        response.header("ETag")?.takeIf { it.isNotBlank() }?.let { etag ->
                            runCatching { etagFile.writeText(etag) }
                        }
                        true
                    }
                    else -> throw IOException("HTTP ${response.code}")
                }
            }
        }

        if (networkOutcome.isSuccess && indexFile.exists() && indexFile.length() > 1024L) {
            val parsed = runCatching {
                indexFile.bufferedReader().useLines { parseOnlineIndexSequence(it) }
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) {
                cachedOnlineIndex = parsed
                return@withContext AutoEqIndexResult(parsed, isOfflineFallback = false, fromStaleCache = false)
            }
        }

        // Fallback to stale cached index if present
        if (indexFile.exists() && indexFile.length() > 1024L) {
            val stale = cachedOnlineIndex ?: runCatching {
                indexFile.bufferedReader().useLines { parseOnlineIndexSequence(it) }
            }.getOrDefault(emptyList())
            if (stale.isNotEmpty()) {
                cachedOnlineIndex = stale
                return@withContext AutoEqIndexResult(stale, isOfflineFallback = true, fromStaleCache = true)
            }
        }

        AutoEqIndexResult(emptyList(), isOfflineFallback = true, fromStaleCache = false)
    }

    /**
     * Fetches & parses `ParametricEQ.txt` for an online entry, caching it in `cacheDir/autoeq/profiles/`
     * and auto-saving into `filesDir/autoeq_saved.json` for instant offline reuse.
     */
    suspend fun fetchOnlineProfile(context: Context, entry: AutoEqCatalogEntry): AutoEqProfile? =
        withContext(Dispatchers.IO) {
            val profilesDir = File(File(context.cacheDir, CACHE_DIR_NAME), PROFILES_CACHE_DIR).apply { mkdirs() }
            val cacheFile = File(profilesDir, "${entry.id}.txt")

            val rawText = if (cacheFile.exists() && cacheFile.length() > 16L) {
                runCatching { cacheFile.readText() }.getOrNull()
            } else {
                val url = buildParametricEqUrl(entry.relativePath)
                val req = Request.Builder().url(url).build()
                runCatching {
                    NetworkHub.apiClient.newCall(req).awaitResponse().use { response ->
                        if (!response.isSuccessful) return@use null
                        val text = response.body?.string() ?: return@use null
                        if (text.length > MAX_IMPORT_BYTES) return@use null
                        val tmp = File(profilesDir, "${entry.id}.tmp")
                        tmp.writeText(text)
                        if (!tmp.renameTo(cacheFile)) {
                            tmp.copyTo(cacheFile, overwrite = true)
                            tmp.delete()
                        }
                        text
                    }
                }.getOrNull()
            } ?: return@withContext null

            val parsed = parseAutoEqText(rawText, entry.name) ?: return@withContext null
            val profile = parsed.copy(
                id = entry.id,
                name = entry.name,
                brand = "",
                formFactor = entry.formFactor,
                source = entry.source,
                rig = entry.rig,
                isImported = false
            )
            saveProfile(context, profile)
            profile
        }

    suspend fun importProfileFromUri(
        context: Context,
        uri: Uri,
        fallbackName: String = "Imported Profile"
    ): AutoEqProfile? = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(context, uri, fallbackName)
        runCatching {
            val size = queryFileSize(context, uri)
            if (size != null && size > MAX_IMPORT_BYTES) return@withContext null

            val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStreamCapped(MAX_IMPORT_BYTES)
                val buf = ByteArray(8192)
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    if (!out.append(buf, read)) return@withContext null
                }
                out.toUtf8String()
            } ?: return@withContext null

            val parsed = parseAutoEqText(text, displayName) ?: return@withContext null
            val enriched = parsed.copy(source = "Imported", rig = "Local .txt", isImported = true)
            saveProfile(context, enriched)
            enriched
        }.getOrNull()
    }

    private fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        var name: String? = null
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) name = c.getString(idx)
                    }
                }
            }
        }
        val clean = (name ?: uri.lastPathSegment ?: fallback).substringAfterLast('/').trim()
        val dotIdx = clean.lastIndexOf('.')
        val stripped = if (dotIdx > 0) clean.substring(0, dotIdx).trim() else clean
        return stripped.ifBlank { fallback }
    }

    private fun queryFileSize(context: Context, uri: Uri): Long? {
        if (uri.scheme != "content") return null
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) c.getLong(idx) else null
                } else null
            }
        }.getOrNull()
    }

    fun buildParametricEqUrl(relativePath: String): String {
        val trimmed = relativePath.trim().removePrefix("./").trimEnd('/')
        val lastSegment = trimmed.substringAfterLast('/')
        return "$RESULTS_BASE_URL$trimmed/${lastSegment}%20ParametricEQ.txt"
    }

    fun parseOnlineIndexMarkdown(markdown: String): List<AutoEqCatalogEntry> =
        markdown.lineSequence().let { parseOnlineIndexSequence(it) }

    fun parseOnlineIndexSequence(lines: Sequence<String>): List<AutoEqCatalogEntry> {
        val result = ArrayList<AutoEqCatalogEntry>(9000)
        for (rawLine in lines) {
            parseOnlineIndexLine(rawLine)?.let { result.add(it) }
        }
        return result
    }

    internal fun parseOnlineIndexLine(line: String): AutoEqCatalogEntry? {
        if (!line.startsWith("- [")) return null
        val linkSplit = line.indexOf("](./")
        if (linkSplit <= 3) return null
        val metaSplit = line.lastIndexOf(") by ")
        val afterLink = linkSplit + 4
        if (metaSplit <= afterLink) return null

        val name = line.substring(3, linkSplit).trim()
        val relPath = line.substring(afterLink, metaSplit).trim().trimEnd('/')
        if (name.isEmpty() || relPath.isEmpty()) return null

        val meta = line.substring(metaSplit + 5).trim()
        val onIdx = meta.indexOf(" on ")
        val source = if (onIdx >= 0) meta.substring(0, onIdx).trim() else meta
        val rig = if (onIdx >= 0) meta.substring(onIdx + 4).trim() else ""

        val formFactor = inferFormFactor(relPath, name)
        val sourceRank = sourceRankFor(source)
        val id = "online_${(relPath.hashCode().toLong() and 0xFFFF_FFFFL).toString(16)}"
        val searchKey = "$name $source $rig $formFactor".lowercase(Locale.ROOT)

        return AutoEqCatalogEntry(
            id = id,
            name = name,
            relativePath = relPath,
            source = source,
            rig = rig,
            formFactor = formFactor,
            searchKey = searchKey,
            sourceRank = sourceRank
        )
    }

    private fun inferFormFactor(relativePath: String, name: String): String {
        val lower = "${relativePath.lowercase(Locale.ROOT)} ${name.lowercase(Locale.ROOT)}"
        return when {
            lower.contains("in-ear") || lower.contains("iem") -> "In-Ear"
            lower.contains("earbud") || lower.contains("tws") || lower.contains("airpods") -> "Earbuds"
            else -> "Over-Ear"
        }
    }

    private fun sourceRankFor(source: String): Int = when (source.lowercase(Locale.ROOT)) {
        "oratory1990" -> 0
        "crinacle" -> 1
        "rtings" -> 2
        "hypethesonics" -> 3
        else -> 4
    }

    fun parseAssetJson(json: String): List<AutoEqProfile> {
        val array = JSONArray(json)
        val result = ArrayList<AutoEqProfile>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val bandsJson = obj.getJSONArray("bands")
            val bands = ArrayList<AutoEqBandSpec>(bandsJson.length())
            for (j in 0 until bandsJson.length()) {
                val b = bandsJson.getJSONObject(j)
                bands.add(
                    AutoEqBandSpec(
                        type = EqFilterType.fromCode(b.optString("type", "PK")),
                        freqHz = b.optDouble("freq", 1000.0).toFloat(),
                        gainDb = b.optDouble("gain", 0.0).toFloat(),
                        q = b.optDouble("q", 1.4).toFloat()
                    )
                )
            }
            result.add(
                AutoEqProfile(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    brand = obj.optString("brand", "Generic"),
                    formFactor = obj.optString("formFactor", "Over-Ear"),
                    preampDb = obj.optDouble("preampDb", 0.0).toFloat(),
                    bands = bands,
                    source = "Bundled"
                )
            )
        }
        return result
    }

    private fun parseSavedJson(json: String): List<AutoEqProfile> {
        val array = JSONArray(json)
        val result = ArrayList<AutoEqProfile>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val bandsJson = obj.getJSONArray("bands")
            val bands = ArrayList<AutoEqBandSpec>(bandsJson.length())
            for (j in 0 until bandsJson.length()) {
                val b = bandsJson.getJSONObject(j)
                bands.add(
                    AutoEqBandSpec(
                        type = EqFilterType.fromCode(b.optString("type", "PK")),
                        freqHz = b.optDouble("freq", 1000.0).toFloat(),
                        gainDb = b.optDouble("gain", 0.0).toFloat(),
                        q = b.optDouble("q", 1.4).toFloat()
                    )
                )
            }
            result.add(
                AutoEqProfile(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    brand = obj.optString("brand", ""),
                    formFactor = obj.optString("formFactor", "Over-Ear"),
                    preampDb = obj.optDouble("preampDb", 0.0).toFloat(),
                    bands = bands,
                    isImported = obj.optBoolean("isImported", false),
                    source = obj.optString("source", "Saved"),
                    rig = obj.optString("rig", "")
                )
            )
        }
        return result
    }

    private fun writeSavedAtomically(context: Context, list: List<AutoEqProfile>) {
        runCatching {
            val arr = JSONArray()
            for (i in list.indices) {
                val p = list[i]
                val bandsArr = JSONArray()
                for (j in p.bands.indices) {
                    val b = p.bands[j]
                    bandsArr.put(JSONObject().apply {
                        put("type", b.type.shortLabel)
                        put("freq", b.freqHz.toDouble())
                        put("gain", b.gainDb.toDouble())
                        put("q", b.q.toDouble())
                    })
                }
                arr.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("brand", p.brand)
                    put("formFactor", p.formFactor)
                    put("preampDb", p.preampDb.toDouble())
                    put("isImported", p.isImported)
                    put("source", p.source)
                    put("rig", p.rig)
                    put("bands", bandsArr)
                })
            }
            val target = File(context.filesDir, SAVED_FILE)
            val tmp = File(context.filesDir, "$SAVED_FILE.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    /**
     * Parses either EqualizerAPO `ParametricEQ.txt` (up to 20 filters) or Wavelet `GraphicEQ:` format
     * (16 log-spaced bands with log-frequency linear interpolation).
     */
    fun parseAutoEqText(rawText: String, profileName: String): AutoEqProfile? {
        if (rawText.isBlank()) return null

        val preamp = preampRegex.find(rawText)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
        val parametricMatches = filterRegex.findAll(rawText).toList()
        if (parametricMatches.isNotEmpty()) {
            val bands = parametricMatches.take(MAX_AUTOEQ_BANDS).mapNotNull { match ->
                val typeCode = match.groupValues[1]
                val freq = match.groupValues[2].toFloatOrNull() ?: return@mapNotNull null
                val gain = match.groupValues[3].toFloatOrNull() ?: return@mapNotNull null
                val q = match.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() }?.toFloatOrNull() ?: 0.71f
                AutoEqBandSpec(
                    type = EqFilterType.fromCode(typeCode),
                    freqHz = freq.coerceIn(20f, 20000f),
                    gainDb = gain.coerceIn(-18f, 18f),
                    q = q.coerceIn(0.25f, 12f)
                )
            }
            if (bands.isEmpty()) return null
            val safePreamp = if (preamp != 0f) preamp else -(bands.maxOfOrNull { it.gainDb }?.coerceAtLeast(0f) ?: 0f) * 0.75f
            return AutoEqProfile(
                id = "imported_${(rawText.hashCode().toLong() and 0xFFFF_FFFFL).toString(16)}",
                name = profileName.trim().ifBlank { "Imported AutoEQ" },
                brand = "",
                formFactor = "Imported",
                preampDb = safePreamp.coerceIn(-14f, 6f),
                bands = bands,
                isImported = true,
                source = "Imported"
            )
        }

        // Wavelet GraphicEQ: 20 -2.1; 21 -2.0; ...
        val graphicLine = rawText.lines().firstOrNull { it.trimStart().startsWith("GraphicEQ:", ignoreCase = true) }
        if (graphicLine != null) {
            val pairs = graphicPairRegex.findAll(graphicLine.substringAfter(":")).mapNotNull { m ->
                val f = m.groupValues[1].toFloatOrNull() ?: return@mapNotNull null
                val g = m.groupValues[2].toFloatOrNull() ?: return@mapNotNull null
                if (f > 0f) f to g else null
            }.sortedBy { it.first }.toList()
            if (pairs.isEmpty()) return null

            val bands = ArrayList<AutoEqBandSpec>(waveletTargetFreqs.size)
            for (idx in waveletTargetFreqs.indices) {
                val targetF = waveletTargetFreqs[idx]
                val interpolatedGain = interpolateLogFreq(pairs, targetF)
                val type = when (idx) {
                    0 -> EqFilterType.LOW_SHELF
                    waveletTargetFreqs.lastIndex -> EqFilterType.HIGH_SHELF
                    else -> EqFilterType.PEAKING
                }
                bands.add(
                    AutoEqBandSpec(
                        type = type,
                        freqHz = targetF,
                        gainDb = interpolatedGain.coerceIn(-18f, 18f),
                        q = if (type == EqFilterType.PEAKING) 2.0f else 0.71f
                    )
                )
            }
            val maxBoost = bands.maxOfOrNull { it.gainDb }?.coerceAtLeast(0f) ?: 0f
            return AutoEqProfile(
                id = "imported_${(rawText.hashCode().toLong() and 0xFFFF_FFFFL).toString(16)}",
                name = profileName.trim().ifBlank { "Imported Wavelet" },
                brand = "",
                formFactor = "Imported",
                preampDb = (-maxBoost * 0.8f).coerceIn(-14f, 0f),
                bands = bands,
                isImported = true,
                source = "Wavelet"
            )
        }
        return null
    }

    internal fun interpolateLogFreq(sortedPairs: List<Pair<Float, Float>>, targetFreq: Float): Float {
        if (targetFreq <= sortedPairs.first().first) return sortedPairs.first().second
        if (targetFreq >= sortedPairs.last().first) return sortedPairs.last().second

        val logTarget = ln(targetFreq.toDouble())
        var lo = 0
        for (i in 0 until sortedPairs.size - 1) {
            if (sortedPairs[i + 1].first >= targetFreq) {
                lo = i
                break
            }
        }
        val (f0, g0) = sortedPairs[lo]
        val (f1, g1) = sortedPairs[lo + 1]
        val l0 = ln(f0.toDouble())
        val l1 = ln(f1.toDouble())
        if (l1 <= l0) return g0
        val t = ((logTarget - l0) / (l1 - l0)).toFloat().coerceIn(0f, 1f)
        return g0 + (g1 - g0) * t
    }

    private class ByteArrayOutputStreamCapped(private val maxBytes: Int) {
        private val out = java.io.ByteArrayOutputStream()
        fun append(buf: ByteArray, len: Int): Boolean {
            if (out.size() + len > maxBytes) return false
            out.write(buf, 0, len)
            return true
        }
        fun toUtf8String(): String = out.toString(Charsets.UTF_8.name())
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }
}
