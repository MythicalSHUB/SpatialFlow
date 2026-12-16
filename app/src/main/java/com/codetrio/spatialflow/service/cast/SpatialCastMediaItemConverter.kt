package com.codetrio.spatialflow.service.cast

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.codetrio.spatialflow.model.SongItem
import com.google.android.gms.cast.MediaQueueItem
import java.util.Locale

/**
 * Custom [MediaItemConverter] for SpatialFlow that normalizes app-internal stream schemes
 * and artwork URIs into Cast-compatible HTTP/HTTPS resources before delegating to
 * Media3's [DefaultMediaItemConverter].
 */
@OptIn(UnstableApi::class)
class SpatialCastMediaItemConverter(
    private val resolvedStreamUriProvider: (mediaId: String) -> Uri? = { null },
    private val resolvedArtworkUriProvider: (mediaId: String) -> Uri? = { null }
) : MediaItemConverter {

    private val delegate = DefaultMediaItemConverter()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val normalizedItem = normalizeForCast(mediaItem)
        return delegate.toMediaQueueItem(normalizedItem)
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        return delegate.toMediaItem(mediaQueueItem)
    }

    internal data class ResolvedCastMedia(
        val streamUri: String?,
        val mimeType: String,
        val artworkUri: String?,
        val clearArtworkData: Boolean,
        val mediaType: Int
    )

    internal fun normalizeForCast(mediaItem: MediaItem): MediaItem {
        val localConfig = mediaItem.localConfiguration
        val rawUri = localConfig?.uri
        val currentArtwork = mediaItem.mediaMetadata.artworkUri
        val explicitMediaType = mediaItem.mediaMetadata.mediaType
        val isVideoHint = explicitMediaType == MediaMetadata.MEDIA_TYPE_VIDEO ||
            explicitMediaType == MediaMetadata.MEDIA_TYPE_MOVIE ||
            isVideoOrHlsMime(localConfig?.mimeType)

        val resolved = resolveCastParameters(
            rawStreamUri = rawUri?.toString(),
            resolvedStreamUri = if (isCastableUri(rawUri)) {
                null
            } else {
                resolvedStreamUriProvider(mediaItem.mediaId)?.toString()
            },
            explicitMimeType = localConfig?.mimeType,
            rawArtworkUri = currentArtwork?.toString(),
            resolvedArtworkUri = if (isCastableUri(currentArtwork)) {
                null
            } else {
                resolvedArtworkUriProvider(mediaItem.mediaId)?.toString()
            },
            hasArtworkData = mediaItem.mediaMetadata.artworkData != null,
            explicitMediaType = explicitMediaType,
            isVideoHint = isVideoHint,
            artworkEnhancer = SongItem::enhanceThumbnailUrl
        )

        val effectiveUri = resolved.streamUri?.takeIf { it.isNotBlank() }?.toUri() ?: rawUri
        val remoteArtwork = resolved.artworkUri?.takeIf { it.isNotBlank() }?.toUri()

        val updatedMetadataBuilder = mediaItem.mediaMetadata.buildUpon()
            .setMediaType(resolved.mediaType)
            .setArtworkUri(remoteArtwork)

        // DefaultMediaItemConverter serializes localConfiguration directly without raw artworkData bytes
        if (resolved.clearArtworkData) {
            updatedMetadataBuilder.setArtworkData(null, null)
        }

        val builder = mediaItem.buildUpon()
            .setMediaMetadata(updatedMetadataBuilder.build())

        if (effectiveUri != null) {
            builder.setUri(effectiveUri)
        }
        builder.setMimeType(resolved.mimeType)

        return builder.build()
    }

    companion object {
        private val SCHEME_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

        fun isCastableScheme(scheme: String?): Boolean {
            val normalized = scheme?.trim()?.lowercase(Locale.ROOT) ?: return false
            return normalized == "http" || normalized == "https"
        }

        fun isCastableUriString(uriString: String?): Boolean {
            val trimmed = uriString?.trim().orEmpty()
            if (trimmed.isEmpty()) return false
            val scheme = SCHEME_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
            return isCastableScheme(scheme)
        }

        fun isCastableUri(uri: Uri?): Boolean = isCastableScheme(uri?.scheme)

        fun isVideoOrHlsMime(mimeType: String?): Boolean {
            if (mimeType.isNullOrBlank()) return false
            return MimeTypes.isVideo(mimeType) || mimeType.equals(MimeTypes.APPLICATION_M3U8, ignoreCase = true)
        }

        fun inferAudioMimeType(uriString: String?): String {
            val raw = uriString?.lowercase(Locale.ROOT).orEmpty()
            return when {
                raw.contains("mime=audio/webm") || raw.contains("mime=audio%2fwebm") ||
                    raw.contains(".webm") || raw.contains("itag=251") ||
                    raw.contains("itag=250") || raw.contains("itag=249") -> MimeTypes.AUDIO_WEBM
                raw.contains(".flac") || raw.contains("audio/flac") -> MimeTypes.AUDIO_FLAC
                raw.contains(".mp3") || raw.contains("audio/mpeg") -> MimeTypes.AUDIO_MPEG
                raw.contains(".opus") || raw.contains("audio/opus") -> MimeTypes.AUDIO_OPUS
                raw.contains(".ogg") || raw.contains("audio/ogg") -> MimeTypes.AUDIO_OGG
                raw.contains(".wav") || raw.contains("audio/wav") -> MimeTypes.AUDIO_WAV
                else -> MimeTypes.AUDIO_MP4
            }
        }

        fun inferCastMimeType(uriString: String?, isVideoHint: Boolean = false): String {
            val raw = uriString?.lowercase(Locale.ROOT).orEmpty()
            return when {
                raw.contains(".m3u8") || raw.contains("mime=application/x-mpegurl") ||
                    raw.contains("mime=application%2fx-mpegurl") ||
                    raw.contains("application/vnd.apple.mpegurl") -> MimeTypes.APPLICATION_M3U8
                raw.contains("mime=video/webm") || raw.contains("mime=video%2fwebm") ||
                    (isVideoHint && raw.contains(".webm")) -> MimeTypes.VIDEO_WEBM
                raw.contains("mime=video/mp4") || raw.contains("mime=video%2fmp4") ||
                    raw.contains("itag=18") || raw.contains("itag=22") ||
                    (isVideoHint && raw.contains(".mp4")) -> MimeTypes.VIDEO_MP4
                isVideoHint -> MimeTypes.VIDEO_MP4
                else -> inferAudioMimeType(uriString)
            }
        }

        fun inferAudioMimeType(uri: Uri?): String = inferAudioMimeType(uri?.toString())

        internal fun resolveCastParameters(
            rawStreamUri: String?,
            resolvedStreamUri: String?,
            explicitMimeType: String?,
            rawArtworkUri: String?,
            resolvedArtworkUri: String?,
            hasArtworkData: Boolean,
            explicitMediaType: Int? = null,
            isVideoHint: Boolean = false,
            artworkEnhancer: (String) -> String = { it }
        ): ResolvedCastMedia {
            val effectiveStreamUri = when {
                isCastableUriString(rawStreamUri) -> rawStreamUri
                isCastableUriString(resolvedStreamUri) -> resolvedStreamUri
                else -> rawStreamUri
            }
            val effectiveMime = explicitMimeType?.takeIf { it.isNotBlank() }
                ?: inferCastMimeType(effectiveStreamUri, isVideoHint = isVideoHint)
            val resolvedMediaType = when {
                explicitMediaType != null -> explicitMediaType
                isVideoHint || isVideoOrHlsMime(effectiveMime) -> MediaMetadata.MEDIA_TYPE_VIDEO
                else -> MediaMetadata.MEDIA_TYPE_MUSIC
            }
            val candidateArtwork = when {
                isCastableUriString(rawArtworkUri) -> rawArtworkUri
                isCastableUriString(resolvedArtworkUri) -> resolvedArtworkUri
                else -> null
            }
            val enhancedArtwork = candidateArtwork?.let(artworkEnhancer)
            return ResolvedCastMedia(
                streamUri = effectiveStreamUri,
                mimeType = effectiveMime,
                artworkUri = enhancedArtwork,
                clearArtworkData = enhancedArtwork == null && hasArtworkData,
                mediaType = resolvedMediaType
            )
        }
    }
}
