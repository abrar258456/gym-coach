package com.company.gymme.history

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.seed
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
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
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SessionDetailViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var profiles: ProfileRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 12)
    private val clock = Clock { at(today, 18) }
    private val locale = FakeLocaleManager(AppLanguage.ENGLISH)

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
        kotlinx.coroutines.runBlocking { exercises.ensureLoaded() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(sessionId: String) = vmScope.create {
        SessionDetailViewModel(
            SavedStateHandle(mapOf("sessionId" to sessionId)), FakeUidAuth("u1"), workouts, exercises, profiles,
            locale, SystemLanguageProvider { "en" }, clock, dispatcher,
        )
    }

    private suspend fun SessionDetailViewModel.await(condition: (SessionDetailUiState) -> Boolean): SessionDetailUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun at(date: LocalDate, hour: Int = 10): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun set(sessionId: String, slot: Int, number: Int, exerciseId: String, weight: Double?, reps: Int?, effort: Effort = Effort.GOOD) =
        LoggedSet("${sessionId}_${slot}_$number", sessionId, exerciseId, slot, number, weight, reps, null, effort, at(today) + number + slot * 100L)

    /** An earlier chest press at 20 kg, so the 25 kg set of "planned" is a record. */
    private suspend fun seedEarlier() {
        val day = today.minusDays(3)
        vmScope.db.seed(
            WorkoutSession(
                id = "earlier", uid = "u1", planDayId = null, startedAt = at(day), finishedAt = at(day, 11), updatedAt = at(day, 11),
                exercises = listOf(SessionExercise(0, 0, "chest_press_machine", false)),
                sets = listOf(LoggedSet("earlier_0_1", "earlier", "chest_press_machine", 0, 1, 20.0, 10, null, Effort.GOOD, at(day))),
            ),
        )
    }

    private suspend fun seedPlanned(finished: Boolean = true) {
        val id = "planned"
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = "plan1#1", startedAt = at(today), finishedAt = if (finished) at(today, 11) else null,
                updatedAt = at(today, 11),
                exercises = listOf(
                    SessionExercise(0, 0, "glute_bridge", false, targetSets = 1, targetReps = "10"),
                    SessionExercise(1, 1, "chest_press_machine", false, targetSets = 3, targetReps = "8-12", restSec = 90),
                    SessionExercise(2, 2, "clamshell", false, targetSets = 3, targetReps = "15/side", restSec = 45),
                    SessionExercise(3, 3, "seated_row_machine", false, targetSets = 3, targetReps = "8-12", restSec = 90),
                    SessionExercise(4, 4, "dead_bug", true, targetSets = 3, targetReps = "10/side", restSec = 45),
                ),
                sets = listOf(
                    set(id, 0, 1, "glute_bridge", null, 10),
                    set(id, 1, 1, "chest_press_machine", 20.0, 10),
                    set(id, 1, 2, "chest_press_machine", 25.0, 8),
                    set(id, 1, 3, "chest_press_machine", 22.5, 10),
                    set(id, 2, 1, "clamshell", null, 15),
                    set(id, 4, 1, "dead_bug", null, 10),
                    set(id, 4, 2, "dead_bug", null, 4, Effort.PAIN),
                ),
            ),
        )
    }

    private suspend fun seedManual(id: String = "manual", finished: Boolean = true) {
        val day = today.minusDays(1)
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = null, startedAt = at(day), finishedAt = if (finished) at(day, 11) else null,
                updatedAt = at(day, 11),
                exercises = listOf(SessionExercise(0, 0, "chest_press_machine", false)),
                sets = listOf(LoggedSet("${id}_0_1", id, "chest_press_machine", 0, 1, 20.0, 10, null, Effort.GOOD, at(day))),
                manualFinishAt = at(day, 11),
            ),
        )
    }

    @Test fun plannedSessionDetail() = runTest {
        seedEarlier()
        seedPlanned()
        val state = newViewModel("planned").await { !it.loading && it.recap?.records == 1 }

        assertThat(state.gone).isFalse()
        assertThat(state.recap!!.planDayIndex).isEqualTo(1)
        assertThat(state.recap!!.manual).isFalse()
        val ex = state.exercises
        assertThat(ex.map { it.exerciseId })
            .containsExactly("glute_bridge", "chest_press_machine", "clamshell", "seated_row_machine", "dead_bug").inOrder()
        assertThat(ex.map { it.warmup }).containsExactly(true, false, false, false, false).inOrder()
        assertThat(ex.map { e -> e.sets.map { it.perSide }.distinct() })
            .containsExactly(listOf(false), listOf(false), listOf(true), emptyList<Boolean>(), listOf(true)).inOrder()
        assertThat(ex.map { it.stopped }).containsExactly(false, false, false, false, true).inOrder()
        assertThat(ex[1].targetSets).isEqualTo(3)
        assertThat(ex[1].targetReps).isEqualTo("8-12")
        assertThat(ex[1].name).isEqualTo(exercises.get("chest_press_machine")!!.name.en)

        val chest = ex[1].sets
        assertThat(chest.map { it.number }).containsExactly(1, 2, 3).inOrder()
        assertThat(chest.map { it.weightKg }).containsExactly(20.0, 25.0, 22.5).inOrder()
        assertThat(chest.map { it.record }).containsExactly(false, true, false).inOrder()
        assertThat(ex[2].sets.single().perSide).isTrue()
        assertThat(ex[2].sets.single().reps).isEqualTo(15)
        assertThat(ex[3].sets).isEmpty()
        assertThat(ex[4].sets.map { it.effort }).containsExactly(Effort.GOOD, Effort.PAIN).inOrder()
        assertThat(ex.flatMap { it.sets }.count { it.record }).isEqualTo(1)
    }

    @Test fun theDayNameComesFromThePlanThatWasFollowed() = runTest {
        val plan = com.company.gymme.testing.samplePlan(id = "plan1").let { p ->
            p.copy(days = listOf(p.days[0].copy(name = "Upper A"), p.days[1].copy(name = "Lower A")))
        }
        vmScope.db.planDao().upsert(plan.copy(status = com.company.gymme.plan.model.PlanStatus.ARCHIVED).toEntity(com.company.gymme.data.local.SyncState.SYNCED))
        seedPlanned()
        val state = newViewModel("planned").await { it.recap?.planDayName != null }
        assertThat(state.recap!!.planDayName).isEqualTo("Lower A")
    }

    @Test fun namesFollowTheLanguage() = runTest {
        seedPlanned()
        val vm = newViewModel("planned")
        vm.await { it.exercises.isNotEmpty() }
        val french = exercises.get("glute_bridge")!!.name.fr
        locale.current = AppLanguage.FRENCH
        vm.refreshLanguage()
        val state = vm.await { it.exercises.firstOrNull()?.name == french }
        assertThat(state.exercises[1].name).isEqualTo(exercises.get("chest_press_machine")!!.name.fr)
    }

    @Test fun unknownExercise() = runTest {
        val id = "odd"
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = null, startedAt = at(today), finishedAt = at(today, 11), updatedAt = at(today, 11),
                exercises = listOf(SessionExercise(0, 0, "gone_exercise", false)),
                sets = listOf(set(id, 0, 1, "gone_exercise", null, 12)),
            ),
        )
        val state = newViewModel(id).await { it.exercises.isNotEmpty() }
        assertThat(state.exercises.single().name).isEqualTo("gone_exercise")
        assertThat(state.exercises.single().known).isFalse()
        assertThat(state.exercises.single().sets.single().perSide).isFalse()
        assertThat(state.exercises.single().sets.single().record).isFalse()
    }

    @Test fun libraryExercisesAreKnown() = runTest {
        seedPlanned()
        val state = newViewModel("planned").await { it.exercises.isNotEmpty() }
        assertThat(state.exercises.map { it.known }.toSet()).containsExactly(true)
    }

    @Test fun aFailedDeleteIsReported() = runTest {
        seedManual()
        val vm = newViewModel("manual")
        vm.await { it.recap?.manual == true }
        vm.askDelete()
        // Any write to the delete queue fails, so the delete transaction rolls back.
        vmScope.db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER no_delete BEFORE INSERT ON session_delete BEGIN SELECT RAISE(ABORT, 'disk full'); END",
        )
        vm.confirmDelete()
        val state = vm.await { it.deleteFailed }
        assertThat(state.confirmDelete).isFalse()
        assertThat(state.gone).isFalse()
        assertThat(workouts.observeSession("manual").first()).isNotNull()
        vm.askDelete()
        assertThat(vm.await { it.confirmDelete }.deleteFailed).isFalse()
    }

    @Test fun unknownSessionIsGone() = runTest {
        val state = newViewModel("nope").await { !it.loading }
        assertThat(state.gone).isTrue()
    }

    @Test fun unfinishedSessionIsGone() = runTest {
        seedPlanned(finished = false)
        val state = newViewModel("planned").await { !it.loading }
        assertThat(state.gone).isTrue()
    }

    @Test fun askAndCancelDelete() = runTest {
        seedManual()
        val vm = newViewModel("manual")
        vm.await { it.recap != null }
        vm.askDelete()
        assertThat(vm.await { it.confirmDelete }.confirmDelete).isTrue()
        vm.cancelDelete()
        assertThat(vm.await { !it.confirmDelete }.confirmDelete).isFalse()
    }

    @Test fun confirmDeleteRemovesAHandAddedSession() = runTest {
        seedManual()
        val vm = newViewModel("manual")
        assertThat(vm.await { it.recap != null }.recap!!.manual).isTrue()
        vm.askDelete()
        vm.confirmDelete()
        val state = vm.await { it.gone }
        assertThat(state.confirmDelete).isFalse()
        assertThat(workouts.observeSession("manual").first()).isNull()
    }

    @Test fun confirmDeleteLeavesALiveSession() = runTest {
        seedManual(finished = false)
        val vm = newViewModel("manual")
        vm.await { !it.loading }
        vm.askDelete()
        vm.confirmDelete()
        assertThat(workouts.observeSession("manual").first()).isNotNull()
    }
}
