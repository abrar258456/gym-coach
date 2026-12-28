package com.company.gymme.plan.model

import com.company.gymme.profile.model.ProfileRules
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate

class NextBlockTest {
    private val start = LocalDate.of(2026, 10, 26)

    private fun plan(days: Int, stage: Int = 1, start: LocalDate? = this.start) = Plan(
        id = "p", uid = "u1", blockNumber = 1, startDate = start, endDate = start?.plusDays(27),
        status = PlanStatus.ACTIVE, source = PlanSource.TEMPLATE, archetype = Archetype.GENERAL, inputsSignature = "",
        days = List(days) { PlanDay("Full body ${'A' + it}", emptyList(), emptyList()) },
        coachNote = null, coachNoteKey = null, createdAt = 1, updatedAt = 1, stage = stage,
    )

    private val him = PlanTestData.profile(Archetype.UPPER_MUSCLE)
    private val her = PlanTestData.profile(Archetype.GLUTES_BACK)

    @Test fun aBlockIsOverOnlyAfterItsEndDate() {
        val p = plan(3)
        assertThat(NextBlock.isOver(p, p.endDate!!)).isFalse()
        assertThat(NextBlock.isOver(p, p.endDate!!.plusDays(1))).isTrue()
        assertThat(NextBlock.isOver(plan(3, start = null), LocalDate.of(2030, 1, 1))).isFalse()
    }

    @Test fun underHalfTheSessionsKeepsTheStage() {
        val o = NextBlock.outcome(plan(3, stage = 2), him, finished = 5)
        assertThat(o.done).isEqualTo(5)
        assertThat(o.planned).isEqualTo(12)
        assertThat(o.nextStage).isEqualTo(2)
        assertThat(o.stageRaised).isFalse()
        assertThat(o.offeredDays).isNull()
    }

    @Test fun halfTheSessionsRaisesTheStage() {
        val o = NextBlock.outcome(plan(3), her, finished = 6)
        assertThat(o.nextStage).isEqualTo(2)
        assertThat(o.stageRaised).isTrue()
        // Her stage 2 still aims for 3 days.
        assertThat(o.offeredDays).isNull()
    }

    @Test fun extraDaysOnlyFromThreeQuartersAndWhenTheTargetIsHigher() {
        // Him, stage 1 -> 2 aims for 4 days.
        assertThat(NextBlock.outcome(plan(3), him, finished = 8).offeredDays).isNull()
        assertThat(NextBlock.outcome(plan(3), him, finished = 9).offeredDays).isEqualTo(4)
        // Already on 4 days: nothing more to offer at stage 3.
        val onFour = him.copy(trainingDays = PlanTestData.trainingDays(4))
        assertThat(NextBlock.outcome(plan(4, stage = 2), onFour, finished = 16).offeredDays).isNull()
        // Stage 3 -> 4 aims for 5 days.
        assertThat(NextBlock.outcome(plan(4, stage = 3), onFour, finished = 12).offeredDays).isEqualTo(5)
        // From 50 never more than 4.
        assertThat(NextBlock.outcome(plan(4, stage = 3), onFour.copy(age = 55), finished = 16).offeredDays).isNull()
    }

    @Test fun theOfferAddsOneDayAtMostPerBlock() {
        // Him on 3 days going stage 3 -> 4 (which aims for 5): only 4 is offered.
        val o = NextBlock.outcome(plan(3, stage = 3), him, finished = 9)
        assertThat(o.nextStage).isEqualTo(4)
        assertThat(o.offeredDays).isEqualTo(4)
        // On 4 days at stage 4 (stays 4 -> 5) with at least 75 %: 5 is offered.
        val onFour = him.copy(trainingDays = PlanTestData.trainingDays(4))
        assertThat(NextBlock.outcome(plan(4, stage = 4), onFour, finished = 12).offeredDays).isEqualTo(5)
        // From 50 never above 4, whatever the stage and the days.
        val older = him.copy(age = 55)
        assertThat(NextBlock.outcome(plan(3, stage = 3), older, finished = 12).offeredDays).isEqualTo(4)
        for (stage in 1..8) {
            assertThat(NextBlock.outcome(plan(4, stage = stage), older.copy(trainingDays = PlanTestData.trainingDays(4)), finished = 16).offeredDays)
                .isNull()
        }
    }

