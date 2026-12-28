package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.plan.model.RepsToken
import com.company.gymme.plan.model.RepsTokens
import kotlin.math.floor
import kotlin.math.round

/**
 * The sets of ONE exercise from a finished session, in logging order, with that session's own target.
 * [lighterWeek]: the session was a planned one in its plan's lighter week, so its weights are not the usual ones.
 */
data class PastSession(
    val sets: List<LoggedSet>,
    val targetSets: Int?,
    val targetReps: RepsToken?,
    val lighterWeek: Boolean = false,
)

/**
 * [STARTING_LOAD]: the first weight of a never-logged exercise comes from the profile (see [StartingLoad]).
 * [LIGHTER_WEEK]: the first set of the lighter week starts lighter than usual.
 */
enum class ProgressionReason { EASY_STEP, START_HEAVIER, LEARNING_CAP, STARTING_LOAD, LIGHTER_WEEK }

/** What to pre-fill; [step] is the delta shown in the hint (null when there is no [reason] or no change). */
data class Suggestion(val input: SetInput, val reason: ProgressionReason?, val step: SetInput?)

/**
 * Deterministic progression for beginners: decides what the next set is pre-filled with. Pure; callers
 * supply the history (newest first, at most 2 sessions).
 */
object ProgressionEngine {
    const val DEFAULT_TARGET_SETS = 3
    private const val DEFAULT_TARGET_REPS_MAX = 12

    /** Top of the target for a duration exercise without a usable target (the default input is 30 s). */
    const val DEFAULT_TARGET_DURATION_MAX = 30

    private const val LEARNING_MAX_STEP_KG = 2.5
    private const val DEFAULT_BOTTOM_REPS = 8

    /** The lighter week's first set: this share of the usual weight. */
    const val LIGHTER_WEEK_FACTOR = 0.65

    // Guards against 25.999999… rounding down a whole step.
    private const val EPSILON = 1e-9

