package com.company.gymme.progress

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class ChartScaleTest {
    private val start = LocalDate.of(2026, 10, 1)

    @Test fun labelSpacingKeepsAtMostFourLabels() {
        assertThat(ChartScale.labelSpacing(start, start.plusDays(1))).isEqualTo(1)
        assertThat(ChartScale.labelSpacing(start, start.plusDays(3))).isEqualTo(1)
        assertThat(ChartScale.labelSpacing(start, start.plusDays(30))).isEqualTo(10)
        assertThat(ChartScale.labelSpacing(start, start.plusDays(31))).isEqualTo(11)
    }

    @Test fun yRangeLeavesRoomAndNeverGoesBelowZero() {
        assertThat(ChartScale.yRange(listOf(70.0, 72.0))).isEqualTo(69.0 to 73.0)
        assertThat(ChartScale.yRange(listOf(80.0, 80.0))).isEqualTo(79.0 to 81.0)
        assertThat(ChartScale.yRange(listOf(0.0, 5.0))).isEqualTo(0.0 to 6.0)
    }

    @Test fun wholeStepIsAWholeNumberGivingAtMostFiveLabels() {
        assertThat(ChartScale.wholeStep(79.0, 81.0)).isEqualTo(1.0)
        assertThat(ChartScale.wholeStep(80.0, 95.0)).isEqualTo(4.0)
    }
}
