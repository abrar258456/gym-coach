package com.company.gymme.gym.add

import android.app.Application
import android.content.Context
import android.net.Uri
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
import com.company.gymme.gym.model.MachineSource
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleMachine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

private class FakeMachinePhotos(private val root: File) : MachinePhotos {
    val deleted = mutableListOf<String>()
    override fun dirFor(machineId: String) = File(root, machineId).also { it.mkdirs() }
    override fun deleteFor(machineId: String) {
        deleted += machineId
        File(root, machineId).deleteRecursively()
    }
    override fun deleteAll() = Unit
}

/** Copies the file instead of decoding a bitmap. */
private class FakeProcessor : PhotoProcessor() {
    var fail = false
    override fun process(source: File, target: File) {
        if (fail) throw IllegalStateException("bad photo")
        target.writeText(source.readText())
        source.delete()
    }
}

private class FakeReader : PickedPhotoReader {
    var fail = false
    val copied = mutableListOf<Uri>()
    override suspend fun copy(uri: Uri, target: File) {
        if (fail) throw java.io.IOException("unreadable")
        copied += uri
        target.parentFile?.mkdirs()
        target.writeText("picked")
    }
}

private class FakeIdentifier : MachineIdentifier {
    var results = ArrayDeque<IdentifyResult>()
    val calls = mutableListOf<List<String>>()
    var machineIds = mutableListOf<String>()
    override suspend fun identify(uid: String, machineId: String, photos: List<File>, language: String): IdentifyResult {
        calls += photos.map { it.name }
        machineIds += machineId
        return results.removeFirstOrNull() ?: IdentifyResult.Failed(IdentifyFailure.UNAVAILABLE)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AddMachineViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var vmScope: ViewModelTestScope
    private lateinit var exercises: ExerciseRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var photos: FakeMachinePhotos
    private val remote = FakeGymMachineRemote()
    private val processor = FakeProcessor()
    private val identifier = FakeIdentifier()
    private val reader = FakeReader()
    private var clockCalls = 0
    private var failSave = false
    private val ioDispatcher = UnconfinedTestDispatcher() // photo work runs inline: no thread hop to wait for
    private val auth = FakeAuthRepository().apply { currentUid.value = "u1" }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        photos = FakeMachinePhotos(tmp.newFolder("machines"))
        exercises = ExerciseRepository(vmScope.db.exerciseDao()) { LIBRARY }
        machines = GymMachineRepository(
            vmScope.db.gymMachineDao(), vmScope.db, photos, remote,
            SyncScheduler(WorkManager.getInstance(context)), Clock {
                clockCalls++
                if (failSave) throw IllegalStateException("disk full")
                2_000L
            },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(
        handle: Map<String, Any?> = emptyMap(),
        language: AppLanguage = AppLanguage.ENGLISH,
    ) = vmScope.create {
        AddMachineViewModel(
            SavedStateHandle(handle), auth, machines, photos, processor, reader, identifier, exercises,
            FakeLocaleManager(language), SystemLanguageProvider { "en" }, remote, CoroutineScope(Dispatchers.Unconfined),
            ioDispatcher,
        )
    }

    private suspend fun AddMachineViewModel.await(condition: (AddMachineUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(AWAIT_MS) { uiState.first(condition) } }

    private fun AddMachineViewModel.capture(text: String = "jpg") {
        val file = captureTarget()
        file.parentFile!!.mkdirs()
        file.writeText(text)
        onPhotoCaptured(file)
    }

    private suspend fun AddMachineViewModel.photoStep() {
        exercises.ensureLoaded()
        capture()
        await { it.step == AddStep.REVIEW_PHOTO }
        usePhoto()
        await { it.step == AddStep.ASK_STICKER }
    }

    private val suggestedChest = IdentifyResult.Suggested(
        "Chest press machine", listOf("incline_press", "chest_press"), 0.9, listOf("url/machine"),
    )

    private suspend fun AddMachineViewModel.toConfirm(result: IdentifyResult = suggestedChest): AddMachineUiState {
        identifier.results.addLast(result)
        photoStep()
        skipSticker()
        return await { it.step == AddStep.CONFIRM && it.others.isNotEmpty() || it.suggested.isNotEmpty() }
    }

    private suspend fun savedMachines() = withContext(Dispatchers.Default) {
        withTimeout(AWAIT_MS) {
            while (machines.observeAll("u1").first().isEmpty()) delay(10)
            machines.observeAll("u1").first()
        }
    }

    @Test fun happyPathReachesConfirmWithSuggestionsCheckedAndFirst() = runTest {
        val vm = newViewModel()
        val state = vm.toConfirm()
        assertThat(state.name).isEqualTo("Chest press machine")
        assertThat(state.suggested.map { it.id }).containsExactly("incline_press", "chest_press").inOrder()
        assertThat(state.suggested.all { it.checked && it.suggested }).isTrue()
        assertThat(state.suggested.map { it.name }).containsExactly("Incline press", "Chest press").inOrder()
        assertThat(state.others.map { it.id }).containsExactly("cable_row", "lat_pulldown", "leg_extension").inOrder()
        assertThat(state.others.none { it.checked || it.suggested }).isTrue()
        assertThat(state.canConfirm).isTrue()
        assertThat(state.notRecognised).isFalse()
        assertThat(state.photoPath).endsWith("machine.jpg")
        assertThat(File(state.photoPath!!).exists()).isTrue()
    }

    @Test fun lowConfidenceKeepsSuggestionsAndExposesConfidence() = runTest {
        val vm = newViewModel()
        val state = vm.toConfirm(suggestedChest.copy(confidence = 0.4))
        assertThat(state.confidence).isEqualTo(0.4)
        assertThat(state.suggested.map { it.id }).containsExactly("incline_press", "chest_press").inOrder()
        assertThat(state.suggested.all { it.checked }).isTrue()
    }

    @Test fun notRecognisedGoesToConfirmWithNothingChecked() = runTest {
        val vm = newViewModel()
        val state = vm.toConfirm(IdentifyResult.NotRecognised(listOf("url/machine")))
        assertThat(state.notRecognised).isTrue()
        assertThat(state.suggested).isEmpty()
        assertThat(state.others.none { it.checked }).isTrue()
        assertThat(state.canConfirm).isFalse()
    }

    @Test fun failedShowsFailedRetryIdentifiesAgainAndManualGoesToConfirm() = runTest {
        val vm = newViewModel()
        identifier.results.addLast(IdentifyResult.Failed(IdentifyFailure.OFFLINE))
        vm.photoStep()
        vm.skipSticker()
        val failed = vm.await { it.step == AddStep.FAILED }
        assertThat(failed.failure).isEqualTo(IdentifyFailure.OFFLINE)

        identifier.results.addLast(IdentifyResult.Failed(IdentifyFailure.LIMIT_REACHED))
        vm.retry()
        assertThat(identifier.calls).hasSize(2)
        assertThat(vm.await { it.step == AddStep.FAILED }.failure).isEqualTo(IdentifyFailure.LIMIT_REACHED)

        vm.chooseManually()
        val confirm = vm.await { it.step == AddStep.CONFIRM }
        assertThat(confirm.suggested).isEmpty()
        assertThat(confirm.canConfirm).isFalse()
    }

    @Test fun skipStickerSendsOnePhotoAndStickerPathSendsTwoInOrder() = runTest {
        val skip = newViewModel()
        skip.toConfirm()
        assertThat(identifier.calls.single()).containsExactly("machine.jpg")

        identifier.calls.clear()
        val withSticker = newViewModel()
        identifier.results.addLast(suggestedChest)
        withSticker.photoStep()
        withSticker.addSticker()
        withSticker.await { it.step == AddStep.CAMERA_STICKER }
        withSticker.capture()
        withSticker.await { it.step == AddStep.REVIEW_STICKER }
        withSticker.usePhoto()
        val state = withSticker.await { it.step == AddStep.CONFIRM }
        assertThat(identifier.calls.single()).containsExactly("machine.jpg", "sticker.jpg").inOrder()
        assertThat(state.stickerPath).endsWith("sticker.jpg")
    }

    @Test fun retakeGoesBackToTheCamera() = runTest {
        val vm = newViewModel()
        vm.capture()
        vm.await { it.step == AddStep.REVIEW_PHOTO }
        vm.retake()
        val state = vm.await { it.step == AddStep.CAMERA && it.photoPath == null }
        assertThat(state.step).isEqualTo(AddStep.CAMERA)
        assertThat(state.photoPath).isNull()
    }

    @Test fun cameraDeniedStaysOnTheCameraStepUntilManualIsChosen() = runTest {
        exercises.ensureLoaded()
        val vm = newViewModel()
        vm.cameraDenied()
        val denied = vm.await { it.cameraUnavailable }
        assertThat(denied.step).isEqualTo(AddStep.CAMERA)
        assertThat(denied.cameraUnavailable).isTrue()
        vm.chooseManually()
        val state = vm.await { it.step == AddStep.CONFIRM }
        assertThat(state.cameraUnavailable).isFalse()
        assertThat(state.photoPath).isNull()
        assertThat(state.suggested).isEmpty()
        vm.await { it.others.isNotEmpty() }
        vm.toggle("lat_pulldown")
        vm.await { s -> (s.suggested + s.others).any { it.id == "lat_pulldown" && it.checked == true } }
        vm.confirm()
        val saved = savedMachines().single()
        assertThat(saved.source).isEqualTo(MachineSource.MANUAL)
        assertThat(saved.localPhotoPath).isNull()
        assertThat(saved.name).isEqualTo("Lat pulldown")
    }

    @Test fun cameraDeniedOnStickerWaitsThenSkipIdentifiesWithTheMachinePhotoOnly() = runTest {
        val vm = newViewModel()
        identifier.results.addLast(suggestedChest)
        vm.photoStep()
        vm.addSticker()
        vm.cameraDenied()
        vm.await { it.step == AddStep.CAMERA_STICKER && it.cameraUnavailable }
        assertThat(identifier.calls).isEmpty()
        vm.skipSticker()
        vm.await { it.step == AddStep.CONFIRM }
        assertThat(identifier.calls.single()).containsExactly("machine.jpg")
    }

    @Test fun deniedCameraStillAllowsPickingFromTheGallery() = runTest {
        val vm = newViewModel()
        vm.cameraDenied()
        vm.onPhotoPicked(Uri.parse("content://media/1"))
        val state = vm.await { it.step == AddStep.REVIEW_PHOTO }
        assertThat(state.cameraUnavailable).isFalse()
    }

    @Test fun pickedPhotoOnMachineStepGoesToReviewWithTheProcessedFile() = runTest {
        val vm = newViewModel()
        vm.onPhotoPicked(Uri.parse("content://media/1"))
        val state = vm.await { it.step == AddStep.REVIEW_PHOTO }
        assertThat(state.photoPath).endsWith("machine.jpg")
        assertThat(File(state.photoPath!!).readText()).isEqualTo("picked")
        assertThat(reader.copied).hasSize(1)
    }

    @Test fun pickedPhotoOnStickerStepGoesToReviewSticker() = runTest {
        val vm = newViewModel()
        vm.photoStep()
        vm.addSticker()
        vm.onPhotoPicked(Uri.parse("content://media/2"))
        val state = vm.await { it.step == AddStep.REVIEW_STICKER }
        assertThat(state.stickerPath).endsWith("sticker.jpg")
    }

    @Test fun pickedPhotoReadFailureShowsErrorAndKeepsTheStep() = runTest {
        val vm = newViewModel()
        reader.fail = true
        vm.onPhotoPicked(Uri.parse("content://media/1"))
        assertThat(vm.await { it.error != null }.error).isEqualTo(AddMachineError.PHOTO_FAILED)
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.CAMERA)
        assertThat(vm.uiState.value.photoPath).isNull()
    }

    @Test fun pickedPhotoProcessingFailureShowsErrorAndKeepsTheStep() = runTest {
        val vm = newViewModel()
        processor.fail = true
        vm.onPhotoPicked(Uri.parse("content://media/1"))
        assertThat(vm.await { it.error != null }.error).isEqualTo(AddMachineError.PHOTO_FAILED)
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.CAMERA)
    }

    @Test fun pickedPhotoAfterCancelOrOnAnotherStepIsDiscarded() = runTest {
        val vm = newViewModel()
        vm.cancel()
        vm.onPhotoPicked(Uri.parse("content://media/1"))
        assertThat(reader.copied).isEmpty()
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.CAMERA)
        assertThat(vm.uiState.value.photoPath).isNull()

        val vm2 = newViewModel()
        vm2.capture()
        vm2.await { it.step == AddStep.REVIEW_PHOTO }
        vm2.onPhotoPicked(Uri.parse("content://media/1"))
        assertThat(reader.copied).isEmpty()
        assertThat(vm2.uiState.value.step).isEqualTo(AddStep.REVIEW_PHOTO)
    }

