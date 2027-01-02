package com.company.gymme.today

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanEstimate
import com.company.gymme.plan.model.WeekGuide
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Profile
import java.time.LocalDate

/** What Home and the widget say about the plan's next day. */
object TodayPlans {
    /** [gymDay] as it will start: its [homeDay] version when training at home, with this week's sets. */
    fun day(gymDay: PlanDay, homeDay: PlanDayVariant?, guide: WeekGuide?): PlanDay {
        // The home version has no finisher of its own.
        val placeDay = homeDay?.let { gymDay.copy(warmup = it.warmup, exercises = it.exercises, finisher = null) } ?: gymDay
        return guide?.let { placeDay.copy(exercises = it.dose.applyTo(placeDay.exercises)) } ?: placeDay
    }

    /** The latest planned session of any plan is the one to check: if any finished today, it did. */
    fun mode(profile: Profile, lastPlannedDay: LocalDate?, today: LocalDate): TodayMode = when {
        lastPlannedDay == today -> TodayMode.DONE
        today.dayOfWeek in profile.trainingDays -> TodayMode.TRAIN
        else -> TodayMode.REST
    }

    /** [day] comes from [TodayPlans.day]; the 20-minute version is left out. */
    fun of(planId: String, dayIndex: Int, day: PlanDay, mode: TodayMode, profile: Profile, library: Map<String, Exercise>) = TodayPlan(
        planId = planId,
        dayIndex = dayIndex,
        exerciseIds = day.exercises.map { it.exerciseId },
        mode = mode,
        walkTip = Goal.LOSE_FAT in profile.goals && mode != TodayMode.TRAIN,
        exerciseCount = day.exercises.size,
        setCount = PlanEstimate.setCount(day),
        estimatedMinutes = PlanEstimate.minutes(day, library),
        focusAreas = PlanEstimate.focusAreas(day, library),
        muscles = PlanEstimate.muscles(day, library),
        dayName = day.name,
        walkMinutes = PlanEstimate.finisherMinutes(day),
    )
}
