package com.codetrio.spatialflow.telegram

import android.content.Context
import android.os.Build
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

object TdLibNativeLibrary {
    private const val TAG = "TdLibNative"
    const val VERSION = "tdlight-2b51b33"

    private const val LIB_NAME = "tdjni"
    private const val FILE_NAME = "libtdjni.so"
    private const val DOWNLOAD_BUFFER_BYTES = 32 * 1024

    private val DIGESTS = mapOf(
        "arm64-v8a" to "29e0ffb1e99ef30f1ae6db1a9ffc76e4bb82f6a888f91999596de237d17ea110",
        "armeabi-v7a" to "d30b446aa6906274655e68317460b485c41cac3c258a86fa99627add089bce12",
        "x86_64" to "5b114899f4e0aeefb2580131c6d3d48a9135c008328fca94368ccccc2f3550e7",
        "x86" to "3d3a67b2b0a924d3a2105fde12d852517cfd871371d94eddad9425e32622166e",
    )

    @Volatile
    private var loaded = false

    @Volatile
    var lastLoadError: String? = null
        private set

    fun clearLoadError() {
        lastLoadError = null
    }

    private val client by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    private val abi: String?
        get() = Build.SUPPORTED_ABIS.firstOrNull { it in DIGESTS }

    private fun target(context: Context): File =
        File(File(context.filesDir, "tdlib-native"), "$VERSION-${abi.orEmpty()}-$FILE_NAME")

    val isLoaded: Boolean get() = loaded

    fun needsDownload(context: Context): Boolean =
        !loaded && !BuildConfig.TDLIB_BUNDLED && !target(context).isFile

    @Synchronized
    fun ensureLoaded(context: Context): Boolean {
        if (loaded) return true

        if (runCatching { System.loadLibrary(LIB_NAME) }.isSuccess) {
            loaded = true
            return true
        }

        val file = target(context)
        if (!file.isFile) {
            lastLoadError = "the downloaded library is missing"
            return false
        }

        if (!matchesDigest(file)) {
            Log.w(TAG, "Cached ${file.name} failed its digest check; deleting")
            file.delete()
            cleanupStaleVersions(context)
            lastLoadError = "the downloaded library failed its digest check"
            return false
        }

        TdStartTrace.step(context, "digest-ok", "${file.length()} bytes")

        preflightJniSurface()?.let { problem ->
            lastLoadError = "JNI surface check failed: $problem"
            Log.e(TAG, "Refusing to load ${file.name}: $problem")
            TdStartTrace.step(context, "preflight-failed", problem.take(160))
            return false
        }

        TdStartTrace.step(context, "load-begin", file.name)
        val loadSucceeded = runCatching {
            System.load(file.absolutePath)
            true
        }.getOrElse { failure ->
            Log.e(TAG, "Loading ${file.absolutePath} failed", failure)
            lastLoadError = ("System.load failed: ${failure.javaClass.simpleName}: ${failure.message.orEmpty()}").take(300)
            TdStartTrace.step(context, "load-failed", lastLoadError.orEmpty().take(160))
            false
        }
        if (loadSucceeded) {
            loaded = true
            lastLoadError = null
            TdStartTrace.step(context, "load-ok")
        }
        return loadSucceeded
    }

