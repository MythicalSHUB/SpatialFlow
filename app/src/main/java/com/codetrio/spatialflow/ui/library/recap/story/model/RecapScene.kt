package com.codetrio.spatialflow.ui.library.recap.story.model

import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion

/**
 * 13-scene Music Recap timeline. Every start/end timestamp derives directly from
 * [RecapMotion] so total duration (55.5 s, strictly <= 56 s), progress bars,
 * transitions, animations, and MP4 export stay locked to one source of truth.
 */
sealed interface RecapScene {
    val index: Int
    val id: String
    val startMs: Long
    val endMs: Long
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)

    data object TumbleIntro : RecapScene {
        override val index = 0
        override val id = "tumble_intro"
        override val startMs = 0L
        override val endMs = startMs + RecapMotion.DUR_TUMBLE_INTRO_MS
    }

    data object MontageShrink : RecapScene {
        override val index = 1
        override val id = "montage_shrink"
        override val startMs = TumbleIntro.endMs
        override val endMs = startMs + RecapMotion.DUR_MONTAGE_SHRINK_MS
    }

    data object TitleRing : RecapScene {
        override val index = 2
        override val id = "title_ring"
        override val startMs = MontageShrink.endMs
        override val endMs = startMs + RecapMotion.DUR_TITLE_RING_MS
    }

    data object AlbumWall : RecapScene {
        override val index = 3
        override val id = "album_wall"
        override val startMs = TitleRing.endMs
        override val endMs = startMs + RecapMotion.DUR_ALBUM_WALL_MS
    }

    data object StatementRipple : RecapScene {
        override val index = 4
        override val id = "statement_ripple"
        override val startMs = AlbumWall.endMs
        override val endMs = startMs + RecapMotion.DUR_STATEMENT_RIPPLE_MS
    }

    data object SupportingStat : RecapScene {
        override val index = 5
        override val id = "supporting_stat"
        override val startMs = StatementRipple.endMs
        override val endMs = startMs + RecapMotion.DUR_SUPPORTING_STAT_MS
    }

    data object TopTrackCards : RecapScene {
        override val index = 6
        override val id = "top_track_cards"
        override val startMs = SupportingStat.endMs
        override val endMs = startMs + RecapMotion.DUR_TOP_TRACK_CARDS_MS
    }

    data object OutlineFramePip : RecapScene {
        override val index = 7
        override val id = "outline_frame_pip"
        override val startMs = TopTrackCards.endMs
        override val endMs = startMs + RecapMotion.DUR_OUTLINE_FRAME_PIP_MS
    }

    data object CrewIntro : RecapScene {
        override val index = 8
        override val id = "crew_intro"
        override val startMs = OutlineFramePip.endMs
        override val endMs = startMs + RecapMotion.DUR_CREW_INTRO_MS
    }

    data object ArtistMarqueeCrew : RecapScene {
        override val index = 9
        override val id = "artist_marquee_crew"
        override val startMs = CrewIntro.endMs
        override val endMs = startMs + RecapMotion.DUR_ARTIST_MARQUEE_CREW_MS
    }

    data object ArtistLegendMarquee : RecapScene {
        override val index = 10
        override val id = "artist_legend_marquee"
        override val startMs = ArtistMarqueeCrew.endMs
        override val endMs = startMs + RecapMotion.DUR_ARTIST_LEGEND_MARQUEE_MS
    }

    data object BlobClusterDissolve : RecapScene {
        override val index = 11
        override val id = "blob_cluster_dissolve"
        override val startMs = ArtistLegendMarquee.endMs
        override val endMs = startMs + RecapMotion.DUR_BLOB_CLUSTER_DISSOLVE_MS
    }

    data object FinalShareCard : RecapScene {
        override val index = 12
        override val id = "final_share_card"
        override val startMs = BlobClusterDissolve.endMs
        override val endMs = startMs + RecapMotion.DUR_FINAL_SHARE_CARD_MS
    }

    companion object {
        val All: List<RecapScene> = listOf(
            TumbleIntro,
            MontageShrink,
            TitleRing,
            AlbumWall,
            StatementRipple,
            SupportingStat,
            TopTrackCards,
            OutlineFramePip,
            CrewIntro,
            ArtistMarqueeCrew,
            ArtistLegendMarquee,
            BlobClusterDissolve,
            FinalShareCard
        )

        const val TOTAL_DURATION_MS: Long = RecapMotion.TOTAL_RECAP_DURATION_MS
        const val REFERENCE_FPS: Int = 30
        const val TOTAL_FRAMES: Int = ((TOTAL_DURATION_MS * REFERENCE_FPS) / 1_000L).toInt()

        fun sceneAt(timeMs: Long): RecapScene {
            val t = timeMs.coerceIn(0L, TOTAL_DURATION_MS)
            return All.lastOrNull { t >= it.startMs } ?: TumbleIntro
        }

        fun localProgress(scene: RecapScene, timeMs: Long): Float {
            return ((timeMs - scene.startMs).toFloat() / scene.durationMs.toFloat())
                .coerceIn(0f, 1f)
        }
    }
}
