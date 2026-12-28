package com.company.gymme.home.model

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.R
import com.company.gymme.home.model.DayState.DONE
import com.company.gymme.home.model.DayState.MISSED
import com.company.gymme.home.model.DayState.PLANNED
import com.company.gymme.home.model.DayState.REST
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import com.company.gymme.progress.model.LiftSeries
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class HomeStatsTest {
    private val wednesday = LocalDate.of(2026, 11, 11)
    private val monday = LocalDate.of(2026, 11, 9)
    private val monWedFri = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)

    @Test fun weekStates() {
        val week = HomeStats.week(listOf(monday), monWedFri, wednesday)
        assertThat(week.map { it.date }).isEqualTo((0L..6L).map { monday.plusDays(it) })
        assertThat(week.map { it.state }).containsExactly(DONE, REST, PLANNED, REST, PLANNED, REST, REST).inOrder()
        assertThat(week.map { it.isToday }).containsExactly(false, false, true, false, false, false, false).inOrder()
    }

    @Test fun pastTrainingDayWithoutSessionIsMissed() {
        val week = HomeStats.week(emptyList(), monWedFri, wednesday)
        assertThat(week[0].state).isEqualTo(MISSED)
        assertThat(week[2].state).isEqualTo(PLANNED)
    }

    @Test fun sessionOnARestDayIsDone() {
        val week = HomeStats.week(listOf(monday.plusDays(1)), monWedFri, wednesday)
        assertThat(week[1].state).isEqualTo(DONE)
    }

    @Test fun sundayIsTheLastDayOfItsWeek() {
        val sunday = LocalDate.of(2026, 11, 15)
        val week = HomeStats.week(emptyList(), monWedFri, sunday)
        assertThat(week.first().date).isEqualTo(monday)
        assertThat(week[6].date).isEqualTo(sunday)
        assertThat(week[6].isToday).isTrue()
        assertThat(week.count { it.isToday }).isEqualTo(1)
    }

    @Test fun weekAcrossYear() {
        val week = HomeStats.week(emptyList(), monWedFri, LocalDate.of(2027, 1, 1))
        assertThat(week.first().date).isEqualTo(LocalDate.of(2026, 12, 28))
        assertThat(week.last().date).isEqualTo(LocalDate.of(2027, 1, 3))
    }

    @Test fun noTrainingDaysIsOnlyDoneOrRest() {
        val week = HomeStats.week(listOf(monday), emptySet(), wednesday)
        assertThat(week.map { it.state }).containsExactly(DONE, REST, REST, REST, REST, REST, REST).inOrder()
    }

    private fun point(session: String, at: Long, record: Boolean) = LiftPoint(session, at, 20.0, 10, null, record)

    @Test fun latestRecordIsTheMostRecent() {
        val a = LiftSeries("a", LiftMeasure.WEIGHT, listOf(point("s1", 1, false), point("s2", 5, true)))
        val b = LiftSeries("b", LiftMeasure.REPS, listOf(point("s1", 1, false), point("s3", 9, true), point("s4", 12, false)))
        val record = HomeStats.latestRecord(listOf(a, b))
        assertThat(record).isEqualTo(LatestRecord("b", LiftMeasure.REPS, point("s3", 9, true)))
    }

    @Test fun latestRecordTieTakesTheSmallerId() {
        val b = LiftSeries("b", LiftMeasure.WEIGHT, listOf(point("s1", 1, false), point("s2", 5, true)))
        val a = LiftSeries("a", LiftMeasure.WEIGHT, listOf(point("s1", 1, false), point("s2", 5, true)))
        assertThat(HomeStats.latestRecord(listOf(b, a))!!.exerciseId).isEqualTo("a")
    }

    @Test fun noRecordIsNull() {
        val a = LiftSeries("a", LiftMeasure.WEIGHT, listOf(point("s1", 1, false)))
        assertThat(HomeStats.latestRecord(listOf(a))).isNull()
        assertThat(HomeStats.latestRecord(emptyList())).isNull()
    }

    @Test fun tipIndexFollowsTheDate() {
        assertThat(HomeStats.tipIndex(wednesday)).isEqualTo(Math.floorMod(wednesday.toEpochDay(), 14L).toInt())
        val indexes = (0L until 30L).map { HomeStats.tipIndex(wednesday.plusDays(it)) }
        assertThat(indexes.all { it in 0..13 }).isTrue()
        indexes.zipWithNext().forEach { (a, b) -> assertThat(a).isNotEqualTo(b) }
    }

    private fun tips(): Array<String> =
        ApplicationProvider.getApplicationContext<Application>().resources.getStringArray(R.array.home_tips)

    @Test @Config(qualifiers = "en") fun fourteenTipsInEnglish() {
        assertThat(tips().size).isEqualTo(HomeStats.TIP_COUNT)
    }

    // The first tip is checked too, so a missing translation falling back to English does not pass.
    @Test @Config(qualifiers = "fr") fun fourteenTipsInFrench() {
        assertThat(tips().size).isEqualTo(HomeStats.TIP_COUNT)
        assertThat(tips().first()).startsWith("Les courbatures")
    }

    @Test @Config(qualifiers = "ar") fun fourteenTipsInArabic() {
        assertThat(tips().size).isEqualTo(HomeStats.TIP_COUNT)
        assertThat(tips().first()).doesNotContain("Soreness")
    }
}
