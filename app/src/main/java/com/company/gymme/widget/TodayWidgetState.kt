package com.company.gymme.widget

import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.home.model.DayState
import com.company.gymme.home.model.HomeStats
import com.company.gymme.home.model.WeekDay
import com.company.gymme.plan.model.WeekGuide
import com.company.gymme.profile.model.Place
import com.company.gymme.today.TodayMode
import com.company.gymme.today.TodayPlan
import com.company.gymme.today.TodayPlans
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** What the home-screen widget shows. It never holds a name, a weight or a measure. */
sealed interface TodayWidgetState {
    /** Signed out, or the profile is not filled in yet. */
    data object NoProfile : TodayWidgetState
    data object NoPlan : TodayWidgetState

    /** [inProgress] wins over the plan: starting anything else would only resume that session. */
    data class Today(
        val inProgress: Boolean,
        val plan: TodayPlan?,
        /** Monday to Sunday. */
        val week: List<WeekDay>,
        val weekTarget: Int,
    ) : TodayWidgetState {
        val weekDone: Int get() = week.count { it.state == DayState.DONE }

        /** Only when there is something to do now: a rest day stays a rest day. */
        val canStart: Boolean get() = inProgress || plan?.mode == TodayMode.TRAIN
    }
}

/** The widget's state from the phone's own data, at the profile's usual place. */
class TodayWidgetSource @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val plans: PlanRepository,
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository,
    private val clock: Clock,
) {
    /** "Today" is read at each change of the data; a new day needs a new collection. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<TodayWidgetState> = auth.currentUid.flatMapLatest { uid ->
        if (uid == null) {
            flowOf(TodayWidgetState.NoProfile)
        } else {
            combine(
                profiles.observe(uid), plans.observeActive(uid), workouts.observeActive(uid), workouts.observeFinished(uid),
                exercises.observeAll(),
            ) { profile, plan, active, finished, library ->
                if (profile == null) return@combine TodayWidgetState.NoProfile
                if (plan == null && active == null) return@combine TodayWidgetState.NoPlan
                val today = day(clock.now())
                val todayPlan = plan?.let {
                    val dayIndex = plans.nextDayIndex(it, plans.lastPlanDayId(uid, it.id))
                    val gymDay = it.days.getOrNull(dayIndex) ?: return@let null
                    val homeDay = if (profile.defaultPlace == Place.HOME) plans.homeDays(it, profile).getOrNull(dayIndex) else null
                    val day = TodayPlans.day(gymDay, homeDay, WeekGuide.forPlan(it, today, plans.firstPlanStart(uid)))
                    val mode = TodayPlans.mode(profile, plans.lastPlannedFinishedAt(uid)?.let(::day), today)
                    TodayPlans.of(it.id, dayIndex, day, mode, profile, library.associateBy { e -> e.id })
                }
                val week = HomeStats.week(finished.map { day(it.startedAt) }, profile.trainingDays, today)
                TodayWidgetState.Today(active != null, todayPlan, week, profile.trainingDays.size)
            }
        }
    }.distinctUntilChanged()

    private fun day(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
}
