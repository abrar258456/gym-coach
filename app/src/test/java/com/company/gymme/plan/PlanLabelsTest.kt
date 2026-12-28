package com.company.gymme.plan

import com.company.gymme.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanLabelsTest {
    @Test fun repsRange() {
        assertThat(PlanLabels.reps("8-12")).isEqualTo(StringLabel(R.string.reps_range, listOf("8", "12")))
    }

    @Test fun repsSingle() {
        assertThat(PlanLabels.reps("10")).isEqualTo(StringLabel(R.string.reps_single, listOf("10")))
    }

    @Test fun repsPerSide() {
        assertThat(PlanLabels.reps("10-12/side")).isEqualTo(StringLabel(R.string.reps_range_side, listOf("10", "12")))
        assertThat(PlanLabels.reps("15/side")).isEqualTo(StringLabel(R.string.reps_single_side, listOf("15")))
    }

    @Test fun seconds() {
        assertThat(PlanLabels.reps("20-30s")).isEqualTo(StringLabel(R.string.seconds_range, listOf("20", "30")))
        assertThat(PlanLabels.reps("30s")).isEqualTo(StringLabel(R.string.seconds_single, listOf("30")))
        assertThat(PlanLabels.reps("20-30s/side")).isEqualTo(StringLabel(R.string.seconds_range_side, listOf("20", "30")))
        assertThat(PlanLabels.reps("30s/side")).isEqualTo(StringLabel(R.string.seconds_single_side, listOf("30")))
    }

    @Test fun minutes() {
        assertThat(PlanLabels.reps("5min")).isEqualTo(StringLabel(R.string.minutes_value, listOf("5")))
    }

    @Test fun unparsableTokenIsShownAsIs() {
        assertThat(PlanLabels.reps("lots")).isEqualTo(StringLabel(R.string.reps_single, listOf("lots")))
    }

    @Test fun numbersAreLatinDigitsInEveryDefaultLocale() {
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            assertThat(PlanLabels.reps("8-12").args).containsExactly("8", "12").inOrder()
            assertThat(PlanLabels.dayName(2).args).containsExactly("C")
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test fun dayNamesUseLettersFromTheIndex() {
        assertThat(PlanLabels.dayName(0)).isEqualTo(StringLabel(R.string.plan_day_full_body, listOf("A")))
        assertThat(PlanLabels.dayName(1).args).containsExactly("B")
    }

    @Test fun dayNamesComeFromTheStoredName() {
        assertThat(PlanLabels.dayName(0, "Upper A")).isEqualTo(StringLabel(R.string.plan_day_upper_a))
        assertThat(PlanLabels.dayName(4, "Upper pump")).isEqualTo(StringLabel(R.string.plan_day_upper_pump))
        assertThat(PlanLabels.dayName(1, "Upper body and core")).isEqualTo(StringLabel(R.string.plan_day_upper_core))
        assertThat(PlanLabels.dayName(3, "Glute pump and core")).isEqualTo(StringLabel(R.string.plan_day_glute_pump))
        // Full-body names keep their own letter, wherever the day sits.
        assertThat(PlanLabels.dayName(0, "Full body C")).isEqualTo(StringLabel(R.string.plan_day_full_body, listOf("C")))
        // Unknown names (AI plans, old data) keep the letter rule.
        assertThat(PlanLabels.dayName(1, "Leg day")).isEqualTo(StringLabel(R.string.plan_day_full_body, listOf("B")))
        // Every template day name has a label.
        com.company.gymme.plan.model.DayNames.ENGLISH.values.forEachIndexed { i, name ->
            assertThat(PlanLabels.dayName(i, name).res).isNotEqualTo(0)
        }
    }

    @Test fun aRepeatedDayKeepsItsLabelWithANumber() {
        assertThat(PlanLabels.dayName(4, "Glutes and legs 2"))
            .isEqualTo(StringLabel(R.string.plan_day_glutes_legs, suffix = "2"))
        assertThat(PlanLabels.dayName(4, "Upper A 3")).isEqualTo(StringLabel(R.string.plan_day_upper_a, suffix = "3"))
        assertThat(PlanLabels.dayName(0, "Glutes and legs").suffix).isNull()
        // A number alone on an unknown name is not a repeat.
        assertThat(PlanLabels.dayName(1, "Leg day 2")).isEqualTo(StringLabel(R.string.plan_day_full_body, listOf("B")))
    }

    @Test fun walkChangeLines() {
        assertThat(PlanLabels.walkChange(15, 20)).isEqualTo(StringLabel(R.string.plan_change_walk, listOf("15", "20")))
        // Same minutes but another change: shown as updated, never "15 → 15".
        assertThat(PlanLabels.walkChange(15, 15)).isEqualTo(StringLabel(R.string.plan_change_walk_updated, listOf("15")))
        assertThat(PlanLabels.walkChange(null, 15)).isEqualTo(PlanLabels.walk(15))
        assertThat(PlanLabels.walkChange(20, null)).isEqualTo(StringLabel(R.string.plan_change_walk_removed, listOf("20")))
        assertThat(PlanLabels.walkChange(null, null)).isNull()
    }

    @Test fun walkAndPhaseLabels() {
        assertThat(PlanLabels.walk(15)).isEqualTo(StringLabel(R.string.plan_walk_minutes, listOf("15")))
        assertThat(com.company.gymme.plan.model.Phase.entries.map { PlanLabels.phase(it) })
            .containsExactly(R.string.phase_learn, R.string.phase_build, R.string.phase_strength, R.string.phase_volume).inOrder()
    }

    @Test fun restOnlyChangesAreDetected() {
        val old = PlanItemUi("x", "X", 3, "8-12", 60)
        assertThat(PlanLabels.isRestOnly(old, old.copy(restSec = 90))).isTrue()
        assertThat(PlanLabels.isRestOnly(old, old.copy(sets = 4))).isFalse()
        assertThat(PlanLabels.isRestOnly(old, old.copy(reps = "10-12", restSec = 90))).isFalse()
        assertThat(PlanLabels.seconds(90)).isEqualTo(StringLabel(R.string.seconds_single, listOf("90")))
    }

    @Test fun coachNotePerArchetype() {
        assertThat(PlanLabels.coachNote("GLUTES_BACK")).isEqualTo(R.string.coach_note_glutes_back)
        assertThat(PlanLabels.coachNote("UPPER_MUSCLE")).isEqualTo(R.string.coach_note_upper_muscle)
        assertThat(PlanLabels.coachNote("GENERAL")).isEqualTo(R.string.coach_note_general)
        assertThat(PlanLabels.coachNote(null)).isNull()
        assertThat(PlanLabels.coachNote("other")).isNull()
    }

    @Test fun aiFallbackNote() {
        assertThat(PlanLabels.coachNote("AI_FALLBACK")).isEqualTo(R.string.plan_note_ai_fallback)
    }
}
