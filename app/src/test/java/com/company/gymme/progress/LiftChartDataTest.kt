package com.company.gymme.progress

import com.company.gymme.progress.model.LiftPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class LiftChartDataTest {
    private val zone = ZoneOffset.UTC
    private fun at(day: Int, hour: Int) = LocalDate.of(2026, 11, day).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun p(day: Int, hour: Int, kg: Double, record: Boolean = false) =
        LiftPoint("s$day$hour", at(day, hour), kg, 10, null, record)

    @Test fun sameDayKeepsMaxNotLast() {
        val pts = listOf(p(1, 9, 20.0), p(2, 9, 30.0, true), p(2, 18, 25.0), p(3, 9, 22.0))
        assertThat(maxPerDay(pts, zone)).containsExactly(
            LocalDate.of(2026, 11, 1) to 20.0, LocalDate.of(2026, 11, 2) to 30.0, LocalDate.of(2026, 11, 3) to 22.0,
        ).inOrder()
    }

    @Test fun recordDotSitsOnTheLine() {
        val pts = listOf(p(1, 9, 20.0, true), p(1, 18, 25.0, true), p(2, 9, 22.0))
        val line = maxPerDay(pts, zone).toMap()
        val dots = maxPerDay(pts.filter { it.isRecord }, zone)
        assertThat(dots).containsExactly(LocalDate.of(2026, 11, 1) to 25.0)
        dots.forEach { (d, v) -> assertThat(line[d]).isEqualTo(v) }
    }

    @Test fun twoSessionsOnOneDayAreOneChartPoint() {
        assertThat(maxPerDay(listOf(p(1, 9, 20.0), p(1, 18, 25.0)), zone)).hasSize(1)
    }
}
