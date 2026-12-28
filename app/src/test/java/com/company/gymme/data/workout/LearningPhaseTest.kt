package com.company.gymme.data.workout

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class LearningPhaseTest {
    private val start = LocalDate.of(2026, 1, 1)

    @Test fun isLearningBoundaries() {
        assertThat(LearningPhase.isLearning(start, start.plusDays(13))).isTrue()
        assertThat(LearningPhase.isLearning(start, start.plusDays(14))).isFalse()
        assertThat(LearningPhase.isLearning(null, start)).isTrue()
    }

    @Test fun sessionDateUsesTheGivenZone() {
        val ms = LocalDate.of(2026, 1, 1).atTime(23, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertThat(LearningPhase.sessionDate(ms, ZoneOffset.ofHours(2))).isEqualTo(LocalDate.of(2026, 1, 2))
        assertThat(LearningPhase.sessionDate(null, ZoneOffset.UTC)).isNull()
    }
}
