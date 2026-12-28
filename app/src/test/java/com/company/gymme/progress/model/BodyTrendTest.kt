package com.company.gymme.progress.model

import com.company.gymme.data.body.BodyMetric
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class BodyTrendTest {
    private val day = LocalDate.of(2026, 11, 1)

    @Test fun emptyIsAllNull() {
        assertThat(BodyTrend.of(emptyList())).isEqualTo(BodyTrend(null, null, null, null))
    }

    @Test fun oneEntryHasNoChange() {
        val trend = BodyTrend.of(listOf(BodyMetric(day, 80.5, 92)))
        assertThat(trend).isEqualTo(BodyTrend(latestWeight = 80.5, weightChange = null, latestWaist = 92, waistChange = null))
    }

    @Test fun changeIsLatestMinusFirstPerValue() {
        val trend = BodyTrend.of(
            listOf(
                BodyMetric(day, 82.0, 94),
                BodyMetric(day.plusDays(3), 81.2, null),
                BodyMetric(day.plusDays(6), 80.5, 92),
            ),
        )
        assertThat(trend.latestWeight).isEqualTo(80.5)
        assertThat(trend.weightChange).isEqualTo(-1.5)
        assertThat(trend.latestWaist).isEqualTo(92)
        assertThat(trend.waistChange).isEqualTo(-2)
    }
}
