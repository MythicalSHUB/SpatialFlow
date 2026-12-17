package com.codetrio.spatialflow.update

import android.util.Log
import kotlin.math.max

object VersionUtils {
    private const val TAG = "VersionUtils"

    private data class ParsedVersion(
        val numbers: List<Int>,
        val prerelease: String?
    )

    private fun parse(raw: String): ParsedVersion {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("+")
            .substringBefore(" ")
            .trim()
        val basePart = cleaned.substringBefore("-")
        val prereleasePart = cleaned.substringAfter("-", "").trim().takeIf { it.isNotEmpty() }
        val numbers = basePart.split(".").map { segment ->
            segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        return ParsedVersion(numbers, prereleasePart)
    }

    private fun comparePrerelease(remote: String, local: String): Int {
        val remoteTokens = remote.split(".", "-")
        val localTokens = local.split(".", "-")
        val len = max(remoteTokens.size, localTokens.size)
        for (i in 0 until len) {
            val r = remoteTokens.getOrNull(i) ?: return -1
            val l = localTokens.getOrNull(i) ?: return 1
            val rNum = r.toIntOrNull()
            val lNum = l.toIntOrNull()
            val cmp = when {
                rNum != null && lNum != null -> rNum.compareTo(lNum)
                rNum != null -> -1 // Numeric identifiers have lower precedence than non-numeric
                lNum != null -> 1
                else -> r.compareTo(l, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    @JvmStatic
    fun isNewer(remoteVersion: String, localVersion: String): Boolean {
        return try {
            val remote = parse(remoteVersion)
            val local = parse(localVersion)

            val maxLength = max(remote.numbers.size, local.numbers.size)
            for (i in 0 until maxLength) {
                val remotePart = remote.numbers.getOrElse(i) { 0 }
                val localPart = local.numbers.getOrElse(i) { 0 }
                if (remotePart != localPart) {
                    return remotePart > localPart
                }
            }

            when {
                remote.prerelease == null && local.prerelease != null -> true
                remote.prerelease != null && local.prerelease == null -> false
                remote.prerelease != null && local.prerelease != null ->
                    comparePrerelease(remote.prerelease, local.prerelease) > 0
                else -> false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error comparing versions", e)
            false
        }
    }
}
