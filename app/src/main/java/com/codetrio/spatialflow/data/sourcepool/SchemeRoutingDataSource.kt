package com.codetrio.spatialflow.data.sourcepool

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.codetrio.spatialflow.data.deezer.DeezerDecryptingDataSource
import com.codetrio.spatialflow.data.tidal.TidalProgressiveDashDataSource
import com.codetrio.spatialflow.telegram.TelegramDataSource
import okhttp3.OkHttpClient

import androidx.media3.datasource.TransferListener
import java.util.Locale

@OptIn(UnstableApi::class)
class SchemeRoutingDataSource(
    private val directFactory: DataSource.Factory,
    private val cachedFactory: DataSource.Factory,
    private val deezerFactory: DataSource.Factory,
    private val tidalDashFactory: DataSource.Factory,
    private val telegramFactory: DataSource.Factory = TelegramDataSource.Factory(),
    private val innertubeResolver: ((videoId: String) -> Uri?)? = null
) : DataSource {

    private val transferListeners = mutableListOf<TransferListener>()
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners += transferListener
        delegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase(Locale.US)
        val effectiveSpec = if (scheme == "innertube") {
            val rawId = dataSpec.uri.host?.takeIf { it.isNotBlank() }
                ?: dataSpec.uri.schemeSpecificPart.removePrefix("//").substringBefore('?').substringBefore('/')
            val resolved = innertubeResolver?.invoke(rawId)
            if (resolved != null) {
                dataSpec.buildUpon().setUri(resolved).build()
            } else {
                dataSpec
            }
        } else {
            dataSpec
        }
        val effectiveScheme = effectiveSpec.uri.scheme?.lowercase(Locale.US)
        val selectedFactory = when {
            effectiveScheme == "content" || effectiveScheme == "file" || effectiveScheme == "android.resource" -> directFactory
            effectiveScheme == "deezer" -> deezerFactory
            effectiveScheme == "tidal-dash" -> tidalDashFactory
            effectiveScheme == "telegram" -> telegramFactory
            effectiveScheme == "http" || effectiveScheme == "https" -> cachedFactory
            else -> directFactory
        }
        val selectedDataSource = selectedFactory.createDataSource()
        transferListeners.forEach(selectedDataSource::addTransferListener)
        delegate = selectedDataSource
        return selectedDataSource.open(effectiveSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate?.read(buffer, offset, length) ?: -1

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        delegate?.close()
        delegate = null
    }

    class Factory(
        private val directFactory: DataSource.Factory,
        private val cachedFactory: DataSource.Factory,
        private val deezerFactory: DataSource.Factory,
        private val tidalDashFactory: DataSource.Factory,
        private val telegramFactory: DataSource.Factory = TelegramDataSource.Factory(),
        var innertubeResolver: ((videoId: String) -> Uri?)? = null
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return SchemeRoutingDataSource(
                directFactory = directFactory,
                cachedFactory = cachedFactory,
                deezerFactory = deezerFactory,
                tidalDashFactory = tidalDashFactory,
                telegramFactory = telegramFactory,
                innertubeResolver = innertubeResolver
            )
        }
    }
}
