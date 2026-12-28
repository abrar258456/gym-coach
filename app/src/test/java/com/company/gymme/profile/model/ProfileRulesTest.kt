package com.company.gymme.profile.model

import com.google.common.truth.Truth.assertThat
import com.company.gymme.profile.model.FocusArea.BACK
import com.company.gymme.profile.model.FocusArea.CHEST
import com.company.gymme.profile.model.FocusArea.CORE
import com.company.gymme.profile.model.FocusArea.SHOULDERS
import com.company.gymme.profile.model.ProfileRules.isValidFocusAreas
import com.company.gymme.profile.model.ProfileRules.isChoosableTrainingDays
import com.company.gymme.profile.model.ProfileRules.isValidGoals
import com.company.gymme.profile.model.ProfileRules.isValidTrainingDays
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import org.junit.Test

class ProfileRulesTest {
    @Test fun nameIsTrimmed() = assertThat(ProfileRules.normalizeName("  Lina ")).isEqualTo("Lina")
    @Test fun blankNameRejected() = assertThat(ProfileRules.normalizeName("   ")).isNull()
    @Test fun nameOver40Rejected() = assertThat(ProfileRules.normalizeName("a".repeat(41))).isNull()
    @Test fun defaultDaysAreValid() =
        assertThat(isValidTrainingDays(ProfileRules.DEFAULT_TRAINING_DAYS)).isTrue()
    @Test fun twoNonAdjacentDaysValid() = assertThat(isValidTrainingDays(setOf(TUESDAY, FRIDAY))).isTrue()
    @Test fun adjacentDaysInvalid() =
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, FRIDAY))).isFalse()
    @Test fun sundayMondayIsAdjacent() = assertThat(isValidTrainingDays(setOf(SUNDAY, MONDAY))).isFalse()
    @Test fun oneOrSixDaysInvalid() {
        assertThat(isValidTrainingDays(setOf(MONDAY))).isFalse()
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY))).isFalse()
    }
    @Test fun fourDaysMayHaveTwoInARow() {
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, THURSDAY, FRIDAY))).isTrue()
        assertThat(isValidTrainingDays(setOf(MONDAY, WEDNESDAY, FRIDAY, SUNDAY))).isTrue()
    }
    @Test fun fourDaysNeverThreeInARow() =
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, WEDNESDAY, FRIDAY))).isFalse()
    @Test fun fiveDaysMayHaveOneRunOfThree() =
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, THURSDAY, FRIDAY, SATURDAY))).isTrue()
    @Test fun fiveDaysRunOfThreeMayCrossSundayMonday() =
        assertThat(isValidTrainingDays(setOf(FRIDAY, SATURDAY, SUNDAY, TUESDAY, WEDNESDAY))).isTrue()
    @Test fun fiveDaysNeverFourInARow() {
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, SATURDAY))).isFalse()
        assertThat(isValidTrainingDays(setOf(SATURDAY, SUNDAY, MONDAY, TUESDAY, THURSDAY))).isFalse()
        assertThat(isValidTrainingDays(setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY))).isFalse()
    }
    // With 2 rest days the 5 days split into at most two runs: 2 + 3 is allowed, 1 + 4 and 5 are not.
    // Two runs of three cannot happen with 5 days, so the valid sets are exactly the 7 rotations of 2 + 3.
    @Test fun fiveDaySetsAreValidOnlyAsARunOfTwoAndARunOfThree() {
        val all = DayOfWeek.entries
        val fiveDaySets = all.flatMap { a -> all.filter { it > a }.map { b -> all.toSet() - a - b } }
        assertThat(fiveDaySets).hasSize(21)
        assertThat(fiveDaySets.count(::isValidTrainingDays)).isEqualTo(7)
    }
    @Test fun threeInARowAcrossSundayMondayInvalid() =
        assertThat(isValidTrainingDays(setOf(SATURDAY, SUNDAY, MONDAY, WEDNESDAY))).isFalse()
    @Test fun choosableDaysStayTwoToThreeNonAdjacent() {
        assertThat(isChoosableTrainingDays(ProfileRules.DEFAULT_TRAINING_DAYS)).isTrue()
        assertThat(isChoosableTrainingDays(setOf(TUESDAY, FRIDAY))).isTrue()
        assertThat(isChoosableTrainingDays(setOf(MONDAY, WEDNESDAY, FRIDAY, SUNDAY))).isFalse()
        assertThat(isChoosableTrainingDays(setOf(MONDAY, TUESDAY, FRIDAY))).isFalse()
    }
    @Test fun goalsNeedOne() {
        assertThat(isValidGoals(emptySet())).isFalse()
        assertThat(isValidGoals(setOf(Goal.TONE))).isTrue()
    }
    @Test fun focusAreasOneToThree() {
        assertThat(isValidFocusAreas(emptySet())).isFalse()
        assertThat(isValidFocusAreas(setOf(CHEST, SHOULDERS, BACK))).isTrue()
        assertThat(isValidFocusAreas(setOf(CHEST, SHOULDERS, BACK, CORE))).isFalse()
    }
}
