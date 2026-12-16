package com.codetrio.spatialflow.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.codetrio.spatialflow.util.SongDownloader

/**
 * Handles user interaction actions (Pause, Resume, Cancel) from download notifications.
 */
class DownloadNotificationReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "DownloadReceiver"
        const val ACTION_PAUSE_DOWNLOAD = "com.codetrio.spatialflow.ACTION_PAUSE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "com.codetrio.spatialflow.ACTION_RESUME_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.codetrio.spatialflow.ACTION_CANCEL_DOWNLOAD"
        const val EXTRA_VIDEO_ID = "extra_video_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val videoId = intent.getStringExtra(EXTRA_VIDEO_ID) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)

        Log.d(TAG, "onReceive action=$action for videoId=$videoId notificationId=$notificationId")
        when (action) {
            ACTION_PAUSE_DOWNLOAD -> {
                SongDownloader.pauseDownload(context, videoId)
            }
            ACTION_RESUME_DOWNLOAD -> {
                SongDownloader.resumeDownload(context, videoId)
            }
            ACTION_CANCEL_DOWNLOAD -> {
                SongDownloader.cancelDownload(context, videoId)
            }
        }
    }
}

