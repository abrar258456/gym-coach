package com.company.gymme.navigation

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.auth.AuthRepository
import com.company.gymme.auth.AuthResult
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toEntity as machineEntity
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.profile.RemoteFetch
import com.company.gymme.data.profile.RemoteProfile
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.plan.model.PlanStatus
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.sampleMachine
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.samplePlan
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.workout.RestTimer
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import java.io.IOException

private class FakeAuth(initial: String?) : AuthRepository {
    val uid = MutableStateFlow(initial)
    override val currentUid: StateFlow<String?> = uid
    override suspend fun signUp(email: String, password: String): AuthResult = AuthResult.Success
    override suspend fun signIn(email: String, password: String): AuthResult = AuthResult.Success
    override suspend fun sendPasswordReset(email: String): AuthResult = AuthResult.Success
    override fun signOut() {
        uid.value = null
    }
}

private class RecordingLocaleManager : AppLocaleManager {
    val applied = mutableListOf<AppLanguage>()
    override fun current(): AppLanguage = applied.lastOrNull() ?: AppLanguage.SYSTEM
    override fun apply(language: AppLanguage) {
        applied += language
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AppStartViewModelTest {
    private lateinit var db: GymDatabase
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var repo: ProfileRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var plans: PlanRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var bodyMetrics: com.company.gymme.data.body.BodyMetricRepository
    private val bodyRemote = com.company.gymme.testing.FakeBodyMetricRemote()
    private val machineRemote = FakeGymMachineRemote()
    private val groupRemote = com.company.gymme.testing.FakeGroupRemote()
    private val planRemote = FakePlanRemote()
    private val remote = FakeProfileRemote()
    private val sessionRemote = FakeSessionRemote()
    private val locale = RecordingLocaleManager()
    private val restTimer = RestTimer(Clock { 1000L }) { }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        db = vmScope.db
        repo = ProfileRepository(
            db.profileDao(), db.onboardingDraftDao(), remote,
            SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
        workouts = WorkoutRepository(
            db.workoutDao(), db, sessionRemote, SyncScheduler(WorkManager.getInstance(context)),
            Clock { 1000L }, IdGenerator { "id" },
        )
        plans = PlanRepository(
            db.planDao(), db.workoutDao(), db, planRemote, SyncScheduler(WorkManager.getInstance(context)),
            Clock { 1000L }, IdGenerator { "id" }, ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() },
            com.company.gymme.testing.FakeAiPlanGenerator(),
        ) { repoFile("library/templates.json").readText() }
        machines = GymMachineRepository(
            db.gymMachineDao(), db, noPhotos(), machineRemote,
            SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
        bodyMetrics = com.company.gymme.data.body.BodyMetricRepository(
            db.bodyMetricDao(), db, bodyRemote, repo, SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
    }

    private fun noPhotos() = object : MachinePhotos {
        override fun dirFor(machineId: String) = java.io.File("machines/$machineId")
        override fun deleteFor(machineId: String) = Unit
        override fun deleteAll() = Unit
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    /** Room runs queries on its own threads, so wait in real time for the expected state. */
    private suspend fun AppStartViewModel.await(expected: AppStartState): AppStartState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { state.first { it == expected } } }

    /** Ready can precede the pull's transaction, and Room answers on its own threads: wait in real time. */
    private suspend fun awaitSessionCount(expected: Int) = withContext(Dispatchers.Default) {
        withTimeout(5_000) { while (db.workoutDao().countFor("u1") != expected) delay(10) }
    }

    private fun viewModel(auth: AuthRepository) = vmScope.create { AppStartViewModel(auth, repo, workouts, plans, machines, bodyMetrics, com.company.gymme.testing.testGroups(db, ApplicationProvider.getApplicationContext(), groupRemote), locale, restTimer, com.company.gymme.testing.testReminders()) }

    @Test fun signedInWithoutProfileAfterKillGoesToOnboarding() = runTest {
        remote.fetchResult = RemoteFetch.NotFound
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsOnboarding(null))).isEqualTo(AppStartState.NeedsOnboarding(null))
    }

    @Test fun completeRemoteIsStoredSyncedAndLanguageApplied() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1").copy(language = "ar")))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        assertThat(locale.applied).containsExactly(AppLanguage.ARABIC)
        assertThat(db.profileDao().get("u1")!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    @Test fun retryAfterNetworkErrorRefetches() = runTest {
        remote.fetchResult = RemoteFetch.NetworkError
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsNetwork)).isEqualTo(AppStartState.NeedsNetwork)
        remote.fetchResult = RemoteFetch.NotFound
        vm.retry()
        assertThat(vm.await(AppStartState.NeedsOnboarding(null))).isEqualTo(AppStartState.NeedsOnboarding(null))
    }

