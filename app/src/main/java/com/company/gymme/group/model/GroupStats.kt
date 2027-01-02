package com.company.gymme.group.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.workout.model.WorkoutSession
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** How far the group is: [done] of [target] sessions, members or weeks. */
data class ChallengeProgress(val done: Int, val target: Int) {
    val reached: Boolean get() = done >= target
    val fraction: Float get() = if (target <= 0) 0f else (done.toFloat() / target).coerceIn(0f, 1f)
}

/** The group's figures, computed on each phone from the members' cards. */
object GroupStats {
    /** Rules allow 26 weeks in a card, so a group streak never shows more. */
    const val WEEKS_SHARED = 26
    private const val RECORDS_PER_SESSION = 3

    fun weekOf(date: LocalDate): String = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()

    /** My card from my finished sessions. */
    fun card(
        name: String,
        sessions: List<WorkoutSession>,
        exercises: Map<String, Exercise>,
        trainingDays: Int,
        joinedWeek: String,
        today: LocalDate,
        zone: ZoneId,
    ): GroupCard {
        val summary = ProgressStats.summarize(sessions, exercises, trainingDays, today, zone)
        val week = weekOf(today)
        val oldest = weekOf(today.minusWeeks(WEEKS_SHARED - 1L))
        val dates = sessions.filter { it.finishedAt != null }.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }.distinct()
        return GroupCard(
            name = name.trim(),
            streakWeeks = summary.streakWeeks,
            workoutsThisMonth = summary.workoutsThisMonth,
            month = YearMonth.from(today).toString(),
            prCount = summary.prCount,
            weekStart = week,
            weekDone = dates.count { weekOf(it) == week },
            weekPlanned = maxOf(1, trainingDays),
            activeWeeks = dates.map(::weekOf).distinct().filter { it in oldest..week }.sortedDescending(),
            joinedWeek = joinedWeek,
        )
    }

    /**
     * What to announce for the sessions finished after [since], oldest first: the session, then its records (the
     * exercise only, never the weight). Ids come from the session, so posting twice changes nothing. Past sessions
     * added by hand are not announced.
     */
    fun announcements(uid: String, sessions: List<WorkoutSession>, exercises: Map<String, Exercise>, since: Long): List<GroupEvent> {
        val fresh = sessions.filter { !it.manual && (it.finishedAt ?: 0) > since }.sortedBy { it.finishedAt }
        if (fresh.isEmpty()) return emptyList()
        val records = ProgressStats.summarize(sessions, exercises, 0, LocalDate.ofEpochDay(0), ZoneId.of("UTC")).lifts
            .flatMap { lift -> lift.points.filter { it.isRecord }.map { it.sessionId to lift.exerciseId } }
            .groupBy({ it.first }, { it.second })
        return fresh.flatMap { s ->
            val end = s.finishedAt ?: return@flatMap emptyList()
            val minutes = ((end - s.startedAt) / 60_000).coerceIn(0, 24 * 60).toInt()
            listOf(
                GroupEvent("workout-${s.id}", GroupEventType.WORKOUT_DONE, uid, mapOf("exercises" to s.loggedExerciseCount, "minutes" to minutes), end),
            ) + records[s.id].orEmpty().sorted().take(RECORDS_PER_SESSION).map {
                GroupEvent("record-${s.id}-$it", GroupEventType.RECORD, uid, mapOf("exerciseId" to it), end)
            }
        }
    }

    /** [cards] are the cards of the current members; [members] may be higher while a new member's card is missing. */
    fun progress(challenge: Challenge, cards: Collection<GroupCard>, members: Int, today: LocalDate): ChallengeProgress = when (challenge.type) {
        ChallengeType.TOGETHER -> ChallengeProgress(cards.sumOf { it.workoutsIn(YearMonth.from(today).toString()) }, challenge.target)
        ChallengeType.PERFECT_WEEK -> {
            val week = weekOf(today)
            ChallengeProgress(cards.count { it.doneIn(week) >= it.weekPlanned }, members)
        }
        ChallengeType.STREAK -> ChallengeProgress(streak(cards, today), challenge.target)
    }

    /**
     * Weeks in a row in which everybody trained. The current week counts once everybody has trained in it. The week
     * somebody joins never counts against them, and weeks trained before joining do not count for the group.
     */
    fun streak(cards: Collection<GroupCard>, today: LocalDate): Int {
        fun everybody(week: String): Boolean {
            val active = cards.filter { it.joinedWeek <= week && week in it.activeWeeks }
            return active.isNotEmpty() && cards.all { it.joinedWeek >= week || it in active }
        }
        // In the current week a newcomer without a session yet is only "not done", so the week waits for them.
        val current = LocalDate.parse(weekOf(today))
        var weeks = if (cards.isNotEmpty() && cards.all { current.toString() in it.activeWeeks }) 1 else 0
        var week = current.minusWeeks(1)
        while (everybody(week.toString())) {
            weeks++
            week = week.minusWeeks(1)
        }
        return weeks
    }

    /** The id of the "challenge reached" event: the same on every phone, and new for each period. */
    fun doneId(challenge: Challenge, cards: Collection<GroupCard>, today: LocalDate): String = when (challenge.type) {
        ChallengeType.TOGETHER -> "done-TOGETHER-${challenge.target}-${YearMonth.from(today)}"
        ChallengeType.PERFECT_WEEK -> "done-PERFECT_WEEK-${weekOf(today)}"
        ChallengeType.STREAK -> {
            val current = weekOf(today)
            val length = streak(cards, today)
            val last = if (cards.all { current in it.activeWeeks }) 0 else 1
            "done-STREAK-${challenge.target}-${LocalDate.parse(current).minusWeeks(last + length - 1L)}"
        }
    }
}