    @Test fun aLowBlockNeverOffersDays() {
        // 40 %: same stage; even when that stage aims for more days than the profile has.
        val o = NextBlock.outcome(plan(3, stage = 2), him, finished = 5)
        assertThat(o.nextStage).isEqualTo(2)
        assertThat(o.offeredDays).isNull()
    }

    @Test fun extraSessionsCountUpToThePlannedOnes() {
        val o = NextBlock.outcome(plan(2), her.copy(trainingDays = PlanTestData.trainingDays(2)), finished = 20)
        assertThat(o.done).isEqualTo(8)
        assertThat(o.planned).isEqualTo(8)
        // Her stage 2 aims for 3 days, more than her 2.
        assertThat(o.offeredDays).isEqualTo(3)
    }

    @Test fun suggestionsFollowTheHandoffWeeks() {
        assertThat(NextBlock.suggestedDays(Archetype.UPPER_MUSCLE, 4, emptySet()))
            .containsExactly(MONDAY, TUESDAY, THURSDAY, FRIDAY)
        assertThat(NextBlock.suggestedDays(Archetype.UPPER_MUSCLE, 5, setOf(MONDAY, TUESDAY, THURSDAY, FRIDAY)))
            .containsExactly(MONDAY, TUESDAY, THURSDAY, FRIDAY, SATURDAY)
        assertThat(NextBlock.suggestedDays(Archetype.GLUTES_BACK, 4, emptySet()))
            .containsExactly(MONDAY, TUESDAY, THURSDAY, SATURDAY)
    }

    @Test fun suggestionsKeepTheCurrentDaysWhenAValidSetAllowsIt() {
        // Her Mon Wed Fri: her week shifted by four days (Fri Sat Mon Wed) is the first shift keeping all three.
        assertThat(NextBlock.suggestedDays(Archetype.GLUTES_BACK, 4, setOf(MONDAY, WEDNESDAY, FRIDAY)))
            .containsExactly(FRIDAY, SATURDAY, MONDAY, WEDNESDAY)
        // Him Mon Wed Fri: no shift of his week keeps them; the first valid set holding them does.
        assertThat(NextBlock.suggestedDays(Archetype.UPPER_MUSCLE, 4, setOf(MONDAY, WEDNESDAY, FRIDAY)))
            .containsExactly(MONDAY, WEDNESDAY, FRIDAY, SATURDAY)
        // Tue Thu Sat for her: her week as it is holds them.
        assertThat(NextBlock.suggestedDays(Archetype.GLUTES_BACK, 4, setOf(TUESDAY, THURSDAY, SATURDAY)))
            .containsExactly(MONDAY, TUESDAY, THURSDAY, SATURDAY)
        // Him Wed Sat: his week shifted by one day (Tue Wed Fri Sat) holds them.
        assertThat(NextBlock.suggestedDays(Archetype.UPPER_MUSCLE, 4, setOf(WEDNESDAY, SATURDAY)))
            .containsExactly(TUESDAY, WEDNESDAY, FRIDAY, SATURDAY)
    }

    @Test fun everySuggestionIsAValidWeekOfTheOfferedDays() {
        val validSets = (1 until (1 shl 7)).map { mask ->
            DayOfWeek.entries.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.toSet()
        }.filter(ProfileRules::isValidTrainingDays)
        for (archetype in Archetype.entries) {
            for (count in 3..5) {
                for (current in validSets.filter { it.size < count }) {
                    val suggested = NextBlock.suggestedDays(archetype, count, current)
                    assertThat(suggested).hasSize(count)
                    assertThat(ProfileRules.isValidTrainingDays(suggested)).isTrue()
                    if (validSets.any { it.size == count && it.containsAll(current) }) {
                        assertThat(suggested).containsAtLeastElementsIn(current)
                    }
                }
            }
        }
    }
}
