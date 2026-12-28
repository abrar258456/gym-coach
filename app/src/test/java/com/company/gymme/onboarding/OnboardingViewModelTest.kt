package com.company.gymme.onboarding

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Sex
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.ViewModelTestScope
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
import java.time.DayOfWeek

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class OnboardingViewModelTest {
    private lateinit var db: GymDatabase
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var repo: ProfileRepository
    private val remote = FakeProfileRemote()
    private val auth = FakeAuthRepository().apply { currentUid.value = "u1" }
    private val locale = FakeLocaleManager(AppLanguage.ENGLISH)
    private var systemLanguage = "en"
    private var clockCalls = 0
    private var failSave = false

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
            SyncScheduler(WorkManager.getInstance(context)), Clock { clockCalls++; if (failSave) error("boom"); 1000L },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel() = vmScope.create {
        OnboardingViewModel(auth, db.onboardingDraftDao(), repo, locale, SystemLanguageProvider { systemLanguage })
    }

    /** Room answers on its own threads, so wait in real time for the expected state. */
    private suspend fun OnboardingViewModel.await(predicate: (OnboardingUiState) -> Boolean): OnboardingUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(predicate) } }

    private suspend fun started(prefill: OnboardingDraftEntity? = null): OnboardingViewModel {
        val vm = newViewModel()
        vm.start(prefill)
        vm.await { it.loaded }
        return vm
    }

    private fun OnboardingViewModel.fillAbout() {
        onName("Sara"); onSex(Sex.FEMALE); onAge("28"); onHeight("165")
    }

    private fun OnboardingViewModel.fillThroughInjuries() {
        fillAbout(); next()
        toggleGoal(Goal.TONE); toggleFocus(FocusArea.GLUTES); toggleFocus(FocusArea.BACK); next()
        toggleInjury(Injury.LOWER_BACK_PAIN); next()
    }

    private fun draft(uid: String, name: String?) = OnboardingDraftEntity(
        uid = uid, step = 2, name = name, sex = null, age = null, heightCm = null, weightKg = null,
        waistCm = null, goals = emptySet(), focusAreas = emptySet(), injuries = emptySet(),
        injuriesAnswered = false, trainingDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), updatedAt = 1,
    )

    @Test fun startsAtAboutYouWithDefaultDays() = runTest {
        val s = started().uiState.value
        assertThat(s.step).isEqualTo(OnboardingStep.ABOUT_YOU)
        assertThat(s.draft.trainingDays)
            .containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
    }

    @Test fun cannotLeaveAboutYouWithoutRequiredFields() = runTest {
        val vm = started()
        vm.onName("Sara")
        assertThat(vm.uiState.value.canGoNext).isFalse()
        vm.onSex(Sex.FEMALE); vm.onAge("28"); vm.onHeight("165")
        assertThat(vm.uiState.value.canGoNext).isTrue()
    }

    @Test fun optionalWeightMayBeEmptyButMustParseIfFilled() = runTest {
        val vm = started()
        vm.fillAbout()
        vm.onWeight("")
        assertThat(vm.uiState.value.canGoNext).isTrue()
        vm.onWeight("abc")
        assertThat(vm.uiState.value.canGoNext).isFalse()
        assertThat(vm.uiState.value.weightInput).isEqualTo("abc")
        vm.onWeight("62,5")
        assertThat(vm.uiState.value.canGoNext).isTrue()
        assertThat(vm.uiState.value.draft.weightKg).isEqualTo(62.5)
    }

    @Test fun fourthFocusAreaIgnored() = runTest {
        val vm = started()
        vm.fillAbout(); vm.next()
        listOf(FocusArea.CHEST, FocusArea.SHOULDERS, FocusArea.BACK, FocusArea.GLUTES).forEach(vm::toggleFocus)
        assertThat(vm.uiState.value.draft.focusAreas)
            .containsExactly(FocusArea.CHEST, FocusArea.SHOULDERS, FocusArea.BACK)
    }

    @Test fun injuriesStepNeedsAnAnswer() = runTest {
        val vm = started()
        vm.fillAbout(); vm.next()
        vm.toggleGoal(Goal.TONE); vm.toggleFocus(FocusArea.GLUTES); vm.next()
        assertThat(vm.uiState.value.step).isEqualTo(OnboardingStep.INJURIES)
        assertThat(vm.uiState.value.canGoNext).isFalse()
        vm.chooseNoInjury()
        assertThat(vm.uiState.value.canGoNext).isTrue()
        assertThat(vm.uiState.value.draft.injuries).isEmpty()
        vm.toggleInjury(Injury.KNEE_PAIN)
        assertThat(vm.uiState.value.draft.injuries).containsExactly(Injury.KNEE_PAIN)
        assertThat(vm.uiState.value.canGoNext).isTrue()
    }

    @Test fun adjacentDaysBlockNext() = runTest {
        val vm = started()
        vm.fillThroughInjuries()
        assertThat(vm.uiState.value.step).isEqualTo(OnboardingStep.TRAINING_DAYS)
        assertThat(vm.uiState.value.canGoNext).isTrue()
        vm.toggleDay(DayOfWeek.WEDNESDAY); vm.toggleDay(DayOfWeek.FRIDAY); vm.toggleDay(DayOfWeek.TUESDAY)
        assertThat(vm.uiState.value.draft.trainingDays).containsExactly(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)
        assertThat(vm.uiState.value.canGoNext).isFalse()
    }

    @Test fun fourDaysAreStillRefusedInOnboarding() = runTest {
        val vm = started()
        vm.fillThroughInjuries()
        vm.toggleDay(DayOfWeek.SUNDAY)
        assertThat(vm.uiState.value.draft.trainingDays)
            .containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY)
        assertThat(vm.uiState.value.canGoNext).isFalse()
    }

    @Test fun resumesAtSavedStepWithAnswers() = runTest {
        val vm1 = started()
        vm1.fillAbout(); vm1.next()
        // The draft writer runs on Room's executor; wait until the step is persisted.
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (db.onboardingDraftDao().get("u1")?.step != OnboardingStep.GOALS.number) Unit }
        }
        val vm2 = newViewModel()
        vm2.start(null)
        val s = vm2.await { it.loaded }
        assertThat(s.step).isEqualTo(OnboardingStep.GOALS)
        assertThat(s.draft.name).isEqualTo("Sara")
        assertThat(s.nameInput).isEqualTo("Sara")
        assertThat(s.ageInput).isEqualTo("28")
    }

    @Test fun prefillFromIncompleteRemoteIsUsed() = runTest {
        val s = started(draft("u1", "Lina")).uiState.value
        assertThat(s.nameInput).isEqualTo("Lina")
    }

    @Test fun draftOfOtherUidNotUsed() = runTest {
        db.onboardingDraftDao().upsert(draft("a", "Other").copy(step = 4))
        auth.currentUid.value = "b"
        val s = started().uiState.value
        assertThat(s.step).isEqualTo(OnboardingStep.ABOUT_YOU)
        assertThat(s.draft.name).isNull()
        assertThat(s.nameInput).isEmpty()
    }

    private suspend fun awaitProfileRow() = withContext(Dispatchers.Default) {
        withTimeout(5_000) {
            var row = db.profileDao().get("u1")
            while (row == null) row = db.profileDao().get("u1")
            row
        }
    }

    @Test fun finishSavesPendingProfileAndClearsDraft() = runTest {
        val vm = started()
        vm.fillAbout(); vm.onWeight("62.5"); vm.onWaist("70"); vm.next()
        vm.toggleGoal(Goal.TONE); vm.toggleFocus(FocusArea.GLUTES); vm.toggleFocus(FocusArea.BACK); vm.next()
        vm.toggleInjury(Injury.LOWER_BACK_PAIN); vm.next()
        vm.next()
        assertThat(vm.uiState.value.step).isEqualTo(OnboardingStep.SUMMARY)
        vm.finish()
        val row = awaitProfileRow()
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
        val p = repo.getLocal("u1")!!
        assertThat(p.name).isEqualTo("Sara")
        assertThat(p.sex).isEqualTo(Sex.FEMALE)
        assertThat(p.age).isEqualTo(28)
        assertThat(p.heightCm).isEqualTo(165)
        assertThat(p.weightKg).isEqualTo(62.5)
        assertThat(p.waistCm).isEqualTo(70)
        assertThat(p.goals).containsExactly(Goal.TONE)
        assertThat(p.focusAreas).containsExactly(FocusArea.GLUTES, FocusArea.BACK)
        assertThat(p.injuries).containsExactly(Injury.LOWER_BACK_PAIN)
        assertThat(p.level).isEqualTo(Level.BEGINNER)
        assertThat(p.trainingDays).containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        assertThat(p.language).isEqualTo("en")
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (db.onboardingDraftDao().get("u1") != null) Unit }
        }
        assertThat(db.onboardingDraftDao().get("u1")).isNull()
    }

    private suspend fun finishedLanguage(): String {
        val vm = started()
        vm.fillThroughInjuries(); vm.next(); vm.finish()
        awaitProfileRow()
        return repo.getLocal("u1")!!.language
    }

    @Test fun finishWithSystemLanguageStoresResolvedLanguage() = runTest {
        locale.current = AppLanguage.SYSTEM
        systemLanguage = "fr"
        assertThat(finishedLanguage()).isEqualTo("fr")
    }

    @Test fun finishWithUnsupportedSystemLanguageFallsBackToEnglish() = runTest {
        locale.current = AppLanguage.SYSTEM
        systemLanguage = "de"
        assertThat(finishedLanguage()).isEqualTo("en")
    }

    @Test fun finishWithArabicStoresAr() = runTest {
        locale.current = AppLanguage.ARABIC
        assertThat(finishedLanguage()).isEqualTo("ar")
    }

    private suspend fun OnboardingViewModel.toSummary() {
        fillThroughInjuries(); next()
    }

    @Test fun finishSavesTheChosenSessionLength() = runTest {
        val vm = started()
        vm.fillThroughInjuries()
        assertThat(vm.uiState.value.draft.sessionMinutes).isEqualTo(60)
        vm.onSessionMinutes(30)
        vm.next(); vm.finish()
        awaitProfileRow()
        assertThat(repo.getLocal("u1")!!.sessionMinutes).isEqualTo(30)
    }

    @Test fun sessionLengthOutsideTheChoicesIsIgnored() = runTest {
        val vm = started()
        vm.fillThroughInjuries()
        vm.onSessionMinutes(50)
        assertThat(vm.uiState.value.draft.sessionMinutes).isEqualTo(60)
    }

    @Test fun finishTwiceSavesOnce() = runTest {
        val vm = started()
        vm.toSummary()
        vm.finish()
        awaitProfileRow()
        vm.finish()
        assertThat(clockCalls).isEqualTo(1)
        assertThat(vm.uiState.value.saving).isTrue()
    }

    @Test fun finishFailureKeepsDraftAndAllowsRetry() = runTest {
        val vm = started()
        vm.toSummary()
        failSave = true
        vm.finish()
        vm.await { !it.saving }
        assertThat(db.profileDao().get("u1")).isNull()
        failSave = false
        vm.finish()
        awaitProfileRow()
        vm.await { it.saving }
        assertThat(repo.getLocal("u1")!!.name).isEqualTo("Sara")
    }
}
