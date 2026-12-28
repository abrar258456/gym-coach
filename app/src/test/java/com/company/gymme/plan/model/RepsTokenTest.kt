package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Measure
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class RepsTokenTest {

    @Test fun parsesEveryGrammarForm() {
        assertThat(RepsTokens.parse("8-12")).isEqualTo(RepsToken.Reps(8, 12, perSide = false))
        assertThat(RepsTokens.parse("10")).isEqualTo(RepsToken.Reps(10, 10, perSide = false))
        assertThat(RepsTokens.parse("10-12/side")).isEqualTo(RepsToken.Reps(10, 12, perSide = true))
        assertThat(RepsTokens.parse("20-30s")).isEqualTo(RepsToken.Seconds(20, 30, perSide = false))
        assertThat(RepsTokens.parse("30s")).isEqualTo(RepsToken.Seconds(30, 30, perSide = false))
        assertThat(RepsTokens.parse("20-30s/side")).isEqualTo(RepsToken.Seconds(20, 30, perSide = true))
        assertThat(RepsTokens.parse("5min")).isEqualTo(RepsToken.Minutes(5))
    }

    @Test fun rejectsInvalidTokens() {
        listOf(
            "12-8", "0", "abc", "", " 8-12", "8-12 ", "8 - 12", "-5", "8-", "101", "1-101",
            "4s", "3601s", "0min", "61min", "5min/side", "8-12/SIDE", "8-12x", "08-12",
        ).forEach { assertWithMessage(it).that(RepsTokens.parse(it)).isNull() }
    }

    @Test fun acceptsBoundaries() {
        assertThat(RepsTokens.parse("1-100")).isEqualTo(RepsToken.Reps(1, 100, perSide = false))
        assertThat(RepsTokens.parse("5-3600s")).isEqualTo(RepsToken.Seconds(5, 3600, perSide = false))
        assertThat(RepsTokens.parse("60min")).isEqualTo(RepsToken.Minutes(60))
    }

    @Test fun fitsPerMeasure() {
        val tokenFor = mapOf(
            Measure.REPS to "8-12",
            Measure.REPS_PER_SIDE to "10-12/side",
            Measure.DURATION_SEC to "20-30s",
            Measure.DURATION_PER_SIDE_SEC to "20-30s/side",
        )
        tokenFor.forEach { (measure, text) ->
            val token = RepsTokens.parse(text)!!
            Measure.entries.forEach { m ->
                assertWithMessage("$text vs $m").that(RepsTokens.fits(token, m, warmupOnly = false)).isEqualTo(m == measure)
                assertWithMessage("$text vs warm-up $m").that(RepsTokens.fits(token, m, warmupOnly = true)).isFalse()
            }
        }
    }

    @Test fun minutesOnlyFitsWarmupOnly() {
        val minutes = RepsTokens.parse("5min")!!
        Measure.entries.forEach { m ->
            assertWithMessage(m.name).that(RepsTokens.fits(minutes, m, warmupOnly = false)).isFalse()
        }
        assertThat(RepsTokens.fits(minutes, Measure.DURATION_SEC, warmupOnly = true)).isTrue()
    }

    @Test fun theFinisherTakesMinutesOnly() {
        assertThat(RepsTokens.fits(RepsTokens.parse("20min")!!, Measure.DURATION_SEC, warmupOnly = false, finisherOnly = true)).isTrue()
        assertThat(RepsTokens.fits(RepsTokens.parse("20-30s")!!, Measure.DURATION_SEC, warmupOnly = false, finisherOnly = true)).isFalse()
        assertThat(RepsTokens.fits(RepsTokens.parse("20min")!!, Measure.DURATION_SEC, warmupOnly = false)).isFalse()
    }

    @Test fun lowerBound() {
        assertThat(RepsTokens.lowerBound(RepsTokens.parse("8-12")!!)).isEqualTo(8)
        assertThat(RepsTokens.lowerBound(RepsTokens.parse("10-12/side")!!)).isEqualTo(10)
        assertThat(RepsTokens.lowerBound(RepsTokens.parse("20-30s/side")!!)).isEqualTo(20)
        assertThat(RepsTokens.lowerBound(RepsTokens.parse("5min")!!)).isEqualTo(300)
    }

    @Test fun forMeasureMovesTheSideSuffixOfRepsOnly() {
        assertThat(RepsTokens.forMeasure("8-12/side", Measure.REPS)).isEqualTo("8-12")
        assertThat(RepsTokens.forMeasure("8-12", Measure.REPS_PER_SIDE)).isEqualTo("8-12/side")
        assertThat(RepsTokens.forMeasure("8-12/side", Measure.REPS_PER_SIDE)).isEqualTo("8-12/side")
        assertThat(RepsTokens.forMeasure("8-12", Measure.REPS)).isEqualTo("8-12")
        // Timed tokens and a reps token for a timed exercise are left as they are.
        assertThat(RepsTokens.forMeasure("20-30s", Measure.DURATION_SEC)).isEqualTo("20-30s")
        assertThat(RepsTokens.forMeasure("15-20s/side", Measure.REPS)).isEqualTo("15-20s/side")
        assertThat(RepsTokens.forMeasure("8-12", Measure.DURATION_SEC)).isEqualTo("8-12")
    }
}