    @Test fun cancelAfterThePickCompletedDeletesThePhotoDir() = runTest {
        val vm = newViewModel()
        vm.onPhotoPicked(Uri.parse("content://media/1"))
        vm.await { it.step == AddStep.REVIEW_PHOTO }
        vm.cancel()
        assertThat(photos.deleted).hasSize(1)
    }

    @Test fun captureErrorShowsErrorAndStaysOnTheCamera() = runTest {
        val vm = newViewModel()
        vm.cameraFailed(unusable = false)
        val state = vm.await { it.error != null }
        assertThat(state.step).isEqualTo(AddStep.CAMERA)
        assertThat(state.error).isEqualTo(AddMachineError.PHOTO_FAILED)
    }

    @Test fun unusableCameraOnMachineStepOffersGalleryOrManualWithError() = runTest {
        val vm = newViewModel()
        vm.cameraFailed(unusable = true)
        val state = vm.await { it.cameraUnavailable && it.error != null }
        assertThat(state.step).isEqualTo(AddStep.CAMERA)
        assertThat(state.cameraUnavailable).isTrue()
        assertThat(state.error).isEqualTo(AddMachineError.PHOTO_FAILED)
        assertThat(state.photoPath).isNull()
    }

    @Test fun unusableCameraOnStickerStepOffersSkip() = runTest {
        val vm = newViewModel()
        identifier.results.addLast(suggestedChest)
        vm.photoStep()
        vm.addSticker()
        vm.cameraFailed(unusable = true)
        vm.await { it.step == AddStep.CAMERA_STICKER && it.cameraUnavailable }
        vm.skipSticker()
        val state = vm.await { it.step == AddStep.CONFIRM }
        assertThat(state.error).isEqualTo(AddMachineError.PHOTO_FAILED)
        assertThat(identifier.calls.single()).containsExactly("machine.jpg")
    }

