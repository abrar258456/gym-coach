package com.company.gymme.plan

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.company.gymme.R
import com.company.gymme.plan.model.Archetype
import com.company.gymme.plan.model.COACH_NOTE_AI_FALLBACK
import com.company.gymme.plan.model.DayNames
import com.company.gymme.plan.model.Phase
import com.company.gymme.plan.model.RepsToken
import com.company.gymme.plan.model.RepsTokens
import java.util.Locale

/**
 * A string resource with its already formatted arguments; the Composable resolves it. [suffix] (Latin digits) is
 * added after the text, as in "Glutes and legs 2" for a repeated plan day.
 */
data class StringLabel(@StringRes val res: Int, val args: List<String> = emptyList(), val suffix: String? = null)

@Composable
fun StringLabel.text(): String = stringResource(res, *args.toTypedArray()).let { if (suffix == null) it else "$it $suffix" }

/** Pure plan texts as resource ids plus arguments, so they are testable without Android. */
object PlanLabels {

    /**
     * The label of the plan day at [index] stored as [name] (English, never shown): a template day name gives its
     * label ([DayNames]), with the number of a repeated day ("Glutes and legs 2"); any other name (AI plans, old
     * data, unknown) gives "Full body A" from the index.
     */
    fun dayName(index: Int, name: String? = null): StringLabel {
        val repeat = name?.let(DayNames::repeatOf)
        val key = (repeat?.first ?: name)?.let(DayNames::keyOf)
        val suffix = repeat?.second?.let(::num)
        DAY_NAMES[key]?.let { return StringLabel(it, suffix = suffix) }
        if (key == null) return StringLabel(R.string.plan_day_full_body, listOf(('A' + index).toString()))
        return StringLabel(R.string.plan_day_full_body, listOf(key.removePrefix(FULL_BODY).uppercase()), suffix)
    }

    /** "+ 15 min walk": the finisher walk, shown apart from the session length. */
    fun walk(minutes: Int): StringLabel = StringLabel(R.string.plan_walk_minutes, listOf(num(minutes)))

    /**
     * The plan review line of a changed finisher walk ([before] / [after] minutes, null: no walk): "Walk: 15 → 20
     * min", "Walk: 15 min, updated" when only something else changed, the added walk, or the removed one.
     */
    fun walkChange(before: Int?, after: Int?): StringLabel? = when {
        before != null && after != null && before != after -> StringLabel(R.string.plan_change_walk, listOf(num(before), num(after)))
        before != null && after != null -> StringLabel(R.string.plan_change_walk_updated, listOf(num(after)))
        after != null -> walk(after)
        before != null -> StringLabel(R.string.plan_change_walk_removed, listOf(num(before)))
        else -> null
    }

    @StringRes
    fun phase(phase: Phase): Int = when (phase) {
        Phase.LEARN -> R.string.phase_learn
        Phase.BUILD -> R.string.phase_build
        Phase.STRENGTH -> R.string.phase_strength
        Phase.VOLUME -> R.string.phase_volume
    }

    private const val FULL_BODY = "full_body_"

    /** Split day labels by [DayNames] key; the full-body keys use the letter rule. */
    private val DAY_NAMES: Map<String?, Int> = mapOf(
        "upper_a" to R.string.plan_day_upper_a,
        "lower_a" to R.string.plan_day_lower_a,
        "upper_b" to R.string.plan_day_upper_b,
        "lower_b" to R.string.plan_day_lower_b,
        "upper_pump" to R.string.plan_day_upper_pump,
        "glutes_legs" to R.string.plan_day_glutes_legs,
        "upper_core" to R.string.plan_day_upper_core,
        "glutes_hamstrings" to R.string.plan_day_glutes_hamstrings,
        "glute_pump" to R.string.plan_day_glute_pump,
    )

    /** The target of a [RepsTokens] string such as "8–12", "10–12 per side", "20–30 s" or "5 min". */
    fun reps(token: String): StringLabel = when (val t = RepsTokens.parse(token)) {
        is RepsToken.Reps -> range(t.min, t.max, t.perSide, R.string.reps_single, R.string.reps_single_side, R.string.reps_range, R.string.reps_range_side)
        is RepsToken.Seconds -> range(t.min, t.max, t.perSide, R.string.seconds_single, R.string.seconds_single_side, R.string.seconds_range, R.string.seconds_range_side)
        is RepsToken.Minutes -> StringLabel(R.string.minutes_value, listOf(num(t.n)))
        null -> StringLabel(R.string.reps_single, listOf(token))
    }

    /** A modification that changes only the rest time is shown as a rest line, not as sets and reps. */
    fun isRestOnly(old: PlanItemUi, new: PlanItemUi): Boolean = old.sets == new.sets && old.reps == new.reps

    /** Rest time as seconds text, e.g. "90 s". */
    fun seconds(n: Int): StringLabel = StringLabel(R.string.seconds_single, listOf(num(n)))

    /** The localized note of a template plan, or null for an unknown [coachNoteKey]. */
    @StringRes
    fun coachNote(coachNoteKey: String?): Int? = when (coachNoteKey) {
        Archetype.GLUTES_BACK.name -> R.string.coach_note_glutes_back
        Archetype.UPPER_MUSCLE.name -> R.string.coach_note_upper_muscle
        Archetype.GENERAL.name -> R.string.coach_note_general
        COACH_NOTE_AI_FALLBACK -> R.string.plan_note_ai_fallback
        else -> null
    }

    private fun range(min: Int, max: Int, perSide: Boolean, @StringRes single: Int, @StringRes singleSide: Int, @StringRes range: Int, @StringRes rangeSide: Int): StringLabel =
        if (min == max) {
            StringLabel(if (perSide) singleSide else single, listOf(num(min)))
        } else {
            StringLabel(if (perSide) rangeSide else range, listOf(num(min), num(max)))
        }

    private fun num(n: Int) = String.format(Locale.ROOT, "%d", n)
}
