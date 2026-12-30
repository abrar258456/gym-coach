package com.company.gymme.home

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.home.model.DayState
import com.company.gymme.home.model.HomeStats
import com.company.gymme.home.model.MuscleLoad
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.seed
import com.company.gymme.testing.testReminders
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class HomeViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var body: BodyMetricRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 11) // Wednesday
    private val monday = LocalDate.of(2026, 11, 9)
    private var now = today
    private val clock = Clock { at(now, 18) }
    private val reminders = testReminders(clock = clock)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        val db = vmScope.db
        val sync = SyncScheduler(WorkManager.getInstance(context))
        workouts = WorkoutRepository(db.workoutDao(), db, FakeSessionRemote(), sync, clock, IdGenerator { "id" })
        exercises = ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        body = BodyMetricRepository(db.bodyMetricDao(), db, FakeBodyMetricRemote(), profiles, sync, clock)
        kotlinx.coroutines.runBlocking { exercises.ensureLoaded() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(
        locale: FakeLocaleManager = FakeLocaleManager(AppLanguage.ENGLISH),
        auth: AuthRepository = FakeUidAuth("u1"),
    ) = vmScope.create {
        HomeViewModel(auth, workouts, body, profiles, exercises, reminders, locale, SystemLanguageProvider { "en" }, clock, dispatcher)
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun HomeViewModel.await(condition: (HomeUiState) -> Boolean): HomeUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun at(date: LocalDate, hour: Int = 10): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun seedProfile() = vmScope.db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED))

    private suspend fun seedSession(id: String, date: LocalDate, exerciseId: String, weight: Double, reps: Int) =
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = null, startedAt = at(date), finishedAt = at(date, 11),
                updatedAt = at(date, 11),
                exercises = listOf(SessionExercise(0, 0, exerciseId, false)),
                sets = listOf(LoggedSet("${id}_0_1", id, exerciseId, 0, 1, weight, reps, null, Effort.GOOD, at(date))),
            ),
        )

    @Test fun noUserIsLoadedWithDefaults() = runTest {
        val state = newViewModel(auth = FakeUidAuth(null)).await { !it.loading }
        assertThat(state.name).isEmpty()
        assertThat(state.record).isNull()
        assertThat(state.week).isEmpty()
    }

    @Test fun weekAndStatsFromFinishedSessions() = runTest {
        seedProfile() // "A", Monday / Wednesday / Friday
        seedSession("mon", monday, "chest_press_machine", 20.0, 10)
        val state = newViewModel().await { it.weekDone == 1 }
        assertThat(state.loading).isFalse()
        assertThat(state.today).isEqualTo(today)
        assertThat(state.name).isEqualTo("A")
        assertThat(state.week).hasSize(7)
        assertThat(state.week[0].state).isEqualTo(DayState.DONE)
        assertThat(state.week[2].isToday).isTrue()
        assertThat(state.weekTarget).isEqualTo(3)
        assertThat(state.workoutsThisMonth).isEqualTo(1)
    }

    @Test fun bodyTrendSinceTheFirstEntry() = runTest {
        body.save("u1", BodyMetric(today.minusDays(10), 82.0, 94))
        body.save("u1", BodyMetric(today.minusDays(1), 80.5, 92))
        val state = newViewModel().await { it.body.weightChange != null }
        assertThat(state.body.latestWeight).isEqualTo(80.5)
        assertThat(state.body.weightChange).isEqualTo(-1.5)
        assertThat(state.body.waistChange).isEqualTo(-2)
    }

    @Test fun latestRecordNamedInTheAppLanguage() = runTest {
        seedProfile()
        seedSession("a", monday.minusDays(7), "chest_press_machine", 20.0, 10)
        seedSession("b", monday, "chest_press_machine", 22.5, 8)
        val locale = FakeLocaleManager(AppLanguage.ENGLISH)
        val vm = newViewModel(locale)
        val english = vm.await { it.record != null }
        assertThat(english.prCount).isEqualTo(1)
        val record = english.record!!
        assertThat(record.exerciseId).isEqualTo("chest_press_machine")
        assertThat(record.measure).isEqualTo(LiftMeasure.WEIGHT)
        assertThat(record.point.weightKg).isEqualTo(22.5)
        assertThat(record.name).isEqualTo(exercises.get("chest_press_machine")!!.name.en)

        locale.current = AppLanguage.FRENCH
        vm.refreshLanguage()
        val french = exercises.get("chest_press_machine")!!.name.fr
        assertThat(vm.await { it.record?.name == french }.record!!.exerciseId).isEqualTo("chest_press_machine")
    }

    @Test fun recoveryAndSexForTheBodyMap() = runTest {
        seedProfile()
        seedSession("tue", today.minusDays(1), "chest_press_machine", 20.0, 10)
        val state = newViewModel().await { it.sex != null && !it.recovery.isEmpty }
        assertThat(state.sex).isEqualTo(sampleProfile().sex)
        assertThat(state.recovery.loads[Muscle.CHEST]).isEqualTo(MuscleLoad.LOW)
        assertThat(state.recovery.recovering).isEmpty()
    }

    @Test fun tipOfTheDayFollowsTheDate() = runTest {
        val state = newViewModel().await { !it.loading }
        assertThat(state.tipIndex).isEqualTo(HomeStats.tipIndex(today))
    }

    @Test fun checkInBannerFollowsTheLastEntryAndLater() = runTest {
        seedProfile()
        body.save("u1", BodyMetric(today.minusDays(12), 82.0, 94))
        val vm = newViewModel()
        assertThat(vm.await { it.lastCheckIn != null }.checkInDue).isTrue()
        vm.hideCheckIn()
        vm.await { !it.checkInDue }
        reminders.update { it.copy(bannerHiddenOn = today.minusDays(1)) }
        vm.await { it.checkInDue }
        body.save("u1", BodyMetric(today, 81.0, null))
        vm.await { !it.checkInDue }
    }

    @Test fun recapOfLastMonthOnlyInTheFirstDays() = runTest {
        seedProfile()
        seedSession("nov", monday, "chest_press_machine", 20.0, 10)
        assertThat(newViewModel().await { !it.loading }.recap).isNull()
        now = LocalDate.of(2026, 12, 7)
        assertThat(newViewModel().await { !it.loading }.recap!!.sessions).isEqualTo(1)
        now = LocalDate.of(2026, 12, 8)
        assertThat(newViewModel().await { !it.loading }.recap).isNull()
        now = LocalDate.of(2027, 1, 2)
        assertThat(newViewModel().await { !it.loading }.recap).isNull()
    }
}
