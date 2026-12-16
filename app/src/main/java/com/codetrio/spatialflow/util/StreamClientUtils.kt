package com.codetrio.spatialflow.util

import okhttp3.Request

/**
 * Shared utility for attaching the correct User-Agent, Origin, and Referer headers
 * to audio streaming requests based on the client query parameter (`c`) in GoogleVideo URLs
 * to prevent HTTP 403 Forbidden.
 */
object StreamClientUtils {

    const val USER_AGENT_ANDROID_VR =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

    // Maintained upstream client profiles synced from MetrolistGroup/innertubex (YouTubeClient.kt)
    const val USER_AGENT_ANDROID =
        "com.google.android.youtube/21.26.364 (Linux; U; Android 11) gzip"

    const val USER_AGENT_IOS =
        "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    const val USER_AGENT_VISIONOS =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15"

    const val USER_AGENT_WEB_REMIX =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    const val USER_AGENT_WEB = USER_AGENT_WEB_REMIX

    const val USER_AGENT_MWEB =
        "Mozilla/5.0 (iPad; CPU OS 16_7_10 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1,gzip(gfe)"

    const val USER_AGENT_TVHTML5 =
        "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)"

    const val ORIGIN_YOUTUBE_MUSIC = "https://music.youtube.com"
    const val REFERER_YOUTUBE_MUSIC = "https://music.youtube.com/"
    const val ORIGIN_YOUTUBE = "https://www.youtube.com"
    const val REFERER_YOUTUBE = "https://www.youtube.com/"
    const val ORIGIN_YOUTUBE_MOBILE = "https://m.youtube.com"
    const val REFERER_YOUTUBE_MOBILE = "https://m.youtube.com/"
    const val REFERER_YOUTUBE_TV = "https://www.youtube.com/tv"

    fun applyRequestProfile(builder: Request.Builder, request: Request): Request.Builder {
        val url = request.url
        val host = url.host

        // Only profile googlevideo and YouTube streaming endpoints
        if (!host.contains("googlevideo.com") && !host.contains("youtube.com") && !host.contains("googleusercontent.com")) {
            if (request.header("User-Agent").isNullOrBlank()) {
                builder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            }
            return builder
        }

        val clientParam = url.queryParameter("c")?.uppercase() ?: ""

        when {
            clientParam.startsWith("ANDROID_VR") -> {
                builder.header("User-Agent", USER_AGENT_ANDROID_VR)
                builder.removeHeader("Origin")
                builder.removeHeader("Referer")
            }
            clientParam.startsWith("ANDROID") -> {
                builder.header("User-Agent", USER_AGENT_ANDROID)
                builder.removeHeader("Origin")
                builder.removeHeader("Referer")
            }
            clientParam.startsWith("IOS") -> {
                builder.header("User-Agent", USER_AGENT_IOS)
                builder.removeHeader("Origin")
                builder.removeHeader("Referer")
            }
            clientParam.startsWith("VISIONOS") -> {
                builder.header("User-Agent", USER_AGENT_VISIONOS)
                builder.removeHeader("Origin")
                builder.removeHeader("Referer")
            }
            clientParam.startsWith("TVHTML5") -> {
                builder.header("User-Agent", USER_AGENT_TVHTML5)
                builder.header("Origin", ORIGIN_YOUTUBE)
                builder.header("Referer", REFERER_YOUTUBE_TV)
            }
            clientParam == "MWEB" -> {
                builder.header("User-Agent", USER_AGENT_MWEB)
                builder.header("Origin", ORIGIN_YOUTUBE_MOBILE)
                builder.header("Referer", REFERER_YOUTUBE_MOBILE)
            }
            clientParam == "WEB_REMIX" -> {
                builder.header("User-Agent", USER_AGENT_WEB_REMIX)
                builder.header("Origin", ORIGIN_YOUTUBE_MUSIC)
                builder.header("Referer", REFERER_YOUTUBE_MUSIC)
            }
            clientParam == "WEB" -> {
                builder.header("User-Agent", USER_AGENT_WEB)
                builder.header("Origin", ORIGIN_YOUTUBE)
                builder.header("Referer", REFERER_YOUTUBE)
            }
            else -> {
                // Unknown or missing 'c' googlevideo requests MUST NOT send Origin/Referer!
                builder.header("User-Agent", USER_AGENT_ANDROID_VR)
                builder.removeHeader("Origin")
                builder.removeHeader("Referer")
            }
        }

        return builder
    }
}