    @Test fun confirmSavesOnceOnDoubleCallWithAiData() = runTest {
        val vm = newViewModel()
        val state = vm.toConfirm()
        vm.onName("  My press  ")
        vm.toggle("chest_press")
        vm.await { s -> (s.suggested + s.others).any { it.id == "chest_press" && it.checked == false } }
        vm.confirm()
        vm.confirm()
        val done = vm.await { it.done }
        val saved = savedMachines()
        assertThat(saved).hasSize(1)
        assertThat(clockCalls).isEqualTo(1) // one save only: the second tap was ignored
        assertThat(done.done).isTrue()
        val m = saved.single()
        assertThat(m.name).isEqualTo("My press")
        assertThat(m.exerciseIds).containsExactly("incline_press")
        assertThat(m.source).isEqualTo(MachineSource.AI)
        assertThat(m.confidence).isEqualTo(0.9)
        assertThat(m.uid).isEqualTo("u1")
        assertThat(m.localPhotoPath).isEqualTo(state.photoPath)
        assertThat(m.photoUrl).isEqualTo("url/machine")
        assertThat(m.id).isEqualTo(identifier.machineIds.single())
    }

    @Test fun emptyNameUsesFirstCheckedExerciseName() = runTest {
        val vm = newViewModel()
        vm.toConfirm()
        vm.onName("   ")
        vm.confirm()
        vm.await { it.done }
        assertThat(savedMachines().single().name).isEqualTo("Incline press")
    }

