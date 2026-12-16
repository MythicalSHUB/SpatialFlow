package com.codetrio.spatialflow.domain.error

sealed interface DataError : Error {
    enum class Network : DataError {
        BAD_REQUEST,
        REQUEST_TIMEOUT,
        UNAUTHORIZED,
        FORBIDDEN,
        NOT_FOUND,
        CONFLICT,
        TOO_MANY_REQUESTS,
        NO_INTERNET,
        PAYLOAD_TOO_LARGE,
        SERVER_ERROR,
        SERVICE_UNAVAILABLE,
        SERIALIZATION,
        UNKNOWN
    }

    enum class Local : DataError {
        DISK_FULL,
        NOT_FOUND,
        UNKNOWN
    }

    enum class Media : DataError {
        NOT_FOUND,
        GEO_BLOCKED,
        CIPHER_FAILED,
        FORMAT_UNAVAILABLE,
        UNKNOWN
    }

    enum class Playback : DataError {
        DECODER_INIT_FAILED,
        SOURCE_UNREACHABLE,
        BEHIND_LIVE_WINDOW,
        UNKNOWN
    }
}
