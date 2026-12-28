package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Measure

/** Parsed target of a plan exercise: "8-12", "10", "10-12/side", "20-30s", "30s", "20-30s/side" or "5min". */
sealed interface RepsToken {
    data class Reps(val min: Int, val max: Int, val perSide: Boolean) : RepsToken
    data class Seconds(val min: Int, val max: Int, val perSide: Boolean) : RepsToken

    /** Warm-up cardio and the finisher walk only. */
    data class Minutes(val n: Int) : RepsToken
}

object RepsTokens {

    private val REPS_RANGE = 1..100
    private val SECONDS_RANGE = 5..3600
    private const val SIDE = "/side"

    // No leading zeros or spaces; at most 4 digits so toInt() cannot overflow.
    private val rangePattern = Regex("""([1-9]\d{0,3})(?:-([1-9]\d{0,3}))?(s)?(/side)?""")
    private val minutesPattern = Regex("""([1-9]\d{0,3})min""")

    fun parse(s: String): RepsToken? {
        minutesPattern.matchEntire(s)?.let { m ->
            val n = m.groupValues[1].toInt()
            return if (n * 60 in SECONDS_RANGE) RepsToken.Minutes(n) else null
        }
        val m = rangePattern.matchEntire(s) ?: return null
        val min = m.groupValues[1].toInt()
        val max = m.groupValues[2].ifEmpty { m.groupValues[1] }.toInt()
        val seconds = m.groupValues[3].isNotEmpty()
        val perSide = m.groupValues[4].isNotEmpty()
        val range = if (seconds) SECONDS_RANGE else REPS_RANGE
        if (min > max || min !in range || max !in range) return null
        return if (seconds) RepsToken.Seconds(min, max, perSide) else RepsToken.Reps(min, max, perSide)
    }

    /**
     * Whether [token] is a valid target for an exercise with [measure]; warm-up cardio and the finisher walk take
     * minutes only, other exercises never do.
     */
    fun fits(token: RepsToken, measure: Measure, warmupOnly: Boolean, finisherOnly: Boolean = false): Boolean {
        if (warmupOnly || finisherOnly) return token is RepsToken.Minutes
        return when (token) {
            is RepsToken.Reps -> measure == if (token.perSide) Measure.REPS_PER_SIDE else Measure.REPS
            is RepsToken.Seconds -> measure == if (token.perSide) Measure.DURATION_PER_SIDE_SEC else Measure.DURATION_SEC
            is RepsToken.Minutes -> false
        }
    }

    /**
     * The reps token [s] for an exercise counted in [measure]: a reps token gains or loses "/side" to match
     * REPS_PER_SIDE or REPS (a template slot may hold a one-arm row and a machine row). Other tokens are unchanged.
     */
    fun forMeasure(s: String, measure: Measure): String {
        if (parse(s) !is RepsToken.Reps) return s
        val base = s.removeSuffix(SIDE)
        return when (measure) {
            Measure.REPS -> base
            Measure.REPS_PER_SIDE -> base + SIDE
            else -> s
        }
    }

    /** Lower bound in reps or seconds (minutes are converted to seconds), used to pre-fill a set. */
    fun lowerBound(token: RepsToken): Int = when (token) {
        is RepsToken.Reps -> token.min
        is RepsToken.Seconds -> token.min
        is RepsToken.Minutes -> token.n * 60
    }
}
