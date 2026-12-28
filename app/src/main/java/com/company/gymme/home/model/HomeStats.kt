package com.company.gymme.home.model

import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import com.company.gymme.progress.model.LiftSeries
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class DayState { DONE, PLANNED, MISSED, REST }

data class WeekDay(val date: LocalDate, val state: DayState, val isToday: Boolean)

data class LatestRecord(val exerciseId: String, val measure: LiftMeasure, val point: LiftPoint)

/** Pure figures of the Home page: the week strip, the latest record and the tip of the day. */
object HomeStats {
    const val TIP_COUNT = 14

    /**
     * Monday to Sunday of [today]'s week: DONE when a session started that day, else PLANNED (today or later)
     * or MISSED (before today) on a training day, else REST.
     */
    fun week(sessionDates: Collection<LocalDate>, trainingDays: Set<DayOfWeek>, today: LocalDate): List<WeekDay> {
        val done = sessionDates.toSet()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L until 7L).map { offset ->
            val date = monday.plusDays(offset)
            val state = when {
                date in done -> DayState.DONE
                date.dayOfWeek !in trainingDays -> DayState.REST
                date >= today -> DayState.PLANNED
                else -> DayState.MISSED
            }
            WeekDay(date, state, date == today)
        }
    }

    /** The record point with the latest start; a tie goes to the smallest exercise id; null without any record. */
    fun latestRecord(lifts: List<LiftSeries>): LatestRecord? = lifts
        .flatMap { series -> series.points.filter { it.isRecord }.map { LatestRecord(series.exerciseId, series.measure, it) } }
        .minWithOrNull(compareByDescending<LatestRecord> { it.point.startedAt }.thenBy { it.exerciseId })

    /** One tip per day, in turn. */
    fun tipIndex(today: LocalDate, count: Int = TIP_COUNT): Int = Math.floorMod(today.toEpochDay(), count.toLong()).toInt()
}