    private fun preflightJniSurface(): String? {
        val problems = mutableListOf<String>()

        fun lookupClass(name: String): Class<*> =
            try {
                Class.forName(name)
            } catch (failure: Throwable) {
                problems += "missing class $name (${failure.javaClass.simpleName})"
                Void::class.java
            }

        fun lookupField(owner: Class<*>, name: String) {
            try {
                owner.getDeclaredField(name)
            } catch (failure: Throwable) {
                problems += "missing field ${owner.name}.$name"
            }
        }

        fun lookupNative(owner: Class<*>, name: String, vararg params: Class<*>) {
            try {
                val method = owner.getDeclaredMethod(name, *params)
                if (!Modifier.isNative(method.modifiers)) {
                    problems += "${owner.name}.$name lost its native modifier"
                }
            } catch (failure: Throwable) {
                problems += "missing method ${owner.name}.$name (${failure.javaClass.simpleName})"
            }
        }

        val tdApi = lookupClass("org.drinkless.tdlib.TdApi")
        lookupField(tdApi, "GIT_COMMIT_HASH")
        val client = lookupClass("org.drinkless.tdlib.Client")
        val objectArray = lookupClass("[Lorg.drinkless.tdlib.TdApi\$Object;")
        val functionClass = lookupClass("org.drinkless.tdlib.TdApi\$Function")
        lookupNative(client, "createNativeClient")
        lookupNative(
            client,
            "nativeClientSend",
            Int::class.javaPrimitiveType!!,
            Long::class.javaPrimitiveType!!,
            functionClass,
        )
        lookupNative(
            client,
            "nativeClientReceive",
            IntArray::class.java,
            LongArray::class.java,
            objectArray,
            Double::class.javaPrimitiveType!!,
        )
        lookupNative(client, "nativeClientExecute", functionClass)
        lookupNative(
            client,
            "nativeClientSetLogMessageHandler",
            Int::class.javaPrimitiveType!!,
            lookupClass("org.drinkless.tdlib.Client\$LogMessageHandler"),
        )

        val objectClass = lookupClass("org.drinkless.tdlib.TdApi\$Object")
        lookupNative(objectClass, "toString")
        lookupNative(objectClass, "toJsonString")
        lookupNative(functionClass, "toString")
        lookupNative(functionClass, "toJsonString")
        runCatching { objectClass.getMethod("getConstructor") }
            .onFailure { problems += "TdApi\$Object.getConstructor is missing" }
        runCatching { functionClass.getMethod("getConstructor") }
            .onFailure { problems += "TdApi\$Function.getConstructor is missing" }

        return if (problems.isEmpty()) null else problems.take(4).joinToString("; ").take(300)
    }

    suspend fun download(
        context: Context,
        onProgress: (progress: Float, status: String, currentBytes: Long, totalBytes: Long) -> Unit = { _, _, _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        if (ensureLoaded(context)) {
            onProgress(1f, "TDLib engine ready!", 0L, 0L)
            return@withContext true
        }

        val abi = abi
        if (abi == null) {
            Log.e(TAG, "No supported ABI among ${Build.SUPPORTED_ABIS.joinToString()}")
            lastLoadError = "Device ABI is not supported (${Build.SUPPORTED_ABIS.joinToString()})"
            return@withContext false
        }
        val base = BuildConfig.TDLIB_NATIVE_BASE_URL.trim().trimEnd('/')
        if (base.isEmpty()) {
            Log.e(TAG, "This build has no TDLIB_NATIVE_BASE_URL to download from")
            lastLoadError = "This build has no engine download URL configured"
            return@withContext false
        }

        val url = "$base/libtdjni-$abi.so.gz"
        TdStartTrace.step(context, "download-begin", "abi=$abi")
        val destination = target(context)
        destination.parentFile?.mkdirs()
        val partialGz = File(destination.absolutePath + ".gz.part")
        val partial = File(destination.absolutePath + ".part")
        partialGz.delete()
        partial.delete()

        onProgress(0f, "Connecting to download server...", 0L, 0L)

        val ok = runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SpatialFlow-Android")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e(TAG, "Download of $url failed: HTTP ${response.code}")
                    lastLoadError = "Download failed: Server returned HTTP ${response.code} (${response.message})"
                    return@use false
                }
                val body = response.body
                if (body == null) {
                    lastLoadError = "Download failed: Empty server response"
                    return@use false
                }
                val totalCompressed = body.contentLength()
                var readCompressed = 0L

                // Step 1: High-throughput chunked download of compressed .gz
                body.byteStream().use { netIn ->
                    FileOutputStream(partialGz).use { fileOut ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val n = netIn.read(buffer)
                            if (n < 0) break
                            fileOut.write(buffer, 0, n)
                            readCompressed += n
                            val p = if (totalCompressed > 0) {
                                ((readCompressed.toFloat() / totalCompressed) * 0.80f).coerceIn(0f, 0.80f)
                            } else {
                                -1f
                            }
                            val mbDownloaded = readCompressed / (1024f * 1024f)
                            val status = if (totalCompressed > 0) {
                                val mbTotal = totalCompressed / (1024f * 1024f)
                                "Downloading TDLib engine (%.1f / %.1f MB)...".format(mbDownloaded, mbTotal)
                            } else {
                                "Downloading TDLib engine (%.1f MB)...".format(mbDownloaded)
                            }
                            onProgress(p, status, readCompressed, totalCompressed)
                        }
                    }
                }

