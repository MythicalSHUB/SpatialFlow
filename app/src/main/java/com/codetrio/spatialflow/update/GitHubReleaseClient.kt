package com.codetrio.spatialflow.update

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GitHubReleaseClient(private val owner: String, private val repo: String) {

    companion object {
        private const val TAG = "GitHubReleaseClient"
    }

    val latestRelease: ReleaseInfo?
        get() = fetchLatestRelease()

    fun fetchLatestRelease(): ReleaseInfo? {
        var connection: HttpURLConnection? = null
        try {
            val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "SpatialFlow-UpdateChecker")
                setRequestProperty("Accept", "application/vnd.github+json")
                connectTimeout = 10000
                readTimeout = 10000
            }

            val responseCode = connection.responseCode
            if (responseCode == 200) {
                val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(responseText)
                val tagName = json.optString("tag_name", "")
                val body = json.optString("body", "")
                val assets = json.optJSONArray("assets") ?: JSONArray()

                val assetNames = mutableMapOf<String, String>()
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    val downloadUrl = asset.optString("browser_download_url", "")
                    if (name.isNotBlank() && downloadUrl.isNotBlank()) {
                        assetNames[name] = downloadUrl
                    }
                }

                val apkUrl = resolveApkUrl(assetNames)
                val checksumUrl = assetNames["checksum.txt"]

                if (tagName.isNotBlank() && apkUrl != null) {
                    return ReleaseInfo(tagName, body, apkUrl, checksumUrl)
                }
                Log.w(TAG, "Latest release '$tagName' has no APK assets yet; skipping prompt")
                return null
            } else if (responseCode == 404) {
                Log.w(TAG, "No published GitHub release found (404)")
                return null
            } else {
                Log.w(TAG, "GitHub API returned code $responseCode, using web redirect fallback")
                return fetchLatestReleaseViaRedirect()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch latest release from API, trying fallback", e)
            return fetchLatestReleaseViaRedirect()
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchLatestReleaseViaRedirect(): ReleaseInfo? {
        var conn: HttpURLConnection? = null
        return try {
            val webUrl = "https://github.com/$owner/$repo/releases/latest"
            conn = (URL(webUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "SpatialFlow-UpdateChecker")
            }

            val location = conn.getHeaderField("Location")
            val tag = location
                ?.takeIf { it.contains("/releases/tag/") }
                ?.substringAfterLast("/releases/tag/")
                ?.substringBefore("?")
                ?.substringBefore("#")
                ?.trim()

            if (!tag.isNullOrBlank()) {
                val primaryAbi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
                val apkUrl = "https://github.com/$owner/$repo/releases/download/$tag/app-$primaryAbi-release.apk"
                ReleaseInfo(tag, "New update available ($tag)", apkUrl, null)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Fallback release check failed", e)
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun resolveApkUrl(assetNames: Map<String, String>): String? {
        val supportedAbis = android.os.Build.SUPPORTED_ABIS

        // 1. Exact ABI match from Gradle splits: app-$abi-release.apk
        for (abi in supportedAbis) {
            val targetName = "app-$abi-release.apk"
            if (assetNames.containsKey(targetName)) {
                return assetNames[targetName]
            }
        }

        // 2. Exact universal or legacy release names
        assetNames["app-universal-release.apk"]?.let { return it }
        assetNames["app-release.apk"]?.let { return it }

        // 3. Flexible ABI match (e.g. SpatialFlow-arm64-v8a.apk)
        for (abi in supportedAbis) {
            val match = assetNames.entries.firstOrNull { (name, _) ->
                name.endsWith(".apk", ignoreCase = true) && name.contains(abi, ignoreCase = true)
            }
            if (match != null) {
                return match.value
            }
        }

        // 4. Universal / release keyword match
        val universal = assetNames.entries.firstOrNull { (name, _) ->
            name.endsWith(".apk", ignoreCase = true) && (name.contains("universal", ignoreCase = true) || name.contains("release", ignoreCase = true))
        }
        if (universal != null) {
            return universal.value
        }

        // 5. Fallback: Any APK asset in the release
        return assetNames.entries.firstOrNull { (name, _) ->
            name.endsWith(".apk", ignoreCase = true)
        }?.value
    }

    fun getAllReleases(): List<ReleaseInfo> {
        val releases = ArrayList<ReleaseInfo>()
        var connection: HttpURLConnection? = null
        try {
            val apiUrl = "https://api.github.com/repos/$owner/$repo/releases"
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "SpatialFlow-UpdateChecker")
                setRequestProperty("Accept", "application/vnd.github+json")
                connectTimeout = 10000
                readTimeout = 10000
            }

            val responseCode = connection.responseCode
            if (responseCode == 200) {
                val responseText = connection.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(responseText)
                for (j in 0 until jsonArray.length()) {
                    val json = jsonArray.getJSONObject(j)
                    if (json.optBoolean("draft", false)) continue
                    val tagName = json.optString("tag_name", "")
                    if (tagName.isBlank()) continue
                    val body = json.optString("body", "")
                    val assets = json.optJSONArray("assets")

                    var apkUrl: String? = null
                    var checksumUrl: String? = null

                    if (assets != null) {
                        val assetNames = mutableMapOf<String, String>()
                        for (i in 0 until assets.length()) {
                            val asset = assets.getJSONObject(i)
                            val name = asset.optString("name", "")
                            val downloadUrl = asset.optString("browser_download_url", "")
                            if (name.isNotBlank() && downloadUrl.isNotBlank()) {
                                assetNames[name] = downloadUrl
                            }
                        }

                        apkUrl = resolveApkUrl(assetNames)
                        checksumUrl = assetNames["checksum.txt"]
                    }
                    releases.add(ReleaseInfo(tagName, body, apkUrl, checksumUrl))
                }
            } else {
                Log.e(TAG, "GitHub API returned code: $responseCode")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch all releases", e)
        } finally {
            connection?.disconnect()
        }
        return releases
    }

    class ReleaseInfo(
        @JvmField val tagName: String,
        @JvmField val changelog: String?,
        @JvmField val apkUrl: String?,
        @JvmField val checksumUrl: String?
    )
}
