package com.company.gymme.progress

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
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleProfile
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
class ProgressViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var body: BodyMetricRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 4) // Wednesday
    private val clock = Clock { at(today, 18) }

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
        language: AppLanguage = AppLanguage.ENGLISH,
        auth: AuthRepository = FakeUidAuth("u1"),
    ) = vmScope.create {
        ProgressViewModel(
            auth, workouts, body, profiles, exercises, FakeLocaleManager(language), SystemLanguageProvider { "en" }, clock, dispatcher,
        )
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun ProgressViewModel.await(condition: (ProgressUiState) -> Boolean): ProgressUiState =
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

    @Test fun summaryFromSessions() = runTest {
        seedProfile()
        seedSession("a", today.minusDays(2), "chest_press_machine", 20.0, 10)
        seedSession("b", today, "chest_press_machine", 25.0, 8)
        val state = newViewModel().await { it.summary?.workoutsThisMonth == 2 }
        assertThat(state.loading).isFalse()
        assertThat(state.summary!!.prCount).isEqualTo(1)
        assertThat(state.lifts.map { it.exerciseId }).containsExactly("chest_press_machine")
        assertThat(state.lifts.single().series.latest.weightKg).isEqualTo(25.0)
        assertThat(state.sessionCount).isEqualTo(2)
    }

    @Test fun liftsNamedInTheUserLanguage() = runTest {
        seedSession("a", today, "chest_press_machine", 20.0, 10)
        val state = newViewModel(AppLanguage.FRENCH).await { it.lifts.isNotEmpty() }
        assertThat(state.lifts.single().name).isEqualTo(exercises.get("chest_press_machine")!!.name.fr)
    }

    @Test fun latestWeightAndChangeSinceFirstEntry() = runTest {
        body.save("u1", BodyMetric(today.minusDays(20), 72.0, 90))
        body.save("u1", BodyMetric(today.minusDays(10), null, 88))
        body.save("u1", BodyMetric(today.minusDays(1), 70.5, null))
        val state = newViewModel().await { it.metrics.size == 3 }
        assertThat(state.latestWeight).isEqualTo(70.5)
        assertThat(state.weightChange).isEqualTo(-1.5)
        assertThat(state.latestWaist).isEqualTo(88)
        assertThat(state.waistChange).isEqualTo(-2)
    }

    @Test fun noChangeWithASingleValue() = runTest {
        body.save("u1", BodyMetric(today, 72.0, null))
        val state = newViewModel().await { it.metrics.size == 1 }
        assertThat(state.latestWeight).isEqualTo(72.0)
        assertThat(state.weightChange).isNull()
        assertThat(state.latestWaist).isNull()
        assertThat(state.waistChange).isNull()
    }

    @Test fun dialogHintsFromProfileWithoutEntries() = runTest {
        seedProfile() // 60.5 kg, 70 cm
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.openAddMeasurement()
        val draft = vm.await { it.dialog != null }.dialog!!
        assertThat(draft.date).isEqualTo(today)
        assertThat(draft.weight).isEmpty()
        assertThat(draft.waist).isEmpty()
        assertThat(draft.weightHint).isEqualTo(60.5)
        assertThat(draft.waistHint).isEqualTo(70)
        assertThat(draft.error).isFalse()
    }

    @Test fun dialogHintsFromLatestEntry() = runTest {
        seedProfile()
        body.save("u1", BodyMetric(today.minusDays(3), 64.0, 75))
        val vm = newViewModel()
        vm.await { it.metrics.isNotEmpty() }
        vm.openAddMeasurement()
        val draft = vm.await { it.dialog != null }.dialog!!
        assertThat(draft.weight).isEmpty()
        assertThat(draft.waist).isEmpty()
        assertThat(draft.weightHint).isEqualTo(64.0)
        assertThat(draft.waistHint).isEqualTo(75)
    }

    @Test fun typingOnlyWeightSavesNoWaist() = runTest {
        seedProfile()
        body.save("u1", BodyMetric(today.minusDays(3), 64.0, 75))
        val vm = newViewModel()
        vm.await { it.metrics.isNotEmpty() }
        vm.openAddMeasurement()
        vm.await { it.dialog != null }
        vm.updateDraft(weight = "63.5")
        vm.saveMeasurement()
        val state = vm.await { it.metrics.size == 2 && it.dialog == null }
        assertThat(state.metrics.last()).isEqualTo(BodyMetric(today, 63.5, null))
    }

    @Test fun saveValidClosesDialogAndListUpdates() = runTest {
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.openAddMeasurement()
        vm.updateDraft(date = today.minusDays(1), weight = "71,2", waist = "")
        vm.saveMeasurement()
        val state = vm.await { it.metrics.isNotEmpty() && it.dialog == null }
        assertThat(state.metrics).containsExactly(BodyMetric(today.minusDays(1), 71.2, null))
    }

    @Test fun invalidKeepsDialogWithError() = runTest {
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.openAddMeasurement()
        vm.updateDraft(weight = "500", waist = "")
        vm.saveMeasurement()
        var state = vm.await { it.dialog?.error == true }
        assertThat(state.dialog!!.weight).isEqualTo("500")
        // Nothing typed at all is invalid too.
        vm.updateDraft(weight = "", waist = "")
        assertThat(vm.await { it.dialog?.weight == "" }.dialog!!.error).isFalse()
        vm.saveMeasurement()
        state = vm.await { it.dialog?.error == true }
        assertThat(state.metrics).isEmpty()
        // A future date is refused by the repository.
        vm.updateDraft(date = today.plusDays(1), weight = "70")
        vm.saveMeasurement()
        state = vm.await { it.dialog?.error == true }
        assertThat(body.observe("u1").first()).isEmpty()
        vm.dismissDialog()
        assertThat(vm.await { it.dialog == null }.dialog).isNull()
    }

    @Test fun deleteAsksThenRemoves() = runTest {
        body.save("u1", BodyMetric(today.minusDays(2), 70.0, null))
        body.save("u1", BodyMetric(today, 69.0, null))
        val vm = newViewModel()
        vm.await { it.metrics.size == 2 }
        vm.askDelete(today.minusDays(2))
        assertThat(vm.await { it.deleteCandidate != null }.deleteCandidate).isEqualTo(today.minusDays(2))
        vm.cancelDelete()
        assertThat(vm.await { it.deleteCandidate == null }.metrics).hasSize(2)
        vm.askDelete(today.minusDays(2))
        vm.confirmDelete()
        val state = vm.await { it.metrics.size == 1 && it.deleteCandidate == null }
        assertThat(state.metrics.single().date).isEqualTo(today)
    }

    @Test fun noUserShowsEmpty() = runTest {
        val vm = newViewModel(auth = FakeUidAuth(null))
        val state = vm.await { !it.loading }
        assertThat(state.metrics).isEmpty()
        assertThat(state.lifts).isEmpty()
        vm.openAddMeasurement()
        assertThat(vm.uiState.value.dialog).isNull()
    }
}
