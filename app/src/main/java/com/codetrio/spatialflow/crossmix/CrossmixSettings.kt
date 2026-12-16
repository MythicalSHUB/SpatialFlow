package com.codetrio.spatialflow.crossmix

enum class CrossmixMode {
    OFF,
    AUTO_CROSSFADE,
    MANUAL_CROSSFADE,
    CROSSMIX,
}

enum class CrossmixLength(val scale: Float) {
    SHORT(0.6f),
    MEDIUM(1f),
    LONG(1.5f),
}

enum class CrossmixTempoMatch(val maxSpeedUp: Float) {
    OFF(0.006f),
    GENTLE(0.04f),
    FULL(0.10f),
}

enum class TransportEffect(val label: String) {
    OFF("None"),
    ECHO("Echo"),
    REWIND("Rewind"),
    TAPE_STOP("Tape stop"),
    FAR_AWAY("Fade to far"),
    REVERB("Reverb wash"),
    FILTER("Filter sweep"),
}

/** the listener's choices for how crossmix mixes, read by the planner; the defaults are the planner left to itself */
data class CrossmixSettings(
    val length: CrossmixLength = CrossmixLength.MEDIUM,
    val tempoMatch: CrossmixTempoMatch = CrossmixTempoMatch.FULL,
    /** one style for every mix, or null for the one that fits the pair */
    val style: CrossmixStyle? = null,
    /** whether backspins, tape stops, risers and the like may be picked when the energy jumps */
    val stunts: Boolean = true,
    /** every hand-over a real blend of the two songs: no drop right at the end, no plain fade, even without a beat to lock to */
    val alwaysMix: Boolean = true,
) {
    companion object {
        val Default = CrossmixSettings()
    }
}
