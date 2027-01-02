package com.company.gymme.widget

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.R
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanTestData
import com.company.gymme.profile.model.Profile
import com.company.gymme.testing.FakeAccentStore
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.today.TodayMode
import com.company.gymme.ui.theme.Accent
import com.google.common.truth.Truth.assertThat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class TodayWidgetTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var plans: PlanRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var exercises: ExerciseRepository
    private val dispatcher = UnconfinedTestDispatcher()
    @Volatile private var idCounter = 0
    private var planIds = 0
    @Volatile private var now = 1_000L + 5 * 60_000L
    private val planRemote = FakePlanRemote()
    private val clock = Clock { now }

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
        workouts = WorkoutRepository(
            db.workoutDao(), db, FakeSessionRemote(), sync, clock, IdGenerator { "id${++idCounter}" },
        )
        exercises = ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        machines = GymMachineRepository(
            vmScope.db.gymMachineDao(), db,
            object : MachinePhotos {
                override fun dirFor(machineId: String) = java.io.File("machines/$machineId")
                override fun deleteFor(machineId: String) = Unit
                override fun deleteAll() = Unit
            },
            FakeGymMachineRemote(), sync, clock,
        )
        // The machines pull has settled (nothing in the cloud), as after a normal start.
        kotlinx.coroutines.runBlocking { machines.pullOnce("u1") }
        plans = PlanRepository(
            db.planDao(), db.workoutDao(), db, planRemote, sync, clock,
            IdGenerator { "p${++planIds}" }, exercises, com.company.gymme.testing.FakeAiPlanGenerator(),
        ) { repoFile("library/templates.json").readText() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private suspend fun state(uid: String? = "u1") =
        TodayWidgetSource(FakeUidAuth(uid), profiles, plans, workouts, exercises, clock).state.first()

    private suspend fun seedProfile(p: Profile) = vmScope.db.profileDao().upsert(p.toEntity(SyncState.SYNCED))

    private suspend fun activate(p: Profile = PlanTestData.profile()): Plan {
        seedProfile(p)
        plans.accept(plans.propose(p, emptySet()).id, MONDAY)
        return plans.observeActive("u1").first()!!
    }

    private fun at(day: LocalDate) = day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun `signed out or without a profile`() = runTest {
        assertThat(state(uid = null)).isEqualTo(TodayWidgetState.NoProfile)
        assertThat(state()).isEqualTo(TodayWidgetState.NoProfile)
    }

    @Test fun `a profile without a plan`() = runTest {
        seedProfile(PlanTestData.profile())
        assertThat(state()).isEqualTo(TodayWidgetState.NoPlan)
    }

    @Test fun `a training day offers the next day of the plan`() = runTest {
        val plan = activate()
        val training = PlanTestData.profile().trainingDays.min()
        now = at(MONDAY.with(training))
        val today = state() as TodayWidgetState.Today
        assertThat(today.plan?.mode).isEqualTo(TodayMode.TRAIN)
        assertThat(today.plan?.dayIndex).isEqualTo(0)
        assertThat(today.plan?.exerciseCount).isEqualTo(plan.days[0].exercises.size)
        assertThat(today.canStart).isTrue()
    }

    @Test fun `a rest day offers nothing to start`() = runTest {
        activate()
        val rest = DayOfWeek.entries.first { it !in PlanTestData.profile().trainingDays }
        now = at(MONDAY.with(rest))
        val today = state() as TodayWidgetState.Today
        assertThat(today.plan?.mode).isEqualTo(TodayMode.REST)
        assertThat(today.canStart).isFalse()
    }

    @Test fun `once today's session is finished the next day is announced`() = runTest {
        val plan = activate()
        now = at(MONDAY.with(PlanTestData.profile().trainingDays.min()))
        vmScope.db.seed(sampleSession("s1", finishedAt = now).copy(planDayId = "${plan.id}#0", startedAt = now - 60_000))
        val today = state() as TodayWidgetState.Today
        assertThat(today.plan?.mode).isEqualTo(TodayMode.DONE)
        assertThat(today.plan?.dayIndex).isEqualTo(1)
        assertThat(today.weekDone).isEqualTo(1)
        assertThat(today.canStart).isFalse()
    }

    @Test fun `a session in progress can be resumed without a plan`() = runTest {
        seedProfile(PlanTestData.profile())
        vmScope.db.seed(sampleSession("s1", finishedAt = null))
        val today = state() as TodayWidgetState.Today
        assertThat(today.inProgress).isTrue()
        assertThat(today.canStart).isTrue()
    }

    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val accents = FakeAccentStore()
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    private fun widget() = TodayWidget(
        app, TodayWidgetSource(FakeUidAuth("u1"), profiles, plans, workouts, exercises, clock), accents, clock,
    )

    private fun place() {
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        manager.setAllowedToBindAppWidgets(true)
        AppWidgetManager.getInstance(app).bindAppWidgetIdIfAllowed(ID, ComponentName(app, TodayWidgetProvider::class.java))
    }

    private fun title() = shadowOf(AppWidgetManager.getInstance(app)).getViewFor(ID)
        ?.findViewById<TextView>(R.id.widget_title)?.text?.toString()

    private suspend fun awaitTitle(what: String, test: (String?) -> Boolean) = withContext(Dispatchers.Default) {
        withTimeoutOrNull(5_000) { while (!test(title())) delay(20) } ?: error("$what, but: ${title()}")
    }

    @Test fun `nothing is drawn or planned without a placed widget`() = runTest {
        widget().refresh()
        assertThat(alarms.scheduledAlarms).isEmpty()
    }

    @Test fun `a refresh draws and plans the next day, and removing the widget cancels it`() = runTest {
        activate()
        now = at(MONDAY.with(DayOfWeek.entries.first { it !in PlanTestData.profile().trainingDays }))
        place()
        val widget = widget()
        widget.refresh()
        assertThat(title()).isEqualTo("Rest day")
        val midnight = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertThat(alarms.scheduledAlarms.single().triggerAtMs).isEqualTo(midnight)
        widget.removed()
        assertThat(alarms.scheduledAlarms).isEmpty()
    }

    @Test fun `a colour change after midnight keeps the new day`() = runTest {
        activate()
        val training = PlanTestData.profile().trainingDays.min()
        now = at(MONDAY.with(training).minusDays(1))
        place()
        val widget = widget()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            widget.follow(scope)
            awaitTitle("rest day first") { it == "Rest day" }
            assertThat(alarms.scheduledAlarms).hasSize(1)
            now = at(MONDAY.with(training))
            widget.refresh()
            awaitTitle("the new day") { it != null && it != "Rest day" }
            val drawn = title()
            accents.set(Accent.BLUE)
            withContext(Dispatchers.Default) { delay(500) }
            assertThat(title()).isEqualTo(drawn)
        } finally {
            scope.cancel()
        }
    }

    private companion object {
        const val ID = 7
        val MONDAY: LocalDate = LocalDate.of(2026, 10, 26)
    }
}
