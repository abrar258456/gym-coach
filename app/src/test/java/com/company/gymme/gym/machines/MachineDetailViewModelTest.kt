package com.company.gymme.gym.machines

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleMachine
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
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class MachineDetailViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var machines: GymMachineRepository
    private lateinit var exercises: ExerciseRepository
    private val photos = CountingPhotos()
    private var failClock = false

    private class CountingPhotos : MachinePhotos {
        val deleted = mutableListOf<String>()
        override fun dirFor(machineId: String) = File(System.getProperty("java.io.tmpdir"), machineId)
        override fun deleteFor(machineId: String) {
            deleted += machineId
        }
        override fun deleteAll() = Unit
    }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        exercises = ExerciseRepository(vmScope.db.exerciseDao()) { LIBRARY }
        machines = GymMachineRepository(
            vmScope.db.gymMachineDao(), vmScope.db, photos, FakeGymMachineRemote(),
            SyncScheduler(WorkManager.getInstance(context)),
            Clock {
                if (failClock) throw IllegalStateException("disk full")
                2_000L
            },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(id: String, language: AppLanguage = AppLanguage.ENGLISH) = vmScope.create {
        MachineDetailViewModel(
            SavedStateHandle(mapOf("id" to id)), machines, exercises,
            FakeLocaleManager(language), SystemLanguageProvider { "en" },
        )
    }

    private suspend fun MachineDetailViewModel.await(condition: (MachineDetailUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    @Test fun showsNameAndLocalizedExercises() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1", photoUrl = "https://x/m.jpg"))
        val state = newViewModel("m1").await { it.loaded && !it.gone }
        assertThat(state.name).isEqualTo("Chest press")
        assertThat(state.photo).isEqualTo("https://x/m.jpg")
        assertThat(state.exercises)
            .containsExactly("chest_press" to "Chest press", "incline_press" to "Incline press").inOrder()
        assertThat(state.confirmRemove).isFalse()
    }

    @Test fun exerciseNamesFollowTheLanguage() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1"))
        val state = newViewModel("m1", AppLanguage.FRENCH).await { it.loaded && !it.gone }
        assertThat(state.exercises.map { it.second }).containsExactly("Developpe couche", "Developpe incline").inOrder()
    }

    @Test fun removeNeedsConfirmationAndCanBeDismissed() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1"))
        val vm = newViewModel("m1")
        vm.await { it.loaded && !it.gone }
        vm.requestRemove()
        assertThat(vm.await { it.confirmRemove }.gone).isFalse()
        vm.dismissRemove()
        assertThat(vm.await { !it.confirmRemove }.gone).isFalse()
        assertThat(machines.observe("m1").first()).isNotNull()
    }

    @Test fun confirmRemovesOnceOnDoubleTapAndReportsGone() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1"))
        val vm = newViewModel("m1")
        vm.await { it.loaded && !it.gone }
        vm.requestRemove()
        vm.confirmRemove()
        vm.confirmRemove()
        val state = vm.await { it.gone }
        assertThat(state.confirmRemove).isFalse()
        assertThat(machines.observe("m1").first()).isNull()
        assertThat(photos.deleted).containsExactly("m1")
    }

    @Test fun confirmWithoutRequestDoesNothing() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1"))
        val vm = newViewModel("m1")
        vm.await { it.loaded && !it.gone }
        vm.confirmRemove()
        assertThat(machines.observe("m1").first()).isNotNull()
        assertThat(vm.uiState.value.gone).isFalse()
    }

    @Test fun failedRemoveReportsErrorAndCanBeRetried() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1"))
        // An uploaded machine is only tombstoned, which needs the clock.
        vmScope.db.gymMachineDao().markSynced("m1", 2_000)
        val vm = newViewModel("m1")
        vm.await { it.loaded && !it.gone }
        failClock = true
        vm.requestRemove()
        vm.confirmRemove()
        val failed = vm.await { it.removeFailed }
        assertThat(failed.confirmRemove).isFalse()
        assertThat(failed.gone).isFalse()
        vm.errorShown()
        assertThat(vm.await { !it.removeFailed }.gone).isFalse()
        failClock = false
        vm.requestRemove()
        vm.confirmRemove()
        assertThat(vm.await { it.gone }.removeFailed).isFalse()
    }

    @Test fun unknownMachineIsGone() = runTest {
        val state = newViewModel("nope").await { it.loaded }
        assertThat(state.gone).isTrue()
    }

    private companion object {
        fun entry(id: String, en: String, fr: String) =
            """
            { "id": "$id", "equipment": "MACHINE", "primaryMuscles": ["chest"], "secondaryMuscles": [],
              "measure": "REPS", "warmupOnly": false, "beginnerSafe": true, "avoidIf": [], "avoidReason": "",
              "name": {"en": "$en", "fr": "$fr", "ar": "$en"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": {} }
            """.trimIndent()

        val LIBRARY = """{ "libraryVersion": 1, "exercises": [ ${
            listOf(
                entry("chest_press", "Chest press", "Developpe couche"),
                entry("incline_press", "Incline press", "Developpe incline"),
            ).joinToString(",")
        } ] }"""
    }
}
