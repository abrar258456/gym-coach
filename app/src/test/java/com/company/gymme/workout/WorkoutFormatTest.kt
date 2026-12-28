package com.company.gymme.workout

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Test

class WorkoutFormatTest {
    private val zone = ZoneId.of("UTC")
    private fun at(day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 10, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun minutesFloorAtLeastOne() {
        assertThat(WorkoutFormat.minutes(0, 0)).isEqualTo(1)
        assertThat(WorkoutFormat.minutes(0, 59_999)).isEqualTo(1)
        assertThat(WorkoutFormat.minutes(0, 119_999)).isEqualTo(1)
        assertThat(WorkoutFormat.minutes(0, 120_000)).isEqualTo(2)
        assertThat(WorkoutFormat.minutes(1_000, 0)).isEqualTo(1)
    }

    @Test fun elapsedFormats() {
        assertThat(WorkoutFormat.elapsed(725_000)).isEqualTo("12:05")
        assertThat(WorkoutFormat.elapsed(3_725_000)).isEqualTo("1:02:05")
        assertThat(WorkoutFormat.elapsed(-5)).isEqualTo("0:00")
    }

    @Test fun dateUsesLatinDigitsInArabic() {
        val text = WorkoutFormat.date(at(28, 9, 0), zone, Locale.forLanguageTag("ar"))
        assertThat(text.none { it in '\u0660'..'\u0669' }).isTrue()
        assertThat(text).contains("28")
    }

    @Test fun startLabelShowsTimeToday() {
        val label = WorkoutFormat.startLabel(at(28, 9, 5), at(28, 18, 0), zone, Locale.US)
        assertThat(label).contains("9:05")
    }

    @Test fun startLabelShowsDateOnAnotherDay() {
        val started = at(27, 23, 50)
        val label = WorkoutFormat.startLabel(started, at(28, 0, 10), zone, Locale.US)
        assertThat(label).isEqualTo(WorkoutFormat.date(started, zone, Locale.US))
    }

    @Test fun startLabelUsesLatinDigitsInArabic() {
        val label = WorkoutFormat.startLabel(at(28, 9, 5), at(28, 18, 0), zone, Locale.forLanguageTag("ar"))
        assertThat(label.none { it in '\u0660'..'\u0669' }).isTrue()
    }

    @Test fun weightTextDropsTrailingZero() {
        assertThat(WorkoutFormat.weightText(20.0)).isEqualTo("20")
        assertThat(WorkoutFormat.weightText(22.5)).isEqualTo("22.5")
        assertThat(WorkoutFormat.weightText(0.0)).isEqualTo("0")
        assertThat(WorkoutFormat.weightText(300.0)).isEqualTo("300")
    }
}
