package com.company.gymme.profile

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toEntity as machineEntity
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.AppLanguage.ARABIC
import com.company.gymme.locale.AppLanguage.ENGLISH
import com.company.gymme.locale.AppLanguage.FRENCH
import com.company.gymme.locale.AppLanguage.SYSTEM
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeLocaleManager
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class ProfileViewModelTest {
    private lateinit var db: GymDatabase
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var repo: ProfileRepository
    private lateinit var workouts: WorkoutRepository
    private lateinit var plans: PlanRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var bodyMetrics: com.company.gymme.data.body.BodyMetricRepository
    private val bodyRemote = com.company.gymme.testing.FakeBodyMetricRemote()
    private val planRemote = FakePlanRemote()
    private val dispatcher = UnconfinedTestDispatcher()
    private val auth = FakeAuthRepository().apply { currentUid.value = "u1" }
    private var systemLanguage = "en"
    private val restTimer = RestTimer(Clock { 1000L }) { }
    private val reminderQueue = com.company.gymme.testing.FakeReminderQueue()
    private val reminders = com.company.gymme.testing.testReminders(queue = reminderQueue)
    private val themeModes = com.company.gymme.testing.FakeThemeModeStore()
    private val accents = com.company.gymme.testing.FakeAccentStore()

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        db = vmScope.db
        repo = ProfileRepository(
            db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(),
            SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
        workouts = WorkoutRepository(
            db.workoutDao(), db, FakeSessionRemote(), SyncScheduler(WorkManager.getInstance(context)),
            Clock { 1000L }, IdGenerator { "id" },
        )
        plans = PlanRepository(
            db.planDao(), db.workoutDao(), db, planRemote, SyncScheduler(WorkManager.getInstance(context)),
            Clock { 1000L }, IdGenerator { "id" }, ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() },
            com.company.gymme.testing.FakeAiPlanGenerator(),
        ) { repoFile("library/templates.json").readText() }
        machines = GymMachineRepository(
            db.gymMachineDao(), db,
            object : MachinePhotos {
                override fun dirFor(machineId: String) = java.io.File("machines/$machineId")
                override fun deleteFor(machineId: String) = Unit
                override fun deleteAll() = Unit
            },
            FakeGymMachineRemote(), SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
        bodyMetrics = com.company.gymme.data.body.BodyMetricRepository(
            db.bodyMetricDao(), db, bodyRemote, repo, SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(locale: FakeLocaleManager = FakeLocaleManager(SYSTEM)) = vmScope.create {
        ProfileViewModel(auth, repo, workouts, plans, machines, bodyMetrics, com.company.gymme.testing.testGroups(db, ApplicationProvider.getApplicationContext()), locale, syncScheduler(), SystemLanguageProvider { systemLanguage }, restTimer, themeModes, accents, reminders)
    }

    private fun syncScheduler() =
        SyncScheduler(WorkManager.getInstance(ApplicationProvider.getApplicationContext<Context>()))

    private suspend fun seed(syncState: SyncState) =
        db.profileDao().upsert(sampleProfile().toEntity(syncState))

    // Room delivers on its own threads, so wait in real time.
    private suspend fun ProfileViewModel.awaitProfile() =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first { it.profile != null } } }

    // Room answers on its own threads, so assertions on what a launched coroutine wrote wait in real time.
    private suspend fun awaitUntil(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (!condition()) delay(10) }
        }
    }

    @Test fun initialStateReflectsCurrentLanguage() {
        assertThat(newViewModel(FakeLocaleManager(FRENCH)).uiState.value.language).isEqualTo(FRENCH)
    }

    @Test fun selectingLanguageAppliesItAndUpdatesState() {
        val fake = FakeLocaleManager(SYSTEM)
        val vm = newViewModel(fake)
        vm.onLanguageSelected(ARABIC)
        assertThat(fake.applied).containsExactly(ARABIC)
        assertThat(vm.uiState.value.language).isEqualTo(ARABIC)
    }

    @Test fun selectingSystemAfterExplicitLanguageAppliesSystem() {
        val fake = FakeLocaleManager(ARABIC)
        newViewModel(fake).onLanguageSelected(SYSTEM)
        assertThat(fake.applied).containsExactly(SYSTEM)
    }

    @Test fun selectingCurrentLanguageDoesNothing() = runTest {
        seed(SyncState.SYNCED)
        val fake = FakeLocaleManager(FRENCH)
        newViewModel(fake).onLanguageSelected(FRENCH)
        assertThat(fake.applied).isEmpty()
        assertThat(db.profileDao().get("u1")!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    @Test fun themeModeStartsWithTheStoreValue() {
        assertThat(newViewModel().uiState.value.themeMode).isEqualTo(com.company.gymme.ui.theme.ThemeMode.DARK)
    }

    @Test fun themeModeChangeUpdatesStateAndStoreOnce() {
        val vm = newViewModel()
        vm.onThemeMode(com.company.gymme.ui.theme.ThemeMode.LIGHT)
        assertThat(vm.uiState.value.themeMode).isEqualTo(com.company.gymme.ui.theme.ThemeMode.LIGHT)
        vm.onThemeMode(com.company.gymme.ui.theme.ThemeMode.LIGHT)
        assertThat(themeModes.sets).containsExactly(com.company.gymme.ui.theme.ThemeMode.LIGHT)
    }

    @Test fun accentIsStoredAndShown() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.onAccent(com.company.gymme.ui.theme.Accent.PINK)
        assertThat(accents.accent.value).isEqualTo(com.company.gymme.ui.theme.Accent.PINK)
        assertThat(vm.uiState.value.accent).isEqualTo(com.company.gymme.ui.theme.Accent.PINK)
    }

    @Test fun optionsListAllFourInOrder() {
        assertThat(newViewModel().uiState.value.options).containsExactly(SYSTEM, ENGLISH, FRENCH, ARABIC).inOrder()
    }

    @Test fun showsLocalProfileOfCurrentUser() = runTest {
        seed(SyncState.SYNCED)
        val state = newViewModel().awaitProfile()
        assertThat(state.profile).isEqualTo(sampleProfile())
    }

    @Test fun languageChangeAlsoUpdatesProfileLanguage() = runTest {
        seed(SyncState.SYNCED)
        val vm = newViewModel(FakeLocaleManager(ENGLISH))
        vm.onLanguageSelected(FRENCH)
        awaitUntil { db.profileDao().get("u1")!!.language == "fr" }
        val row = db.profileDao().get("u1")!!
        assertThat(row.language).isEqualTo("fr")
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun systemLanguageResolvesToDeviceLanguageOrEnglish() = runTest {
        db.profileDao().upsert(sampleProfile().copy(language = "fr").toEntity(SyncState.SYNCED))
        systemLanguage = "de"
        newViewModel(FakeLocaleManager(FRENCH)).onLanguageSelected(SYSTEM)
        awaitUntil { db.profileDao().get("u1")!!.syncState == SyncState.PENDING }
        assertThat(db.profileDao().get("u1")!!.language).isEqualTo("en")
    }

    @Test fun saveSectionWritesPending() = runTest {
        seed(SyncState.SYNCED)
        newViewModel().saveSection(sampleProfile().copy(name = "Sara"))
        awaitUntil { db.profileDao().get("u1")!!.name == "Sara" }
        val row = db.profileDao().get("u1")!!
        assertThat(row.name).isEqualTo("Sara")
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun signOutWithNothingPendingSignsOutAndClears() = runTest {
        seed(SyncState.SYNCED)
        restTimer.start(90)
        newViewModel().requestSignOut()
        awaitUntil { auth.currentUid.value == null }
        assertThat(auth.currentUid.value).isNull()
        assertThat(db.profileDao().get("u1")).isNull()
        assertThat(restTimer.endsAt.value).isNull()
    }

    // Moves virtual time forward in steps, giving Room's real threads a moment between steps.
    private suspend fun TestScope.advanceUntil(condition: () -> Boolean) {
        repeat(400) {
            if (condition()) return
            advanceTimeBy(250)
            withContext(Dispatchers.Default) { delay(5) }
        }
    }

    @Test fun signOutWithPendingAsksConfirmationAfterFiveSeconds() = runTest(dispatcher) {
        seed(SyncState.PENDING) // the test WorkManager never runs the upload (no network), so it stays pending
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        assertThat(vm.uiState.value.confirmSignOut).isTrue()
        assertThat(testScheduler.currentTime).isAtLeast(5_000L)
        assertThat(auth.currentUid.value).isEqualTo("u1")
        assertThat(db.profileDao().get("u1")).isNotNull()
    }

    @Test fun confirmSignOutClearsAndSignsOut() = runTest(dispatcher) {
        seed(SyncState.PENDING)
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        vm.confirmSignOut()
        awaitUntil { auth.currentUid.value == null }
        assertThat(db.profileDao().get("u1")).isNull()
        assertThat(vm.uiState.value.confirmSignOut).isFalse()
    }

    @Test fun dismissSignOutKeepsEverything() = runTest(dispatcher) {
        seed(SyncState.PENDING)
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        vm.dismissSignOut()
        awaitUntil { !vm.uiState.value.confirmSignOut }
        assertThat(auth.currentUid.value).isEqualTo("u1")
    }

    @Test fun signOutWaitsForUnsentSessions() = runTest(dispatcher) {
        seed(SyncState.SYNCED)
        db.seed(sampleSession("active", finishedAt = null))
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        assertThat(vm.uiState.value.confirmSignOut).isTrue()
        assertThat(testScheduler.currentTime).isAtLeast(5_000L)
        assertThat(auth.currentUid.value).isEqualTo("u1")
    }

    @Test fun confirmSignOutClearsSessions() = runTest(dispatcher) {
        seed(SyncState.SYNCED)
        db.seed(sampleSession("active", finishedAt = null))
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        vm.confirmSignOut()
        awaitUntil { auth.currentUid.value == null }
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(0)
    }

    @Test fun signOutWaitsForUnsentPlan() = runTest(dispatcher) {
        seed(SyncState.SYNCED)
        db.planDao().upsert(samplePlan("act").toEntity(SyncState.PENDING))
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        assertThat(vm.uiState.value.confirmSignOut).isTrue()
        assertThat(testScheduler.currentTime).isAtLeast(5_000L)
        assertThat(auth.currentUid.value).isEqualTo("u1")
        assertThat(db.planDao().countFor("u1")).isEqualTo(1)
    }

    @Test fun signOutClearsPlansAndMarker()= runTest {
        seed(SyncState.SYNCED)
        db.planDao().upsert(samplePlan("act").toEntity(SyncState.SYNCED))
        planRemote.fetchResult = emptyList()
        plans.pullOnce("u1")
        newViewModel().requestSignOut()
        awaitUntil { auth.currentUid.value == null }
        assertThat(db.planDao().countFor("u1")).isEqualTo(0)
        assertThat(db.planDao().hasMarker(PlanRepository.pullMarkerKey("u1"))).isFalse()
    }

    @Test fun signOutWaitsForUnsentMachine() = runTest(dispatcher) {
        seed(SyncState.SYNCED)
        db.gymMachineDao().upsert(sampleMachine("m1").machineEntity(SyncState.PENDING))
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        assertThat(vm.uiState.value.confirmSignOut).isTrue()
        assertThat(testScheduler.currentTime).isAtLeast(5_000L)
        assertThat(auth.currentUid.value).isEqualTo("u1")
        assertThat(db.gymMachineDao().get("m1")).isNotNull()
    }

    @Test fun signOutClearsMachinesAndMarker() = runTest {
        seed(SyncState.SYNCED)
        db.gymMachineDao().upsert(sampleMachine("m1").machineEntity(SyncState.SYNCED))
        machines.pullOnce("u1")
        newViewModel().requestSignOut()
        awaitUntil { auth.currentUid.value == null }
        assertThat(db.gymMachineDao().get("m1")).isNull()
        assertThat(db.gymMachineDao().hasMarker(GymMachineRepository.pullMarkerKey("u1"))).isFalse()
    }

    @Test fun signOutWaitsForUnsentBodyMetric() = runTest(dispatcher) {
        seed(SyncState.SYNCED)
        db.bodyMetricDao().upsert(com.company.gymme.data.body.BodyMetricEntity("u1", "2026-03-02", 70.0, null, false, 1, SyncState.PENDING))
        val vm = newViewModel()
        vm.requestSignOut()
        advanceUntil { vm.uiState.value.confirmSignOut }
        assertThat(vm.uiState.value.confirmSignOut).isTrue()
        assertThat(auth.currentUid.value).isEqualTo("u1")
        assertThat(db.bodyMetricDao().get("u1", "2026-03-02")).isNotNull()
    }

    @Test fun signOutClearsBodyMetricsAndMarker() = runTest {
        seed(SyncState.SYNCED)
        db.bodyMetricDao().upsert(com.company.gymme.data.body.BodyMetricEntity("u1", "2026-03-02", 70.0, null, false, 1, SyncState.SYNCED))
        bodyMetrics.pullOnce("u1")
        newViewModel().requestSignOut()
        awaitUntil { auth.currentUid.value == null }
        assertThat(db.bodyMetricDao().get("u1", "2026-03-02")).isNull()
        assertThat(db.bodyMetricDao().hasMarker(com.company.gymme.data.body.BodyMetricRepository.pullMarkerKey("u1"))).isFalse()
    }

    @Test fun usualPlaceIsSavedInTheProfile() = runTest {
        seed(SyncState.SYNCED)
        val vm = newViewModel()
        assertThat(vm.awaitProfile().profile!!.defaultPlace).isEqualTo(com.company.gymme.profile.model.Place.GYM)
        vm.onDefaultPlace(com.company.gymme.profile.model.Place.HOME)
        awaitUntil { repo.getLocal("u1")?.defaultPlace == com.company.gymme.profile.model.Place.HOME }
        assertThat(db.profileDao().get("u1")!!.syncState).isEqualTo(SyncState.PENDING)
    }
}
