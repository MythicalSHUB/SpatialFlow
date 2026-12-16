package com.codetrio.spatialflow.data.repository

import android.content.Context
import com.codetrio.spatialflow.data.innertube.YouTubeMusic
import com.codetrio.spatialflow.domain.error.DataError
import com.codetrio.spatialflow.domain.error.Result
import com.codetrio.spatialflow.domain.repository.StreamRepository
import com.metrolist.innertubex.InnerTubeHttpException
import kotlinx.coroutines.CancellationException

class InnerTubeStreamRepository(
    private val context: Context? = null
) : StreamRepository {
    override suspend fun getStreamUrl(
        videoId: String,
        forceHighQuality: Boolean,
        title: String?,
        artist: String?,
        isrc: String?,
        overridePreferOpus: Boolean?,
        isRetry: Boolean,
        durationMs: Long?
    ): Result<String, DataError.Network> {
        return try {
            val result = YouTubeMusic.getStreamUrl(
                videoId = videoId,
                forceHighQuality = forceHighQuality,
                title = title,
                artist = artist,
                isrc = isrc,
                overridePreferOpus = overridePreferOpus,
                isRetry = isRetry,
                durationMs = durationMs
            )
            val url = result.getOrNull()
            if (url != null) {
                Result.Success(url)
            } else {
                val (httpCode, errMsg) = YouTubeMusic.getLastStreamError(videoId) ?: (null to result.exceptionOrNull()?.message)
                val mapped = mapStreamFailure(httpCode, errMsg)
                android.util.Log.w("InnerTubeStreamRepo", "[PLAYBACK_STEP] StreamRepository FAILED videoId=$videoId mapped=$mapped http=$httpCode err=$errMsg")
                Result.Error(mapped)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val httpCode = (e as? InnerTubeHttpException)?.status?.value
            val mapped = mapStreamFailure(httpCode, e.message)
            android.util.Log.e("InnerTubeStreamRepo", "[PLAYBACK_STEP] StreamRepository EXCEPTION videoId=$videoId mapped=$mapped: ${e.message}", e)
            Result.Error(mapped)
        }
    }

    private fun mapStreamFailure(httpCode: Int?, message: String?): DataError.Network {
        when (httpCode) {
            400 -> return DataError.Network.BAD_REQUEST
            401 -> return DataError.Network.UNAUTHORIZED
            403 -> return DataError.Network.FORBIDDEN
            404 -> return DataError.Network.NOT_FOUND
            408 -> return DataError.Network.REQUEST_TIMEOUT
            429 -> return DataError.Network.TOO_MANY_REQUESTS
            in 500..502, in 504..599 -> return DataError.Network.SERVER_ERROR
            503 -> return DataError.Network.SERVICE_UNAVAILABLE
        }
        val lower = message.orEmpty().lowercase()
        return when {
            lower.contains("timeout") -> DataError.Network.REQUEST_TIMEOUT
            lower.contains("unknownhost") || lower.contains("failed to connect") || lower.contains("no address") -> DataError.Network.NO_INTERNET
            lower.contains("http 403") -> DataError.Network.FORBIDDEN
            lower.contains("http 429") -> DataError.Network.TOO_MANY_REQUESTS
            lower.contains("http 400") -> DataError.Network.BAD_REQUEST
            else -> DataError.Network.UNKNOWN
        }
    }

    override suspend fun getPlaybackPosition(videoId: String): Result<Long, DataError.Network> {
        return try {
            val result = YouTubeMusic.getPlaybackPosition(videoId)
            val pos = result.getOrNull()
            if (pos != null) {
                Result.Success(pos)
            } else {
                Result.Error(DataError.Network.NOT_FOUND)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.Error(DataError.Network.UNKNOWN)
        }
    }
}