    @Test fun frenchNamesAreUsedForChoices() = runTest {
        exercises.ensureLoaded()
        val vm = newViewModel(language = AppLanguage.FRENCH)
        identifier.results.addLast(suggestedChest)
        vm.photoStep()
        vm.skipSticker()
        val state = vm.await { it.step == AddStep.CONFIRM && it.suggested.isNotEmpty() }
        assertThat(state.language).isEqualTo("fr")
        assertThat(state.suggested.first().name).isEqualTo("Developpe incline")
    }

    @Test fun manualAfterNotRecognisedSavesAsManual() = runTest {
        val vm = newViewModel()
        vm.toConfirm(IdentifyResult.NotRecognised(listOf("url/machine")))
        vm.toggle("cable_row")
        vm.await { s -> (s.suggested + s.others).any { it.id == "cable_row" && it.checked == true } }
        vm.confirm()
        vm.await { it.done }
        val m = savedMachines().single()
        assertThat(m.source).isEqualTo(MachineSource.MANUAL)
        assertThat(m.confidence).isNull()
    }

    @Test fun nameIsCutAtSixty() = runTest {
        val vm = newViewModel()
        vm.onName("x".repeat(80))
        assertThat(vm.await { it.name.length == 60 }.name).hasLength(60)
    }

    @Test fun toggleOthersExpandsAndCollapses() = runTest {
        val vm = newViewModel()
        // no suggestions (manual flow): the only list, so it starts expanded
        assertThat(vm.await { it.othersExpanded }.othersExpanded).isTrue()
        vm.toggleOthers()
        assertThat(vm.await { !it.othersExpanded }.othersExpanded).isFalse()
        vm.toggleOthers()
        assertThat(vm.await { it.othersExpanded }.othersExpanded).isTrue()
    }