    /**
     * Reference set = the last set of this session, else the FIRST set of the newest past session, else
     * defaults (target lower bound, bodyweight 0 kg). EASY on the last in-session set steps up once;
     * the first set of a session starts one step up when the two newest sessions both hit all targets at the same load.
     * Warm-ups never progress. A weight step at the start also resets reps to the bottom of the target.
     * In the learning phase a step never goes more than 2.5 kg above last session's first set. [targetSets] is accepted for symmetry with the logger; hits use each past session's own.
     * Without a reference set, a weighted exercise (not in body-weight mode) starts at [startingKg] when given.
     * Lighter-week sessions ([PastSession.lighterWeek]) are not the usual weights: the reference and the
     * "start heavier" rule use the other sessions (a lighter one is the reference only when there is no other).
     * In the [lighterWeek], the first weighted set of the exercise is [LIGHTER_WEEK_FACTOR] of the usual one,
     * rounded down to the weight step, never under the minimum load ([StartingLoad.minimumKg]) nor above the usual.
     * The finisher walk's first set is the plan's minutes when its [target] fits, whatever the history.
     */
    @Suppress("UNUSED_PARAMETER")
    fun next(
        e: Exercise,
        inSession: List<LoggedSet>,
        history: List<PastSession>,
        target: RepsToken?,
        targetSets: Int?,
        warmup: Boolean,
        bodyweight: Boolean,
        dumbbellsMaxKg: Int?,
        learningPhase: Boolean,
        startingKg: Double? = null,
        lighterWeek: Boolean = false,
    ): Suggestion {
        val usual = history.filter { !it.lighterWeek }
        // The finisher walk starts with the plan's minutes (they grow with the stage), not last time's.
        val planWalk = e.finisherOnly && target != null && RepsTokens.fits(target, e.measure, e.warmupOnly, e.finisherOnly)
        val pastReference = if (planWalk) {
            null
        } else {
            usual.firstOrNull()?.sets?.firstOrNull() ?: history.firstOrNull()?.sets?.firstOrNull()
        }
        val reference = inSession.lastOrNull() ?: pastReference
        if (reference == null && startingKg != null && WorkoutDefaults.hasWeight(e) && !bodyweight) {
            val input = base(e, null, target, bodyweight = false).copy(weightKg = startingKg)
            return Suggestion(input, ProgressionReason.STARTING_LOAD, null)
        }
        val base = base(e, reference, target, bodyweight)
        val progresses = !warmup && !WorkoutDefaults.isCardio(e)
        val weighted = WorkoutDefaults.hasWeight(e) && !bodyweight && base.weightKg != null

        var input = base
        var reason: ProgressionReason? = null
        if (progresses && reference != null) {
            val easyStep = inSession.isNotEmpty() && reference.effort == Effort.EASY
            val startHeavier = inSession.isEmpty() && usual.size >= 2 && usual.take(2).all { hit(e, it) } &&
                sameLoad(e, usual[0], usual[1], weighted)
            if (easyStep || startHeavier) {
                var stepped = stepUp(e, base, weighted, dumbbellsMaxKg)
                if (stepped != base) {
                    if (startHeavier && weighted) stepped = stepped.copy(reps = bottomReps(e, target))
                    input = stepped
                    reason = if (easyStep) ProgressionReason.EASY_STEP else ProgressionReason.START_HEAVIER
                }
            }
        }

        if (learningPhase && weighted && reason != null) {
            // The session never goes more than 2.5 kg above last time's first set (this session's first set
            // when there is no last time), on the dumbbell grid for dumbbells. A weight the user chose is never lowered.
            val capBase = usual.firstOrNull()?.sets?.firstOrNull()?.weightKg
                ?: (inSession.firstOrNull() ?: reference)?.weightKg
            val weight = input.weightKg
            if (capBase != null && weight != null) {
                val cap = round2(capBase + learningStepKg(e))
                if (weight > cap) {
                    val capped = maxOf(cap, base.weightKg ?: cap)
                    // Capped back to the start: no step happened, so the reps reset goes too.
                    input = input.copy(weightKg = capped, reps = if (capped == base.weightKg) base.reps else input.reps)
                    reason = ProgressionReason.LEARNING_CAP
                }
            }
        }

        // A lighter session's weight is already light: never lightened twice.
        val usualReference = inSession.isEmpty() && usual.firstOrNull()?.sets?.firstOrNull() != null
        if (lighterWeek && progresses && weighted && usualReference) {
            val weight = input.weightKg!!
            val light = lighter(e, weight)
            if (light < weight) {
                return Suggestion(input.copy(weightKg = light), ProgressionReason.LIGHTER_WEEK, null)
            }
        }

        val step = if (reason == null) null else delta(base, input)
        return Suggestion(input, reason, step)
    }

    /** [LIGHTER_WEEK_FACTOR] of [usualKg] rounded down to the step, at least the minimum load, at most [usualKg]. */
    private fun lighter(e: Exercise, usualKg: Double): Double {
        val step = WorkoutDefaults.weightStep(e)
        val down = floor(usualKg * LIGHTER_WEEK_FACTOR / step + EPSILON) * step
        return round2(minOf(usualKg, maxOf(down, StartingLoad.minimumKg(e))))
    }

    private fun learningStepKg(e: Exercise): Double =
        if (e.equipment == Equipment.DUMBBELL) {
            val step = WorkoutDefaults.weightStep(e)
            floor(LEARNING_MAX_STEP_KG / step) * step
        } else {
            LEARNING_MAX_STEP_KG
        }

    /** Start of the target range after a weight step up; 8 without a usable target. */
    private fun bottomReps(e: Exercise, target: RepsToken?): Int {
        val usable = target?.takeIf { RepsTokens.fits(it, e.measure, e.warmupOnly, e.finisherOnly) }
        return if (usable is RepsToken.Reps) usable.min else DEFAULT_BOTTOM_REPS
    }

