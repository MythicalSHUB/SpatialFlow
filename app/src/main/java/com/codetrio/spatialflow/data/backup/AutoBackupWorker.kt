package com.codetrio.spatialflow.data.backup

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.codetrio.spatialflow.data.db.MusicDatabase
import com.codetrio.spatialflow.data.db.PlaylistSongEntity
import com.codetrio.spatialflow.util.FavoritesManager
import com.codetrio.spatialflow.util.SongDownloader
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Periodic local JSON backup worker mirroring [com.codetrio.spatialflow.data.cache.CacheAutoTrimWorker].
 * Shares [writeBackupJson] with `SettingsViewModel.exportBackupDirectToDefaultFolder` so manual
 * and scheduled backups stay byte-for-byte consistent.
 */
class AutoBackupWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val prefs = applicationContext.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("auto_backup_enabled", true)) {
                return@withContext Result.success()
            }
            val dest = writeBackupJson(applicationContext, prefs)
            Log.d(TAG, "Scheduled backup saved to ${dest.absolutePath}")
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Scheduled auto-backup failed: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "AutoBackupWorker"
        const val WORK_NAME = "spatialflow_periodic_auto_backup"

        fun resolveBackupsDir(context: Context): File {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "SpatialFlow/Backups"
            )
            return try {
                if (publicDir.exists() || publicDir.mkdirs()) {
                    if (publicDir.canWrite()) publicDir else fallbackDir(context)
                } else {
                    fallbackDir(context)
                }
            } catch (_: Exception) {
                fallbackDir(context)
            }
        }

        private fun fallbackDir(context: Context): File {
            val base = context.getExternalFilesDir("Backups") ?: File(context.filesDir, "Backups")
            if (!base.exists()) base.mkdirs()
            return base
        }

        suspend fun writeBackupJson(
            context: Context,
            prefs: SharedPreferences,
            includeSettings: Boolean = true,
            includeFavorites: Boolean = true,
            includePlaylists: Boolean = true,
            includeHistory: Boolean = true,
            includeDownloadsManifest: Boolean = true
        ): File = withContext(Dispatchers.IO) {
            val dir = resolveBackupsDir(context)
            val timeName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val destFile = File(dir, "spatialflow_backup_$timeName.json")

            val db = MusicDatabase.getDatabase(context)
            val playlistDao = db.playlistDao()

            val backupObject = JsonObject().apply {
                addProperty("version", 2)
                addProperty("timestamp", System.currentTimeMillis())
                addProperty("app_version", "1.0.0")
                addProperty("device", "${Build.MANUFACTURER} ${Build.MODEL}")

                if (includeSettings) {
                    val settingsObj = JsonObject()
                    prefs.all.forEach { (key, value) ->
                        when (value) {
                            is Boolean -> settingsObj.addProperty(key, value)
                            is Float -> settingsObj.addProperty(key, value)
                            is Int -> settingsObj.addProperty(key, value)
                            is Long -> settingsObj.addProperty(key, value)
                            is String -> settingsObj.addProperty(key, value)
                        }
                    }
                    add("settings", settingsObj)
                }

                if (includeFavorites) {
                    val favManager = FavoritesManager(context)
                    val favArray = JsonArray()
                    favManager.favoriteIds.forEach { favArray.add(it) }
                    add("favorites", favArray)
                }

                val gson = Gson()
                if (includePlaylists) {
                    val playlists = playlistDao.getAllPlaylists().first()
                    val playlistSongsList = mutableListOf<PlaylistSongEntity>()
                    playlists.forEach { playlist ->
                        playlistSongsList.addAll(playlistDao.getSongsForPlaylist(playlist.id).first())
                    }
                    add("playlists", gson.toJsonTree(playlists))
                    add("playlist_songs", gson.toJsonTree(playlistSongsList))
                }

                if (includeHistory) {
                    add("history", gson.toJsonTree(playlistDao.getAllHistoryEventsSync()))
                }

                if (includeDownloadsManifest) {
                    add("downloads_manifest", gson.toJsonTree(SongDownloader.getAllDownloadedSongs(context)))
                }
            }

            try {
                destFile.writeText(backupObject.toString())
                destFile
            } catch (e: Exception) {
                // Scoped storage on Android 11+ can block background writes to public Downloads
                val safeFile = File(fallbackDir(context), destFile.name)
                safeFile.writeText(backupObject.toString())
                safeFile
            }
        }

        fun schedule(
            context: Context,
            enabled: Boolean,
            freq: String,
            replaceExisting: Boolean = false
        ) {
            try {
                val wm = WorkManager.getInstance(context.applicationContext)
                if (!enabled) {
                    wm.cancelUniqueWork(WORK_NAME)
                    return
                }
                val intervalDays = when (freq.lowercase(Locale.ROOT)) {
                    "daily" -> 1L
                    "monthly" -> 30L
                    else -> 7L
                }
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(intervalDays, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                wm.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    if (replaceExisting) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule periodic auto-backup", e)
            }
        }
    }
}
