package com.codetrio.spatialflow.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Centralized high-performance Ktor HttpClient Factory and Provider.
 * Shares [NetworkHub.apiClient] for unified connection pooling, HTTP/2 multiplexing,
 * DNS caching, and JSON configuration across all network calls.
 */
object KtorClientProvider {

    val defaultJson: Json
        get() = NetworkHub.defaultJson

    /**
     * Reusable, thread-safe Ktor HttpClient instance sharing [NetworkHub.apiClient].
     */
    val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                preconfigured = NetworkHub.apiClient
            }

            install(ContentNegotiation) {
                json(defaultJson)
            }

            install(ContentEncoding) {
                gzip()
                deflate()
            }

            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 25_000
                socketTimeoutMillis = 25_000
            }

            install(HttpRequestRetry) {
                maxRetries = 2
                retryIf { _, response ->
                    response.status.value in 500..599
                }
                exponentialDelay(base = 2.0, maxDelayMs = 4000)
            }

            expectSuccess = false
        }
    }
}
