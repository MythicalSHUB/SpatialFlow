package com.codetrio.spatialflow.data.innertube

import android.os.SystemClock
import android.util.Log

object BitChordCompat {
    var nowMs: () -> Long = { SystemClock.elapsedRealtime() }
}

object AppTrackLog {
    fun d(tag: String, message: String, about: String? = null) {
        Log.d(tag, if (about != null) "[$about] $message" else message)
    }
    fun i(tag: String, message: String, about: String? = null) {
        Log.i(tag, if (about != null) "[$about] $message" else message)
    }
    fun w(tag: String, message: String, about: String? = null) {
        Log.w(tag, if (about != null) "[$about] $message" else message)
    }
    fun e(tag: String, message: String, error: Throwable? = null, about: String? = null) {
        Log.e(tag, if (about != null) "[$about] $message" else message, error)
    }
}

