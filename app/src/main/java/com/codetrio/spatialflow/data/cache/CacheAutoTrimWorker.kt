package com.codetrio.spatialflow.data.cache

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.codetrio.spatialflow.SpatialFlowApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Periodic background worker that trims oversized or stale caches automatically
 * so cache bloat never degrades UI or playback responsiveness.
 */
class CacheAutoTrimWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val reclaimed = SpatialFlowApplication.instance.localCacheDataSource.autoTrimIfNeeded()
            Log.d(TAG, "Periodic cache auto-trim completed (reclaimed $reclaimed bytes)")
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Periodic cache auto-trim failed: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "CacheAutoTrimWorker"
        const val WORK_NAME = "spatialflow_periodic_cache_auto_trim"

        fun schedulePeriodicTrim(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()

                val request = PeriodicWorkRequestBuilder<CacheAutoTrimWorker>(24, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
                Log.d(TAG, "Scheduled 24h periodic cache auto-trim")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule periodic cache auto-trim", e)
            }
        }
    }
}
