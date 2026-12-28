package com.company.gymme.gym.machines

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeGymMachineRemote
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class MyMachinesViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var vmScope: ViewModelTestScope
    private lateinit var machines: GymMachineRepository
    private val auth = FakeAuthRepository().apply { currentUid.value = "u1" }

    private object NoPhotos : MachinePhotos {
        override fun dirFor(machineId: String) = File(System.getProperty("java.io.tmpdir"), machineId)
        override fun deleteFor(machineId: String) = Unit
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
        machines = GymMachineRepository(
            vmScope.db.gymMachineDao(), vmScope.db, NoPhotos, FakeGymMachineRemote(),
            SyncScheduler(WorkManager.getInstance(context)), Clock { 2_000L },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel() = vmScope.create { MyMachinesViewModel(auth, machines) }

    private suspend fun MyMachinesViewModel.await(condition: (MyMachinesUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    @Test fun loadsEmptyList() = runTest {
        val state = newViewModel().await { it.loaded }
        assertThat(state.machines).isEmpty()
    }

    @Test fun mapsRowsAndPrefersTheLocalPhoto() = runTest {
        val local = tmp.newFile("photo.jpg")
        machines.save(sampleMachine(id = "a", localPhotoPath = local.absolutePath, photoUrl = "https://x/a.jpg"))
        machines.save(sampleMachine(id = "b", photoUrl = "https://x/b.jpg"))
        machines.save(sampleMachine(id = "c"))
        val state = newViewModel().await { it.loaded && it.machines.size == 3 }
        val byId = state.machines.associateBy { it.id }
        assertThat(byId.getValue("a").photo).isEqualTo(local.absolutePath)
        assertThat(byId.getValue("b").photo).isEqualTo("https://x/b.jpg")
        assertThat(byId.getValue("c").photo).isNull()
        assertThat(byId.getValue("a").exerciseCount).isEqualTo(2)
        assertThat(byId.getValue("a").name).isEqualTo("Chest press")
    }

    @Test fun missingLocalFileFallsBackToTheUrl() = runTest {
        machines.save(sampleMachine(id = "a", localPhotoPath = "/gone/photo.jpg", photoUrl = "https://x/a.jpg"))
        val state = newViewModel().await { it.loaded && it.machines.isNotEmpty() }
        assertThat(state.machines.single().photo).isEqualTo("https://x/a.jpg")
    }

    @Test fun onlyTheSignedInUsersMachines() = runTest {
        machines.save(sampleMachine(id = "a", uid = "u1"))
        machines.save(sampleMachine(id = "b", uid = "other"))
        val state = newViewModel().await { it.loaded && it.machines.isNotEmpty() }
        assertThat(state.machines.map { it.id }).containsExactly("a")
    }
}
