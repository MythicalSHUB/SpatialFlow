package com.codetrio.spatialflow.ui.library.recap.story.data

import kotlin.math.abs

/**
 * Personalized copy bundle rendered across Scenes 4, 5, 6, 7, 8, 9, 10, and 11.
 * Generated deterministically from each user's listening fingerprint so live playback
 * and 1080p60 MP4 export match 1:1 while every listener gets distinct, authentic phrasing.
 */
data class RecapCopyBundle(
    val wallCaption: String,
    val statementLeadHeadline: String,
    val supportingLine: String,
    val cardsOutroHeadline: String,
    val crewIntroHeadline: String,
    val crewCaption: String,
    val legendCaption: String,
    val highlightMomentCaption: String
)

object RecapCopyGenerator {

    fun generate(
        year: Int,
        userHandle: String,
        topArtistName: String,
        secondArtistName: String,
        topTrackTitle: String,
        topTrackPlayCount: Int,
        topMood: String,
        personalityTitle: String,
        totalMinutes: Long,
        totalPlays: Int,
        peakHour: Int,
        listeningStreakDays: Int,
        longestSessionMinutes: Long
    ): RecapCopyBundle {
        val safeMinutes = totalMinutes.coerceAtLeast(1L)
        val safePlays = totalPlays.coerceAtLeast(1)
        val safeTrackPlays = topTrackPlayCount.coerceAtLeast(1)
        val safeStreak = listeningStreakDays.coerceAtLeast(1)
        val safeSession = longestSessionMinutes.coerceAtLeast(1L)
        val formattedMinutes = String.format("%,d", safeMinutes)
        val formattedPlays = String.format("%,d", safePlays)
        val hourVibe = hourLabel(peakHour)
        val cleanArtist = shortLabel(topArtistName, maxChars = 18, fallback = "your #1")
        val cleanTrack = shortLabel(topTrackTitle, maxChars = 22, fallback = "your top track")
        val cleanMood = shortLabel(topMood.ifBlank { personalityTitle }, maxChars = 18, fallback = "late-night")
            .lowercase()

        // Stable FNV-like fingerprint across the user's unique listening profile
        val seed = computeSeed(
            year,
            userHandle,
            topArtistName,
            secondArtistName,
            topTrackTitle,
            safeMinutes,
            safePlays,
            peakHour,
            cleanMood,
            safeStreak
        )

        val wallOptions = listOf(
            "Your queue, your sound",
            "Every spin, your story",
            "No shuffle like yours",
            "Your $hourVibe mix",
            "Pure $hourVibe energy",
            "Always back to $cleanTrack",
            "Built for $cleanArtist",
            "Zero-skip favorites"
        )

        val statementLeadOptions = listOf(
            "Locked on repeat",
            "Nothing hit harder",
            "All roads led here",
            "Your #1 replay",
            "Endless loop $year",
            "Couldn't skip this",
            "Peak $hourVibe track"
        )

        val supportingOptions = listOf(
            "$formattedMinutes min · $formattedPlays plays",
            "$safeStreak-day $hourVibe streak",
            "$safeSession min nonstop flow",
            "$formattedPlays $hourVibe plays",
            "$formattedMinutes min with $cleanArtist",
            "Peak hours: $hourVibe"
        )

        val cardsOutroOptions = listOf(
            "Then came #1",
            "Wait for #1",
            "Still not over this",
            "Loudest one last",
            "This hit different",
            "No contest at #1"
        )

        val crewIntroOptions = listOf(
            "Who ran your queue?",
            "Your core rotation",
            "Most-played voices",
            "Your top lineup",
            "Who owned your sound?"
        )

        val crewCaptionOptions = listOf(
            "Always in your queue",
            "On repeat all $year",
            "Permanent rotation",
            "Zero-skip regular",
            "Daily staple"
        )

        val legendCaptionOptions = listOf(
            "Unmatched all year",
            "Your #1 artist",
            "Permanent top spot",
            "Ran your whole $year",
            "Undeniable #1"
        )

        val highlightOptions = listOf(
            "$cleanTrack · $safeTrackPlays plays",
            "Nonstop $cleanTrack",
            "Peak $hourVibe anthem",
            "$cleanTrack owned $year",
            "Replay crown: $cleanTrack"
        )

        return RecapCopyBundle(
            wallCaption = pick(wallOptions, seed, 11),
            statementLeadHeadline = pick(statementLeadOptions, seed, 23),
            supportingLine = pick(supportingOptions, seed, 37),
            cardsOutroHeadline = pick(cardsOutroOptions, seed, 53),
            crewIntroHeadline = pick(crewIntroOptions, seed, 71),
            crewCaption = pick(crewCaptionOptions, seed, 89),
            legendCaption = pick(legendCaptionOptions, seed, 107),
            highlightMomentCaption = pick(highlightOptions, seed, 131)
        )
    }

    private fun hourLabel(hour: Int): String = when (((hour % 24) + 24) % 24) {
        in 5..10 -> "morning"
        in 11..15 -> "midday"
        in 16..19 -> "golden-hour"
        in 20..22 -> "evening"
        else -> "late-night"
    }

    private fun shortLabel(raw: String, maxChars: Int, fallback: String): String {
        val clean = com.codetrio.spatialflow.ui.library.recap.story.components.cleanDisplayTitle(raw)
            .ifBlank { return fallback }
        return if (clean.length <= maxChars) clean else clean.take(maxChars).trimEnd()
    }

    private fun computeSeed(vararg parts: Any): Long {
        var h = -3750763034362895579L // FNV-1a offset basis
        for (part in parts) {
            val s = part.toString()
            for (i in s.indices) {
                h = h xor s[i].code.toLong()
                h *= 1099511628211L
            }
            h = h xor 0xFFL
            h *= 1099511628211L
        }
        return h
    }

    private fun pick(options: List<String>, seed: Long, salt: Int): String {
        val mixed = seed xor (salt.toLong() * 0x9E3779B97F4A7C15UL.toLong())
        val idx = abs(mixed % options.size.toLong()).toInt()
        return options[idx]
    }
}
