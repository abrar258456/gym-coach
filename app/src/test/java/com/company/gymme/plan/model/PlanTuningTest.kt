package com.company.gymme.plan.model

import com.company.gymme.profile.model.Goal
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanTuningTest {

    private fun tuning(goal: GoalClass = GoalClass.MUSCLE, age: AgeBand = AgeBand.UNDER_50, build: BuildClass = BuildClass.BMI_UNDER_30) =
        PlanTuning(goal, age, build, 45)

    private fun of(
        goals: Set<Goal> = setOf(Goal.TONE),
        age: Int = 28,
        heightCm: Int = 170,
        weightKg: Double? = 60.0,
        minutes: Int = 45,
    ) = PlanTuning.of(sampleProfile().copy(goals = goals, age = age, heightCm = heightCm, weightKg = weightKg, sessionMinutes = minutes))

    @Test fun goalClassIsMuscleForBuildMuscleOrGetStronger() {
        assertThat(of(goals = setOf(Goal.BUILD_MUSCLE)).goal).isEqualTo(GoalClass.MUSCLE)
        assertThat(of(goals = setOf(Goal.GET_STRONGER)).goal).isEqualTo(GoalClass.MUSCLE)
        assertThat(of(goals = setOf(Goal.LOSE_FAT, Goal.BUILD_MUSCLE)).goal).isEqualTo(GoalClass.MUSCLE)
        assertThat(of(goals = setOf(Goal.LOSE_FAT)).goal).isEqualTo(GoalClass.LEAN)
        assertThat(of(goals = setOf(Goal.TONE)).goal).isEqualTo(GoalClass.LEAN)
        assertThat(of(goals = emptySet()).goal).isEqualTo(GoalClass.LEAN)
    }

    @Test fun ageBandEdges() {
        assertThat(of(age = 18).age).isEqualTo(AgeBand.UNDER_50)
        assertThat(of(age = 49).age).isEqualTo(AgeBand.UNDER_50)
        assertThat(of(age = 50).age).isEqualTo(AgeBand.FROM_50)
        assertThat(of(age = 64).age).isEqualTo(AgeBand.FROM_50)
        assertThat(of(age = 65).age).isEqualTo(AgeBand.FROM_65)
        assertThat(of(age = 80).age).isEqualTo(AgeBand.FROM_65)
    }

    @Test fun ageBandValues() {
        assertThat(AgeBand.UNDER_50.extraRestSec).isEqualTo(0)
        assertThat(AgeBand.FROM_50.extraRestSec).isEqualTo(30)
        assertThat(AgeBand.FROM_65.extraRestSec).isEqualTo(30)
        assertThat(AgeBand.UNDER_50.maxSetsPerDay).isEqualTo(20)
        assertThat(AgeBand.FROM_50.maxSetsPerDay).isEqualTo(16)
        assertThat(AgeBand.FROM_65.maxSetsPerDay).isEqualTo(14)
        assertThat(AgeBand.UNDER_50.loadFactor).isEqualTo(1.0)
        assertThat(AgeBand.FROM_50.loadFactor).isEqualTo(0.8)
        assertThat(AgeBand.FROM_65.loadFactor).isEqualTo(0.7)
    }

    @Test fun buildClassFromBmiEdges() {
        // 100 kg at 200 cm is exactly BMI 25; 120 kg at 200 cm is exactly 30.0.
        assertThat(of(heightCm = 200, weightKg = 120.0).build).isEqualTo(BuildClass.BMI_30_PLUS)
        assertThat(of(heightCm = 200, weightKg = 119.9).build).isEqualTo(BuildClass.BMI_UNDER_30)
        assertThat(of(heightCm = 200, weightKg = 100.0).build).isEqualTo(BuildClass.BMI_UNDER_30)
        assertThat(of(heightCm = 160, weightKg = 90.0).build).isEqualTo(BuildClass.BMI_30_PLUS)
    }

    @Test fun unknownWeightIsUnder30() {
        assertThat(of(weightKg = null).build).isEqualTo(BuildClass.BMI_UNDER_30)
    }

    @Test fun sessionMinutesComeFromTheProfile() {
        assertThat(of(minutes = 30).sessionMinutes).isEqualTo(30)
        assertThat(of(minutes = 60).sessionMinutes).isEqualTo(60)
    }

    @Test fun mainRepsAndRestFollowTheGoal() {
        assertThat(tuning(GoalClass.MUSCLE).mainReps).isEqualTo("8-12")
        assertThat(tuning(GoalClass.LEAN).mainReps).isEqualTo("10-15")
        assertThat(tuning(GoalClass.MUSCLE).mainRestSec).isEqualTo(90)
        assertThat(tuning(GoalClass.LEAN).mainRestSec).isEqualTo(75)
        assertThat(tuning(GoalClass.MUSCLE).accessoryRestSec).isEqualTo(60)
        assertThat(tuning(GoalClass.LEAN).accessoryRestSec).isEqualTo(60)
    }

    @Test fun olderBandsAddRest() {
        assertThat(tuning(GoalClass.MUSCLE, AgeBand.FROM_50).mainRestSec).isEqualTo(120)
        assertThat(tuning(GoalClass.LEAN, AgeBand.FROM_50).mainRestSec).isEqualTo(105)
        assertThat(tuning(GoalClass.LEAN, AgeBand.FROM_65).accessoryRestSec).isEqualTo(90)
    }

    @Test fun repsReplaceMainLiftTokensOnly() {
        val lean = tuning(GoalClass.LEAN)
        val muscle = tuning(GoalClass.MUSCLE)
        assertThat(lean.reps("8-12")).isEqualTo("10-15")
        assertThat(lean.reps("10-12")).isEqualTo("10-15")
        assertThat(lean.reps("8-12/side")).isEqualTo("10-15/side")
        assertThat(lean.reps("10-12/side")).isEqualTo("10-15/side")
        assertThat(muscle.reps("10-12")).isEqualTo("8-12")
        assertThat(muscle.reps("8-12/side")).isEqualTo("8-12/side")
        assertThat(lean.reps("12-15/side")).isEqualTo("12-15/side")
        assertThat(lean.reps("12-15")).isEqualTo("12-15")
        assertThat(lean.reps("20-30s")).isEqualTo("20-30s")
        assertThat(lean.reps("15/side")).isEqualTo("15/side")
    }

    @Test fun restMapsTemplateValues() {
        assertThat(tuning(GoalClass.LEAN).rest(90)).isEqualTo(75)
        assertThat(tuning(GoalClass.MUSCLE).rest(90)).isEqualTo(90)
        assertThat(tuning(GoalClass.LEAN).rest(60)).isEqualTo(60)
        assertThat(tuning().rest(45)).isEqualTo(45)
        assertThat(tuning(age = AgeBand.FROM_65).rest(45)).isEqualTo(75)
        assertThat(tuning(age = AgeBand.FROM_50).rest(60)).isEqualTo(90)
    }

    @Test fun kneeHeavyList() {
        assertThat(PlanTuning.KNEE_HEAVY).containsExactly("reverse_lunge", "step_up", "goblet_squat").inOrder()
    }
}