    @Test fun fetchThrowingNonNetworkErrorShowsFetchFailed() = runTest {
        remote.fetchError = IllegalStateException("boom")
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.FetchFailed)).isEqualTo(AppStartState.FetchFailed)
    }

    @Test fun signOutFromNeedsNetworkClearsAndSignsOut() = runTest {
        db.onboardingDraftDao().upsert(
            com.company.gymme.data.local.OnboardingDraftEntity(
                uid = "u1", step = 2, name = null, sex = null, age = null, heightCm = null, weightKg = null,
                waistCm = null, goals = emptySet(), focusAreas = emptySet(), injuries = emptySet(),
                injuriesAnswered = false, trainingDays = emptySet(), updatedAt = 1,
            ),
        )
        remote.fetchResult = RemoteFetch.NetworkError
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsNetwork)).isEqualTo(AppStartState.NeedsNetwork)
        vm.signOut()
        assertThat(vm.await(AppStartState.SignedOut)).isEqualTo(AppStartState.SignedOut)
        assertThat(db.onboardingDraftDao().get("u1")).isNull()
    }

    @Test fun signOutEmitsSignedOut() = runTest {
        val auth = FakeAuth("u1")
        val vm = viewModel(auth)
        auth.signOut()
        assertThat(vm.await(AppStartState.SignedOut)).isEqualTo(AppStartState.SignedOut)
    }

    @Test fun localProfileSavedMovesToReady() = runTest {
        remote.fetchResult = RemoteFetch.NotFound
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsOnboarding(null))).isEqualTo(AppStartState.NeedsOnboarding(null))
        repo.save(sampleProfile("u1"))
        assertThat(vm.await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
    }

    @Test fun freshLoginPullsSessions() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        sessionRemote.fetchResult = listOf(sampleSession("a"), sampleSession("b"))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitSessionCount(2)
    }

    @Test fun sessionPullFailureDoesNotBlockStart() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        sessionRemote.fetchError = java.io.IOException("offline")
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitUntilFetchCalls(1)
        assertThat(vm.state.value).isEqualTo(AppStartState.Ready)
    }

    @Test fun signOutClearsSessions() = runTest {
        remote.fetchResult = RemoteFetch.NetworkError
        db.seed(sampleSession("a"))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsNetwork)).isEqualTo(AppStartState.NeedsNetwork)
        restTimer.start(90)
        vm.signOut()
        assertThat(vm.await(AppStartState.SignedOut)).isEqualTo(AppStartState.SignedOut)
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(0)
        assertThat(restTimer.endsAt.value).isNull()
    }

    @Test fun failedPullIsRetriedOnNextStart() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        sessionRemote.fetchError = java.io.IOException("offline")
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitUntilFetchCalls(1)
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(0)

        sessionRemote.fetchError = null
        sessionRemote.fetchResult = listOf(sampleSession("a"), sampleSession("b"))
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitSessionCount(2)
    }

    @Test fun pullRunsUntilSuccessEvenIfUserStartedWorkout() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        sessionRemote.fetchError = java.io.IOException("offline")
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitUntilFetchCalls(1)
        // The user starts a workout offline before any pull has succeeded.
        val local = workouts.startSession("u1", null, listOf("a"))

        sessionRemote.fetchError = null
        sessionRemote.fetchResult = listOf(sampleSession("a"), sampleSession("b"))
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitSessionCount(3)
        assertThat(workouts.observeActive("u1").first()!!.id).isEqualTo(local)
    }

    private suspend fun awaitPlanCount(expected: Int) = withContext(Dispatchers.Default) {
        withTimeout(5_000) { while (db.planDao().countFor("u1") != expected) delay(10) }
    }

    @Test fun freshLoginPullsPlans() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        planRemote.fetchResult = listOf(samplePlan("a"), samplePlan("b", status = PlanStatus.ARCHIVED))
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitPlanCount(2)
    }

    @Test fun planPullFailureDoesNotBlockStartOrSessionPull() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        planRemote.fetchError = IOException("offline")
        sessionRemote.fetchResult = listOf(sampleSession("a"))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        awaitSessionCount(1)
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (planRemote.fetchCalls < 1) delay(10) } }
        assertThat(vm.state.value).isEqualTo(AppStartState.Ready)
    }

    @Test fun machinesArePulledBeforePlans() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        var machineCallsWhenPlansFetched = -1
        planRemote.onFetch = { machineCallsWhenPlansFetched = machineRemote.fetchCalls }
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (planRemote.fetchCalls < 1) delay(10) } }
        assertThat(machineCallsWhenPlansFetched).isEqualTo(1)
    }

    @Test fun signOutClearsPlans() = runTest {
        remote.fetchResult = RemoteFetch.NetworkError
        db.planDao().upsert(samplePlan("a").toEntity(SyncState.SYNCED))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsNetwork)).isEqualTo(AppStartState.NeedsNetwork)
        vm.signOut()
        assertThat(vm.await(AppStartState.SignedOut)).isEqualTo(AppStartState.SignedOut)
        assertThat(db.planDao().countFor("u1")).isEqualTo(0)
    }

    @Test fun freshLoginPullsGymMachines() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        machineRemote.fetchResult = listOf(sampleMachine("a"), sampleMachine("b"))
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (db.gymMachineDao().observeAll("u1").first().size != 2) delay(10) }
        }
    }

    @Test fun machinePullFailureDoesNotBlockStart() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        machineRemote.fetchError = IOException("offline")
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (machineRemote.fetchCalls < 1) delay(10) } }
        assertThat(vm.state.value).isEqualTo(AppStartState.Ready)
    }

    @Test fun signOutClearsGymMachines() = runTest {
        remote.fetchResult = RemoteFetch.NetworkError
        db.gymMachineDao().upsert(sampleMachine("a").machineEntity(SyncState.SYNCED))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsNetwork)).isEqualTo(AppStartState.NeedsNetwork)
        vm.signOut()
        assertThat(vm.await(AppStartState.SignedOut)).isEqualTo(AppStartState.SignedOut)
        assertThat(db.gymMachineDao().get("a")).isNull()
    }

    private suspend fun awaitUntilFetchCalls(n: Int) = withContext(Dispatchers.Default) {
        withTimeout(5_000) { while (sessionRemote.fetchCalls < n) delay(10) }
    }

    @Test fun freshLoginPullsBodyMetrics() = runTest {
        remote.fetchResult = RemoteFetch.Found(RemoteProfile.Complete(sampleProfile("u1")))
        bodyRemote.fetchResult = listOf(
            com.company.gymme.data.body.RemoteBodyMetric(
                com.company.gymme.data.body.BodyMetric(java.time.LocalDate.of(2026, 3, 2), 70.0, null), 1,
            ),
        )
        assertThat(viewModel(FakeAuth("u1")).await(AppStartState.Ready)).isEqualTo(AppStartState.Ready)
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (bodyMetrics.observe("u1").first().size != 1) delay(10) }
        }
    }

    @Test fun signOutClearsBodyMetrics() = runTest {
        remote.fetchResult = RemoteFetch.NetworkError
        db.bodyMetricDao().upsert(com.company.gymme.data.body.BodyMetricEntity("u1", "2026-03-02", 70.0, null, false, 1, SyncState.SYNCED))
        val vm = viewModel(FakeAuth("u1"))
        assertThat(vm.await(AppStartState.NeedsNetwork)).isEqualTo(AppStartState.NeedsNetwork)
        vm.signOut()
        assertThat(vm.await(AppStartState.SignedOut)).isEqualTo(AppStartState.SignedOut)
        assertThat(db.bodyMetricDao().get("u1", "2026-03-02")).isNull()
    }
}
