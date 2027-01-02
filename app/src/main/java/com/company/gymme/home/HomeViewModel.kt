package com.company.gymme.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.home.model.DayState
import com.company.gymme.home.model.HomeStats
import com.company.gymme.home.model.RecoveryMap
import com.company.gymme.home.model.WeekDay
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.profile.model.Sex
import com.company.gymme.progress.model.Badge
import com.company.gymme.progress.model.Badges
import com.company.gymme.progress.model.BodyTrend
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import com.company.gymme.progress.model.MonthRecap
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.reminder.ReminderRules
import com.company.gymme.reminder.Reminders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** The latest personal record; [name] is in the app language. */
data class RecordCard(val exerciseId: String, val name: String, val measure: LiftMeasure, val point: LiftPoint)

data class HomeUiState(
    val loading: Boolean = true,
    /** Today in the device zone. */
    val today: LocalDate = LocalDate.ofEpochDay(0),
    val name: String = "",
    val workoutsThisMonth: Int = 0,
    val streakWeeks: Int = 0,
    val prCount: Int = 0,
    /** Monday to Sunday of this week. */
    val week: List<WeekDay> = emptyList(),
    val weekDone: Int = 0,
    val weekTarget: Int = 0,
    val body: BodyTrend = BodyTrend(null, null, null, null),
    val record: RecordCard? = null,
    /** A badge earned in the last days. */
    val newBadge: Badge? = null,
    val tipIndex: Int = 0,
    /** Which outline the body maps use; null without a profile. */
    val sex: Sex? = null,
    /** What each muscle did in the last 7 days. */
    val recovery: RecoveryMap = RecoveryMap(),
    val lastCheckIn: LocalDate? = null,
    /** The check-in banner is shown. */
    val checkInDue: Boolean = false,
    /** Last month's figures, during the first days of a month and only after a month with a session. */
    val recap: MonthRecap? = null,
)

/** The Home page's figures: regularity, this week, body trend and latest record, all computed on device. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    auth: AuthRepository,
    workouts: WorkoutRepository,
    body: BodyMetricRepository,
    profiles: ProfileRepository,
    exercises: ExerciseRepository,
    private val reminders: Reminders,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val language = MutableStateFlow(currentLanguage())

    val uiState: StateFlow<HomeUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(HomeUiState(loading = false))
            } else {
                combine(
                    workouts.observeFinished(uid), body.observe(uid), profiles.observe(uid), exercises.observeAll(),
                    language,
                ) { sessions, metrics, profile, library, lang ->
                    val zone = ZoneId.systemDefault()
                    val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
                    val byId = library.associateBy { it.id }
                    val trainingDays = profile?.trainingDays.orEmpty()
                    val summary = ProgressStats.summarize(sessions, byId, trainingDays.size, today, zone)
                    val sessionDates = sessions
                        .filter { it.finishedAt != null }
                        .map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
                    val week = HomeStats.week(sessionDates, trainingDays, today)
                    HomeUiState(
                        loading = false,
                        today = today,
                        name = profile?.name.orEmpty(),
                        workoutsThisMonth = summary.workoutsThisMonth,
                        streakWeeks = summary.streakWeeks,
                        prCount = summary.prCount,
                        week = week,
                        weekDone = week.count { it.state == DayState.DONE },
                        weekTarget = trainingDays.size,
                        body = BodyTrend.of(metrics),
                        record = HomeStats.latestRecord(summary.lifts)?.let {
                            val name = byId[it.exerciseId]?.name?.forLanguage(lang) ?: it.exerciseId
                            RecordCard(it.exerciseId, name, it.measure, it.point)
                        },
                        newBadge = Badges.latestNew(
                            Badges.of(sessions, metrics.map { it.date }, trainingDays.size, today, zone), today,
                        ),
                        tipIndex = HomeStats.tipIndex(today),
                        sex = profile?.sex,
                        recovery = RecoveryMap.of(sessions, byId, today, zone),
                        lastCheckIn = metrics.lastOrNull()?.date,
                        recap = if (today.dayOfMonth > RECAP_DAYS) {
                            null
                        } else {
                            MonthRecap.of(sessions, byId, metrics, YearMonth.from(today).minusMonths(1), zone)
                                .takeIf { it.sessions > 0 }
                        },
                    )
                }.combine(reminders.settings) { state, settings ->
                    state.copy(checkInDue = ReminderRules.showsBanner(state.lastCheckIn, settings, state.today))
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /** Re-reads the app language; the record's exercise name follows it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    /** "Later" on the check-in banner: hidden until tomorrow. */
    fun hideCheckIn() {
        val today = uiState.value.today
        reminders.update { it.copy(bannerHiddenOn = today) }
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private companion object {
        /** Last month's recap card shows on the first days of a month. */
        const val RECAP_DAYS = 7
    }
}