    /** Both sessions started at the same load (weight, else reps, else seconds), so a step up is not repeated. */
    private fun sameLoad(e: Exercise, newer: PastSession, older: PastSession, weighted: Boolean): Boolean {
        fun load(p: PastSession): Int? {
            val s = p.sets.firstOrNull() ?: return null
            return when {
                WorkoutDefaults.isDuration(e) -> s.durationSec
                weighted -> s.weightKg?.let { (it * 100).toInt() }
                else -> s.reps
            }
        }
        val n = load(newer) ?: return false
        val o = load(older) ?: return false
        return o >= n
    }

    private fun base(e: Exercise, reference: LoggedSet?, target: RepsToken?, bodyweight: Boolean): SetInput {
        // History wins over the target, defaults otherwise.
        val defaults = WorkoutDefaults.defaultInput(e).let { input ->
            val d = if (bodyweight && WorkoutDefaults.hasWeight(e)) input.copy(weightKg = 0.0) else input
            if (target == null || !RepsTokens.fits(target, e.measure, e.warmupOnly, e.finisherOnly)) d
            else if (WorkoutDefaults.isDuration(e)) d.copy(durationSec = RepsTokens.lowerBound(target))
            else d.copy(reps = RepsTokens.lowerBound(target))
        }
        if (reference == null) return defaults
        return if (WorkoutDefaults.isDuration(e)) {
            SetInput(null, null, reference.durationSec ?: defaults.durationSec)
        } else {
            SetInput(
                weightKg = if (WorkoutDefaults.hasWeight(e)) reference.weightKg ?: defaults.weightKg else null,
                reps = reference.reps ?: defaults.reps,
                durationSec = null,
            )
        }
    }

    private fun stepUp(e: Exercise, from: SetInput, weighted: Boolean, dumbbellsMaxKg: Int?): SetInput = when {
        weighted -> {
            val w = from.weightKg!!
            var up = w + WorkoutDefaults.weightStep(e)
            if (dumbbellsMaxKg != null && e.equipment == Equipment.DUMBBELL) {
                up = minOf(up, maxOf(dumbbellsMaxKg.toDouble(), w))
            }
            from.copy(weightKg = round2(up.coerceAtMost(WorkoutDefaults.WEIGHT_RANGE.endInclusive)))
        }
        WorkoutDefaults.isDuration(e) ->
            from.durationSec?.let { from.copy(durationSec = minOf(it + WorkoutDefaults.durationStep(e), WorkoutDefaults.DURATION_RANGE.last)) } ?: from
        else ->
            from.reps?.let { from.copy(reps = minOf(it + 1, WorkoutDefaults.REPS_RANGE.last)) } ?: from
    }

    private fun delta(from: SetInput, to: SetInput): SetInput? {
        val w = if (from.weightKg != null && to.weightKg != null) round2(to.weightKg - from.weightKg) else 0.0
        val r = (to.reps ?: 0) - (from.reps ?: 0)
        val d = (to.durationSec ?: 0) - (from.durationSec ?: 0)
        return when {
            w > 0.0 -> SetInput(w, null, null)
            r > 0 -> SetInput(null, r, null)
            d > 0 -> SetInput(null, null, d)
            else -> null
        }
    }

    /** All target sets done, all EASY/GOOD, every set at or above the top of the target range. */
    private fun hit(e: Exercise, past: PastSession): Boolean {
        val needed = past.targetSets ?: DEFAULT_TARGET_SETS
        if (past.sets.isEmpty() || past.sets.size < needed) return false
        val top = top(e, past.targetReps)
        return past.sets.all { s ->
            val amount = if (WorkoutDefaults.isDuration(e)) s.durationSec else s.reps
            (s.effort == Effort.EASY || s.effort == Effort.GOOD) && amount != null && amount >= top
        }
    }

    private fun top(e: Exercise, token: RepsToken?): Int {
        val usable = token?.takeIf { RepsTokens.fits(it, e.measure, e.warmupOnly, e.finisherOnly) }
        return when (usable) {
            is RepsToken.Reps -> usable.max
            is RepsToken.Seconds -> usable.max
            is RepsToken.Minutes -> usable.n * 60
            null -> if (WorkoutDefaults.isDuration(e)) DEFAULT_TARGET_DURATION_MAX else DEFAULT_TARGET_REPS_MAX
        }
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