    @Test fun othersStartCollapsedWhenThereAreSuggestions() = runTest {
        exercises.ensureLoaded()
        val vm = newViewModel()
        val state = vm.toConfirm()
        assertThat(state.suggested).isNotEmpty()
        assertThat(state.othersExpanded).isFalse()
    }

    @Test fun editModeLoadsMachineAndSavesKeepingIdAndCreatedAt() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1", localPhotoPath = "/p.jpg", photoUrl = "https://p"))
        val vm = newViewModel(mapOf("machineId" to "m1"))
        val state = vm.await { it.name == "Chest press" && it.suggested.isNotEmpty() }
        assertThat(state.editing).isTrue()
        assertThat(state.step).isEqualTo(AddStep.CONFIRM)
        assertThat(state.suggested.filter { it.checked }.map { it.id })
            .containsExactly("chest_press", "incline_press")
        assertThat(state.canConfirm).isTrue()

        vm.onName("Renamed")
        vm.toggle("incline_press")
        vm.await { s -> (s.suggested + s.others).any { it.id == "incline_press" && it.checked == false } }
        vm.confirm()
        vm.await { it.done }
        val saved = machines.observeAll("u1").first().single()
        assertThat(saved.id).isEqualTo("m1")
        assertThat(saved.name).isEqualTo("Renamed")
        assertThat(saved.exerciseIds).containsExactly("chest_press")
        assertThat(saved.createdAt).isEqualTo(2_000L) // stamped by the first save, kept by the second
        assertThat(saved.localPhotoPath).isEqualTo("/p.jpg")
        assertThat(saved.photoUrl).isEqualTo("https://p")
        assertThat(saved.source).isEqualTo(MachineSource.AI)
        assertThat(saved.confidence).isEqualTo(0.9)
        assertThat(identifier.calls).isEmpty()
    }

    @Test fun editModeOfUnknownMachineIsDone() = runTest {
        val vm = newViewModel(mapOf("machineId" to "gone"))
        assertThat(vm.await { it.done }.done).isTrue()
    }

    @Test fun cancelOfNewMachineDeletesItsPhotoDirButEditDoesNothing() = runTest {
        val vm = newViewModel()
        vm.capture()
        vm.await { it.step == AddStep.REVIEW_PHOTO }
        vm.cancel()
        assertThat(photos.deleted).hasSize(1)

        machines.save(sampleMachine(id = "m1"))
        val edit = newViewModel(mapOf("machineId" to "m1"))
        edit.await { it.name.isNotEmpty() }
        edit.cancel()
        assertThat(photos.deleted).hasSize(1)
    }

    @Test fun cancelOfNewMachineWithUploadedPhotosDeletesThemRemotely() = runTest {
        val vm = newViewModel()
        vm.toConfirm()
        vm.cancel()
        assertThat(remote.deleted).containsExactly(identifier.machineIds.single())
    }

    @Test fun cancelWithoutUploadedPhotosOrInEditDoesNotTouchTheRemote() = runTest {
        val vm = newViewModel()
        vm.capture()
        vm.await { it.step == AddStep.REVIEW_PHOTO }
        vm.cancel()
        machines.save(sampleMachine(id = "m1", photoUrl = "https://p"))
        val edit = newViewModel(mapOf("machineId" to "m1"))
        edit.await { it.name.isNotEmpty() }
        edit.cancel()
        assertThat(remote.deleted).isEmpty()
    }

    @Test fun cancelSurvivesAFailingRemoteDelete() = runTest {
        val vm = newViewModel()
        vm.toConfirm()
        remote.deleteError = java.io.IOException("offline")
        vm.cancel()
        assertThat(remote.deleted).isEmpty()
    }

    @Test fun editModeShowsTheStoredPhotoUrl() = runTest {
        machines.save(sampleMachine(id = "m1", photoUrl = "https://p"))
        val vm = newViewModel(mapOf("machineId" to "m1"))
        assertThat(vm.await { it.name.isNotEmpty() }.photoUrl).isEqualTo("https://p")
    }

    @Test fun editConfirmKeepsUrlsWrittenBySyncAfterOpening() = runTest {
        exercises.ensureLoaded()
        machines.save(sampleMachine(id = "m1", localPhotoPath = "/p.jpg"))
        val vm = newViewModel(mapOf("machineId" to "m1"))
        vm.await { it.name.isNotEmpty() && it.suggested.isNotEmpty() }
        vmScope.db.gymMachineDao().setPhotoUrls("m1", "https://new", "https://sticker")
        vm.onName("Renamed")
        vm.confirm()
        vm.await { it.done }
        val saved = machines.observeAll("u1").first().single()
        assertThat(saved.name).isEqualTo("Renamed")
        assertThat(saved.photoUrl).isEqualTo("https://new")
        assertThat(saved.stickerPhotoUrl).isEqualTo("https://sticker")
        assertThat(saved.localPhotoPath).isEqualTo("/p.jpg")
    }

    @Test fun suggestedNameSurvivesRenamingAndIsNotShownInEditMode() = runTest {
        val vm = newViewModel()
        vm.toConfirm()
        vm.onName("My name")
        assertThat(vm.await { it.name == "My name" }.suggestedName).isEqualTo("Chest press machine")
        assertThat(vm.await { it.name == "My name" }.name).isEqualTo("My name")

        machines.save(sampleMachine(id = "m1"))
        val edit = newViewModel(mapOf("machineId" to "m1"))
        assertThat(edit.await { it.name.isNotEmpty() }.suggestedName).isNull()
    }

    @Test fun stateIsRestoredFromSavedStateHandleAndIdentifyingReidentifies() = runTest {
        exercises.ensureLoaded()
        val photo = File(photos.dirFor("new1"), "machine.jpg").also { it.writeText("jpg") }
        identifier.results.addLast(suggestedChest)
        val vm = newViewModel(
            mapOf("newMachineId" to "new1", "step" to "IDENTIFYING", "photoPath" to photo.absolutePath),
        )
        val state = vm.await { it.step == AddStep.CONFIRM && it.suggested.isNotEmpty() }
        assertThat(identifier.machineIds).containsExactly("new1")
        assertThat(identifier.calls.single()).containsExactly("machine.jpg")
        assertThat(state.photoPath).isEqualTo(photo.absolutePath)
    }

    @Test fun reviewStepIsRestoredAsIs() = runTest {
        val dir = photos.dirFor("new1")
        val photo = File(dir, "machine.jpg").also { it.writeText("jpg") }
        val vm = newViewModel(
            mapOf("newMachineId" to "new1", "step" to "ASK_STICKER", "photoPath" to photo.absolutePath),
        )
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.ASK_STICKER)
        assertThat(vm.uiState.value.photoPath).isEqualTo(photo.absolutePath)
        assertThat(vm.captureTarget().parentFile).isEqualTo(dir)
    }

    @Test fun failedProcessingStaysOnCamera() = runTest {
        val vm = newViewModel()
        processor.fail = true
        vm.capture()
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.CAMERA)
        assertThat(vm.uiState.value.photoPath).isNull()
        assertThat(vm.await { it.error != null }.error).isEqualTo(AddMachineError.PHOTO_FAILED)
        vm.errorShown()
        assertThat(vm.await { it.error == null }.error).isNull()
    }

    @Test fun failedSaveShowsErrorAndAllowsRetry() = runTest {
        val vm = newViewModel()
        vm.toConfirm()
        failSave = true
        vm.confirm()
        val state = vm.await { it.error != null }
        assertThat(state.error).isEqualTo(AddMachineError.SAVE_FAILED)
        assertThat(state.done).isFalse()
        assertThat(state.saving).isFalse()
        vm.errorShown()
        failSave = false
        vm.confirm()
        vm.await { it.done }
        assertThat(savedMachines()).hasSize(1)
    }

    @Test fun restoredFailedStaysFailedWithoutIdentifying() = runTest {
        val photo = File(photos.dirFor("new1"), "machine.jpg").also { it.writeText("jpg") }
        val vm = newViewModel(
            mapOf(
                "newMachineId" to "new1", "step" to "FAILED", "photoPath" to photo.absolutePath,
                "failure" to "OFFLINE",
            ),
        )
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.FAILED)
        assertThat(vm.uiState.value.failure).isEqualTo(IdentifyFailure.OFFLINE)
        assertThat(identifier.calls).isEmpty()
    }

    @Test fun restoredConfirmKeepsSuggestionsAndEditsWithoutIdentifying() = runTest {
        exercises.ensureLoaded()
        val photo = File(photos.dirFor("new1"), "machine.jpg").also { it.writeText("jpg") }
        val vm = newViewModel(
            mapOf(
                "newMachineId" to "new1", "step" to "CONFIRM", "photoPath" to photo.absolutePath,
                "name" to "My press", "checked" to arrayListOf("chest_press"),
                "suggestedIds" to arrayListOf("incline_press", "chest_press"), "aiSuggested" to true,
                "notRecognised" to false, "confidence" to 0.4, "photoUrls" to arrayListOf("url/machine"),
            ),
        )
        val state = vm.await { it.suggested.isNotEmpty() }
        assertThat(identifier.calls).isEmpty()
        assertThat(state.step).isEqualTo(AddStep.CONFIRM)
        assertThat(state.name).isEqualTo("My press")
        assertThat(state.confidence).isEqualTo(0.4)
        assertThat(state.suggested.map { it.id to it.checked })
            .containsExactly("incline_press" to false, "chest_press" to true).inOrder()
        vm.confirm()
        vm.await { it.done }
        val m = savedMachines().single()
        assertThat(m.source).isEqualTo(MachineSource.AI)
        assertThat(m.exerciseIds).containsExactly("chest_press")
        assertThat(m.photoUrl).isEqualTo("url/machine")
    }

    @Test fun restoredManualConfirmStaysManual() = runTest {
        exercises.ensureLoaded()
        val photo = File(photos.dirFor("new1"), "machine.jpg").also { it.writeText("jpg") }
        val vm = newViewModel(
            mapOf(
                "newMachineId" to "new1", "step" to "CONFIRM", "photoPath" to photo.absolutePath,
                "checked" to arrayListOf("cable_row"), "notRecognised" to true,
            ),
        )
        val state = vm.await { it.others.isNotEmpty() }
        assertThat(identifier.calls).isEmpty()
        assertThat(state.notRecognised).isTrue()
        assertThat(state.suggested).isEmpty()
        assertThat(state.others.filter { it.checked }.map { it.id }).containsExactly("cable_row")
    }

    @Test fun captureAfterCancelIsDiscardedAndSecondCaptureIsDeleted() = runTest {
        val vm = newViewModel()
        vm.cancel()
        val late = vm.captureTarget().also { it.writeText("jpg") }
        vm.onPhotoCaptured(late)
        assertThat(late.exists()).isFalse()
        assertThat(vm.uiState.value.step).isEqualTo(AddStep.CAMERA)

        val vm2 = newViewModel()
        vm2.capture()
        val second = vm2.captureTarget().also { it.writeText("jpg") }
        vm2.onPhotoCaptured(second)
        assertThat(second.exists()).isFalse()
    }

    private companion object {
        /** Only Room (real executor threads) still needs real time; generous so a loaded machine cannot flake. */
        const val AWAIT_MS = 30_000L

        fun entry(id: String, equipment: String, en: String, fr: String) =
            """
            { "id": "$id", "equipment": "$equipment", "primaryMuscles": ["chest"], "secondaryMuscles": [],
              "measure": "REPS", "warmupOnly": false, "beginnerSafe": true, "avoidIf": [], "avoidReason": "",
              "name": {"en": "$en", "fr": "$fr", "ar": "$en"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": {} }
            """.trimIndent()

        /** The finisher walk: a MACHINE entry no photo or manual pick ever adds. */
        val WALK = """
            { "id": "incline_treadmill_walk", "equipment": "MACHINE", "primaryMuscles": ["quads"], "secondaryMuscles": [],
              "measure": "DURATION_SEC", "warmupOnly": false, "finisherOnly": true, "beginnerSafe": true, "avoidIf": [],
              "avoidReason": "", "name": {"en": "Incline treadmill walk", "fr": "Marche inclinee", "ar": "Incline treadmill walk"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": {} }
        """.trimIndent()

        val LIBRARY = """{ "libraryVersion": 1, "exercises": [ ${
            listOf(
                entry("chest_press", "MACHINE", "Chest press", "Developpe couche"),
                entry("incline_press", "MACHINE", "Incline press", "Developpe incline"),
                entry("lat_pulldown", "CABLE", "Lat pulldown", "Tirage vertical"),
                entry("leg_extension", "MACHINE", "Leg extension", "Extension jambes"),
                entry("cable_row", "CABLE", "Cable row", "Rowing cable"),
                entry("glute_bridge", "MAT", "Glute bridge", "Pont fessier"),
                WALK,
            ).joinToString(",")
        } ] }"""
    }
}