                // Step 2: High-speed local decompression & SHA-256 verification
                onProgress(0.82f, "Decompressing native library...", readCompressed, totalCompressed)
                val digest = MessageDigest.getInstance("SHA-256")
                val estimatedUncompressed = totalCompressed * 4L
                var decompressedBytes = 0L

                GZIPInputStream(partialGz.inputStream().buffered(256 * 1024)).use { gunzip ->
                    FileOutputStream(partial).buffered(256 * 1024).use { output ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val n = gunzip.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            decompressedBytes += n
                            val decompP = if (estimatedUncompressed > 0) {
                                (0.82f + (decompressedBytes.toFloat() / estimatedUncompressed) * 0.13f).coerceIn(0.82f, 0.95f)
                            } else {
                                0.88f
                            }
                            val mbDecomp = decompressedBytes / (1024f * 1024f)
                            onProgress(decompP, "Decompressing library (%.1f MB extracted)...".format(mbDecomp), decompressedBytes, estimatedUncompressed)
                        }
                    }
                }
                partialGz.delete()

                onProgress(0.96f, "Verifying SHA-256 checksum...", totalCompressed, totalCompressed)
                val computedDigest = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = DIGESTS[abi]
                if (!computedDigest.equals(expected, ignoreCase = true)) {
                    Log.e(TAG, "Downloaded $url digest mismatch: expected $expected, got $computedDigest")
                    partial.delete()
                    lastLoadError = "Downloaded file corrupt (SHA-256 mismatch)"
                    TdStartTrace.step(context, "download-digest-failed", "got=$computedDigest")
                    return@use false
                }

                onProgress(0.98f, "Installing TDLib library...", totalCompressed, totalCompressed)
                if (destination.exists()) destination.delete()
                if (!partial.renameTo(destination)) {
                    Log.e(TAG, "Renaming partial download to $destination failed")
                    lastLoadError = "Finalizing library installation failed"
                    TdStartTrace.step(context, "download-rename-failed")
                    return@use false
                }

                cleanupStaleVersions(context)
                TdStartTrace.step(context, "download-ok", "${destination.length()} bytes")
                true
            }
        }.getOrElse { failure ->
            Log.e(TAG, "Downloading native library failed", failure)
            partialGz.delete()
            partial.delete()
            lastLoadError = "Download failed: ${failure.message ?: failure.javaClass.simpleName}"
            TdStartTrace.step(context, "download-exception", failure.javaClass.simpleName)
            false
        }

        if (!ok) return@withContext false

        onProgress(0.99f, "Loading TDLib engine...", 0L, 0L)
        val loaded = ensureLoaded(context)
        if (loaded) {
            onProgress(1f, "TDLib engine ready!", 0L, 0L)
        }
        loaded
    }

    private fun matchesDigest(file: File): Boolean {
        val expected = DIGESTS[abi] ?: return false
        val actual = runCatching {
            file.inputStream().use { stream ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }.getOrNull()
        return actual.equals(expected, ignoreCase = true)
    }

    private fun cleanupStaleVersions(context: Context) {
        val dir = File(context.filesDir, "tdlib-native")
        if (!dir.isDirectory) return
        val currentName = target(context).name
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(FILE_NAME) && file.name != currentName) {
                Log.d(TAG, "Removing stale native library: ${file.name}")
                file.delete()
            }
        }
    }
}
