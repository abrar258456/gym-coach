package com.company.gymme.gym

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import androidx.lifecycle.SavedStateHandle
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Place
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
class GymEquipmentViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var repo: ProfileRepository
    private val auth = FakeAuthRepository().apply { currentUid.value = "u1" }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        repo = ProfileRepository(
            vmScope.db.profileDao(), vmScope.db.onboardingDraftDao(), FakeProfileRemote(),
            SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private suspend fun seed(equipment: AvailableEquipment?) =
        vmScope.db.profileDao().upsert(sampleProfile().copy(availableEquipment = equipment).toEntity(SyncState.SYNCED))

    private fun newViewModel(place: Place? = null) = vmScope.create {
        val args = if (place == null) emptyMap() else mapOf("next" to EquipmentNext.BACK, "place" to place)
        GymEquipmentViewModel(SavedStateHandle(args), auth, repo)
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun GymEquipmentViewModel.await(condition: (GymEquipmentUiState) -> Boolean = { it.loaded }) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private suspend fun awaitSaved(): AvailableEquipment? = withContext(Dispatchers.Default) {
        withTimeout(5_000) {
            while (repo.getLocal("u1")?.availableEquipment == null) delay(10)
            repo.getLocal("u1")?.availableEquipment
        }
    }

    @Test fun prefillsFromProfile() = runTest {
        seed(AvailableEquipment(dumbbellsMaxKg = 30, hasMats = true, hasBench = false, hasBands = true))
        val state = newViewModel().await()
        assertThat(state.dumbbells).isTrue()
        assertThat(state.maxKg).isEqualTo("30")
        assertThat(state.mats).isTrue()
        assertThat(state.bench).isFalse()
        assertThat(state.bands).isTrue()
        assertThat(state.canSave).isTrue()
    }

    @Test fun defaultsWhenUnanswered() = runTest {
        seed(null)
        val vm = newViewModel()
        val state = vm.await()
        assertThat(state.dumbbells).isNull()
        assertThat(state.mats).isNull()
        assertThat(state.canSave).isFalse()
        vm.onDumbbells(false); vm.onMats(true); vm.onBench(true)
        // The state follows the edits asynchronously, so wait for it to carry them.
        assertThat(vm.await { it.mats == true && it.bench == true && it.dumbbells == false }.canSave).isFalse()
        vm.onBands(false)
        assertThat(vm.await { it.canSave }.bands).isFalse()
        // Choosing Yes shows the stepper starting at 20 kg.
        vm.onDumbbells(true)
        assertThat(vm.await { it.maxKg == "20" }.dumbbells).isTrue()
    }

    @Test fun saveWritesProfile() = runTest {
        seed(null)
        val vm = newViewModel()
        vm.await()
        vm.onDumbbells(true); vm.onMaxKg("25"); vm.onMats(true); vm.onBench(false); vm.onBands(true)
        var done = false
        vm.save { done = true }
        assertThat(awaitSaved()).isEqualTo(AvailableEquipment(25, hasMats = true, hasBench = false, hasBands = true))
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (!done) delay(10) } }
    }

    @Test fun noDumbbellsClearsMaxKg() = runTest {
        seed(AvailableEquipment(30, hasMats = true, hasBench = true, hasBands = true))
        val vm = newViewModel()
        vm.await()
        vm.onDumbbells(false)
        vm.save {}
        val saved = withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (repo.getLocal("u1")?.availableEquipment?.dumbbellsMaxKg != null) delay(10)
                repo.getLocal("u1")?.availableEquipment
            }
        }
        assertThat(saved!!.dumbbellsMaxKg).isNull()
    }

    @Test fun maxKgRange1to60() = runTest {
        seed(AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = true))
        val vm = newViewModel()
        vm.await()
        for ((text, valid) in listOf("0" to false, "61" to false, "" to false, "abc" to false, "1" to true, "60" to true)) {
            vm.onMaxKg(text)
            // The state follows the edit asynchronously, so wait for it to carry the new text.
            assertThat(vm.await { it.maxKg == text }.canSave).isEqualTo(valid)
        }
    }

    @Test fun notLoadedUntilTheProfileIsRead() = runTest {
        // The Gym tab card shows nothing while this is false, so "unanswered" never flashes.
        val vm = newViewModel()
        val first = vm.uiState.value
        assertThat(first.loaded).isFalse()
        assertThat(first.saved).isNull()
        seed(AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false))
        assertThat(vm.await().saved).isEqualTo(AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false))
    }

    @Test fun homeAsksAboutTheHomeAndSavesItApart() = runTest {
        val gym = AvailableEquipment(30, hasMats = true, hasBench = true, hasBands = false)
        seed(gym)
        val vm = newViewModel(Place.HOME)
        val state = vm.await()
        assertThat(state.place).isEqualTo(Place.HOME)
        // The home was never answered: nothing is taken from the gym.
        assertThat(state.saved).isNull()
        assertThat(state.dumbbells).isNull()
        vm.onDumbbells(false); vm.onMats(true); vm.onBench(false); vm.onBands(true)
        vm.await { it.canSave }
        vm.save {}
        val saved = withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (repo.getLocal("u1")?.homeEquipment == null) delay(10)
                repo.getLocal("u1")!!
            }
        }
        assertThat(saved.homeEquipment).isEqualTo(AvailableEquipment(null, hasMats = true, hasBench = false, hasBands = true))
        assertThat(saved.availableEquipment).isEqualTo(gym)
    }

    @Test fun homePrefillsFromTheHomeEquipment() = runTest {
        val home = AvailableEquipment(8, hasMats = false, hasBench = false, hasBands = true)
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(availableEquipment = null, homeEquipment = home).toEntity(SyncState.SYNCED),
        )
        val state = newViewModel(Place.HOME).await()
        assertThat(state.saved).isEqualTo(home)
        assertThat(state.maxKg).isEqualTo("8")
        assertThat(state.mats).isFalse()
        assertThat(state.bands).isTrue()
        // Without a place argument (the Programme card) the view model is the gym's.
        assertThat(newViewModel().await().place).isEqualTo(Place.GYM)
    }
}
