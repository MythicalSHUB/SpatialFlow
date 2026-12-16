package com.codetrio.spatialflow.discord

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.model.SongItem

class DiscordRPC(
    private val context: Context,
    private val accessToken: String,
) {
    companion object {
        private const val TAG = "DiscordRPC"
        private const val PAUSE_IMAGE_URL =
            "https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/72x72/23f8.png"
        private const val APP_ICON_URL =
            "https://raw.githubusercontent.com/MythicalSHUB/SpatialFlow/master/app/src/main/ic_launcher-playstore.png"
    }

    private var lastSongId: String? = null

    fun isRpcRunning(): Boolean = DiscordSocialPresenceClient.isStarted

    suspend fun stopActivity() {
        DiscordSocialPresenceClient.clearPresence(accessToken).getOrElse {
            Log.v(TAG, "clearPresence failed: ${it.message}")
        }
    }

    suspend fun closeRPC() {
        DiscordSocialPresenceClient.close().getOrElse {
            Log.v(TAG, "close failed: ${it.message}")
        }
    }

    suspend fun updateSong(
        song: SongItem,
        currentPlaybackTimeMillis: Long,
        isPaused: Boolean = false,
    ): Result<Unit> = runCatching {
        val songId = song.id.toString()
        if (lastSongId != songId) {
            DiscordAssetRegistrar.clearCache()
            lastSongId = songId
        }

        val prefs = context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
        val appName = context.getString(R.string.app_name)

        val activityName = appName
        val activityDetails = song.title.ifBlank { appName }.toDiscordText(maxLength = 128, fallback = appName)
        val activityState = song.artist.ifBlank { "Unknown Artist" }.toDiscordText(maxLength = 128, fallback = appName)

        val baseSongUrl = if (!song.videoId.isNullOrBlank()) {
            "https://music.youtube.com/watch?v=${song.videoId}"
        } else {
            "https://github.com/MythicalSHUB/SpatialFlow"
        }

        val showAlbumArt = prefs.getBoolean("discord_show_album_art", true)
        val largeImage = if (showAlbumArt) {
            song.thumbnailUrl
                ?: song.videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                ?: APP_ICON_URL
        } else {
            APP_ICON_URL
        }

        val smallImage = if (isPaused) {
            PAUSE_IMAGE_URL
        } else if (largeImage == APP_ICON_URL) {
            null
        } else {
            APP_ICON_URL
        }

        val largeText = (song.albumName ?: song.title).toDiscordText(maxLength = 128)
        val smallText = if (isPaused) "Paused" else "Playing on SpatialFlow"

        val buttons = resolveButtons(song, baseSongUrl)
        val activityType = DiscordActivityType.fromPreference(
            prefs.getString("discord_activity_type", "LISTENING") ?: "LISTENING",
        )
        val platform = DiscordActivityPlatform.fromPreference(
            prefs.getString("discord_platform", "android") ?: "android",
        )
        val status = DiscordOnlineStatus.fromPreference(
            prefs.getString("discord_online_status", "online") ?: "online",
        )

        val timestamps = buildTimestamps(
            song = song,
            currentPlaybackTimeMillis = currentPlaybackTimeMillis,
            isPaused = isPaused,
        )

        val activity = DiscordPresenceActivity(
            applicationId = BuildConfig.DISCORD_APPLICATION_ID_LONG,
            name = activityName.toDiscordText(maxLength = 128, fallback = appName),
            type = activityType,
            details = activityDetails,
            state = activityState,
            detailsUrl = baseSongUrl.toDiscordUrl(),
            assets = DiscordPresenceAssets(
                largeImage = largeImage.toDiscordUrl(),
                largeText = largeText,
                largeUrl = largeImage.toDiscordUrl(),
                smallImage = smallImage.toDiscordUrl(),
                smallText = smallText.toDiscordText(maxLength = 128),
                smallUrl = baseSongUrl.toDiscordUrl(),
            ),
            buttons = buttons,
            timestamps = timestamps,
            statusDisplayType = DiscordStatusDisplayType.State,
            supportedPlatforms = platform,
            onlineStatus = status,
        )

        DiscordSocialPresenceClient.updatePresence(
            accessToken = accessToken,
            activity = activity,
        ).getOrThrow()

        Log.i(TAG, "Updated Discord presence via Gateway: details=$activityDetails state=$activityState")
    }

    private fun resolveButtons(song: SongItem, songUrl: String): List<DiscordPresenceButton> {
        val prefs = context.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
        val button1Enabled = prefs.getBoolean("discord_button1_enabled", true)
        val button1Label = prefs.getString("discord_button1_label", "Listen on YouTube Music") ?: "Listen on YouTube Music"

        val button2Enabled = prefs.getBoolean("discord_button2_enabled", true)
        val button2Label = prefs.getString("discord_button2_label", "SpatialFlow") ?: "SpatialFlow"
        val button2Url = prefs.getString("discord_button2_url", "https://github.com/MythicalSHUB/SpatialFlow") ?: "https://github.com/MythicalSHUB/SpatialFlow"

        return buildList {
            if (button1Enabled && button1Label.isNotBlank() && songUrl.isNotBlank()) {
                add(DiscordPresenceButton(button1Label.toButtonLabel(), songUrl))
            }
            if (button2Enabled && button2Label.isNotBlank() && button2Url.isNotBlank()) {
                add(DiscordPresenceButton(button2Label.toButtonLabel(), button2Url))
            }
        }.take(2)
    }

    private fun buildTimestamps(
        song: SongItem,
        currentPlaybackTimeMillis: Long,
        isPaused: Boolean,
    ): DiscordPresenceTimestamps {
        if (isPaused) {
            val pausedStartMs = System.currentTimeMillis() - currentPlaybackTimeMillis.coerceAtLeast(0L)
            return DiscordPresenceTimestamps(
                startEpochSeconds = pausedStartMs / 1000L,
            )
        }

        val durationMs = song.duration
        if (durationMs <= 0L) {
            return DiscordPresenceTimestamps()
        }

        val startMs = System.currentTimeMillis() - currentPlaybackTimeMillis.coerceAtLeast(0L)
        return DiscordPresenceTimestamps(
            startEpochSeconds = startMs / 1000L,
            endEpochSeconds = (startMs + durationMs) / 1000L,
        )
    }

    private fun String?.toDiscordText(maxLength: Int, fallback: String? = null): String? {
        val value = this?.trim().orEmpty().ifBlank { fallback?.trim().orEmpty() }
        if (value.isBlank()) return null
        return if (value.length > maxLength) value.take(maxLength - 1) + "…" else value
    }

    private fun String?.toDiscordUrl(): String? {
        val value = this?.trim().orEmpty()
        if (value.isBlank()) return null
        return if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
            value
        } else null
    }

    private fun String.toButtonLabel(): String {
        val trimmed = trim()
        return if (trimmed.length > 32) trimmed.take(31) + "…" else trimmed
    }
}
