package com.company.gymme.progress.model

import com.company.gymme.data.workout.LearningPhase
import com.company.gymme.workout.model.WorkoutSession
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** What badges reward: coming regularly, never lifting heavy. [levels] go up. */
enum class BadgeFamily(val levels: List<Int>) {
    FIRST_STEPS(listOf(1)),
    SESSIONS(listOf(1, 10, 25, 50, 100, 200)),
    WEEKS(listOf(2, 4, 8, 12, 26, 52)),
    CHECK_INS(listOf(1, 4, 12, 24)),
}

/** [earnedOn] is null until the badge is earned. */
data class Badge(val family: BadgeFamily, val level: Int, val earnedOn: LocalDate?)

/** One family: its badges and [value], how far the user is today (the current streak for the weeks). */
data class BadgeRow(val family: BadgeFamily, val value: Int, val badges: List<Badge>) {
    /** The next badge to earn; null once they are all earned. */
    val next: Badge? get() = badges.firstOrNull { it.earnedOn == null }
}

/** Badges are computed from the history each time and never stored, so they survive a reinstall and follow a deletion. */
object Badges {
    /** Home shows a new badge for this many days, the first one included. */
    private const val NEW_DAYS = 7L

    fun of(
        sessions: List<WorkoutSession>,
        checkIns: Collection<LocalDate>,
        trainingDays: Int,
        today: LocalDate,
        zone: ZoneId,
    ): List<BadgeRow> {
        fun day(epochMs: Long) = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val finished = sessions.filter { it.finishedAt != null }
        val dates = finished.map { day(it.startedAt) }.sorted()
        val learningEnd = LearningPhase.sessionDate(finished.mapNotNull { it.finishedAt }.minOrNull(), zone)?.plusDays(LearningPhase.DAYS)
        val firstSteps = learningEnd?.let { end -> dates.firstOrNull { it >= end } }
        val checkInDays = checkIns.distinct().sorted()
        val reached = weeksReached(dates, ProgressStats.weekBar(trainingDays))
        return listOf(
            row(BadgeFamily.FIRST_STEPS, if (firstSteps == null) 0 else 1) { firstSteps },
            row(BadgeFamily.SESSIONS, dates.size) { dates.getOrNull(it - 1) },
            row(BadgeFamily.WEEKS, ProgressStats.streak(dates, trainingDays, today)) { reached[it] },
            row(BadgeFamily.CHECK_INS, checkInDays.size) { checkInDays.getOrNull(it - 1) },
        )
    }

    /** The latest badge of the last days, for Home; of several on one day, the one hardest to get. */
    fun latestNew(rows: List<BadgeRow>, today: LocalDate): Badge? = rows
        .flatMap { it.badges }
        .filter { badge -> badge.earnedOn?.let { it <= today && it > today.minusDays(NEW_DAYS) } == true }
        .maxWithOrNull(compareBy<Badge>({ it.earnedOn }, { it.family.levels.indexOf(it.level) }, { it.family }))

    private fun row(family: BadgeFamily, value: Int, earnedOn: (Int) -> LocalDate?) =
        BadgeRow(family, value, family.levels.map { Badge(family, it, earnedOn(it)) })

    /** The first day each streak length was reached: the day its last week got its [bar]-th session. */
    private fun weeksReached(dates: List<LocalDate>, bar: Int): Map<Int, LocalDate> {
        val weeks = dates.groupBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            .filterValues { it.size >= bar }
            .toSortedMap()
        val reached = mutableMapOf<Int, LocalDate>()
        var previous: LocalDate? = null
        var length = 0
        for ((monday, days) in weeks) {
            length = if (previous?.plusWeeks(1) == monday) length + 1 else 1
            previous = monday
            reached.putIfAbsent(length, days[bar - 1])
        }
        return reached
    }
}
