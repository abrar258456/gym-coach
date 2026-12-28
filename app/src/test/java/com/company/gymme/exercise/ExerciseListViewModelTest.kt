package com.company.gymme.exercise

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
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.sampleProfile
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ExerciseListViewModelTest {
    private lateinit var db: GymDatabase
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var exercises: ExerciseRepository
    private lateinit var profiles: ProfileRepository
    private val auth = FakeAuthRepository()
    private var locale = FakeLocaleManager(AppLanguage.ENGLISH)

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        db = vmScope.db
        exercises = ExerciseRepository(db.exerciseDao()) { LIBRARY }
        profiles = ProfileRepository(
            db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(),
            SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel() = vmScope.create {
        ExerciseListViewModel(exercises, profiles, auth, locale, SystemLanguageProvider { "en" })
    }

    private suspend fun ExerciseListViewModel.await(condition: (ExerciseListUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private suspend fun loaded(): ExerciseListViewModel {
        exercises.ensureLoaded()
        return newViewModel().also { vm -> vm.await { it.rows.isNotEmpty() } }
    }

    private suspend fun signInWith(vararg injuries: Injury) {
        db.profileDao().upsert(sampleProfile().copy(injuries = injuries.toSet()).toEntity(SyncState.SYNCED))
        auth.currentUid.value = "u1"
    }

    @Test fun typingUpdatesQuerySynchronously() = runTest {
        val vm = loaded()
        vm.onQuery("ca")
        assertThat(vm.query.value).isEqualTo("ca")
        vm.onQuery("cat")
        assertThat(vm.query.value).isEqualTo("cat")
    }

    @Test fun emptyLibraryIsNotLoaded() = runTest {
        val vm = newViewModel()
        vm.onQuery("qq")
        val state = vm.await { it.query == "qq" }
        assertThat(state.loaded).isFalse()
        exercises.ensureLoaded()
        assertThat(vm.await { it.loaded }.rows).isEmpty()
    }

    @Test fun noMatchAfterLoadIsStillLoaded() = runTest {
        val vm = loaded()
        assertThat(vm.uiState.value.loaded).isTrue()
        vm.onQuery("zzz")
        val state = vm.await { it.query == "zzz" }
        assertThat(state.loaded).isTrue()
        assertThat(state.rows).isEmpty()
    }

    @Test fun equipmentFilter() = runTest {
        val vm = loaded()
        vm.onEquipment(Equipment.MAT)
        assertThat(vm.await { it.equipment == Equipment.MAT }.rows.map { it.id }).containsExactly("glute_bridge")
        vm.onEquipment(null)
        assertThat(vm.await { it.equipment == null }.rows.map { it.id })
            .containsExactly("back_extension", "glute_bridge", "lat_pulldown")
    }

    @Test fun focusFilterUsesPrimaryMuscles() = runTest {
        val vm = loaded()
        vm.toggleFocus(FocusArea.BACK)
        val state = vm.await { it.focus.isNotEmpty() }
        assertThat(state.rows.map { it.id }).containsExactly("back_extension", "lat_pulldown")
        vm.toggleFocus(FocusArea.BACK)
        assertThat(vm.await { it.focus.isEmpty() }.rows).hasSize(3)
    }

    @Test fun warmupsSeparatedAndIgnoreFilters() = runTest {
        val vm = loaded()
        vm.onEquipment(Equipment.MACHINE)
        val state = vm.await { it.equipment == Equipment.MACHINE }
        assertThat(state.rows.map { it.id }).containsExactly("lat_pulldown")
        // The finisher walk sits with the warm-ups, never among the exercises.
        assertThat(state.warmups.map { it.id }).containsExactly("cat_cow", "incline_treadmill_walk").inOrder()
    }

    @Test fun searchAppliesToRowsAndWarmups() = runTest {
        val vm = loaded()
        vm.onQuery("cat")
        val state = vm.await { it.query == "cat" }
        assertThat(state.rows).isEmpty()
        assertThat(state.warmups.map { it.id }).containsExactly("cat_cow")
    }

    @Test fun avoidForIsIntersectionWithProfileInjuries() = runTest {
        signInWith(Injury.LOWER_BACK_PAIN)
        val vm = loaded()
        val state = vm.await { s -> s.rows.any { it.avoidFor.isNotEmpty() } }
        assertThat(state.rows.associate { it.id to it.avoidFor }).containsExactly(
            "back_extension", setOf(Injury.LOWER_BACK_PAIN),
            "glute_bridge", emptySet<Injury>(),
            "lat_pulldown", emptySet<Injury>(),
        )
    }

    @Test fun noProfileMeansNothingGreyed() = runTest {
        val vm = loaded()
        assertThat(vm.uiState.value.rows.flatMap { it.avoidFor }).isEmpty()
    }

    @Test fun profileInjuryEditUpdatesRowsLive() = runTest {
        signInWith(Injury.LOWER_BACK_PAIN)
        val vm = loaded()
        vm.await { s -> s.rows.any { it.avoidFor.isNotEmpty() } }
        db.profileDao().upsert(sampleProfile().copy(injuries = emptySet()).toEntity(SyncState.SYNCED))
        val state = vm.await { s -> s.rows.all { it.avoidFor.isEmpty() } }
        assertThat(state.rows).hasSize(3)
    }

    @Test fun sortedByLocalizedName() = runTest {
        locale = FakeLocaleManager(AppLanguage.FRENCH)
        val vm = loaded()
        assertThat(vm.uiState.value.rows.map { it.name })
            .containsExactly("Extension lombaire", "Pont fessier", "Tirage vertical").inOrder()
    }

    @Test fun languageChangeRecomputesNamesAndOrder() = runTest {
        val vm = loaded()
        assertThat(vm.uiState.value.rows.map { it.name })
            .containsExactly("Back extension", "Glute bridge", "Lat pulldown").inOrder()
        locale.current = AppLanguage.FRENCH
        vm.refreshLanguage()
        val state = vm.await { s -> s.rows.any { it.name == "Pont fessier" } }
        assertThat(state.rows.map { it.name })
            .containsExactly("Extension lombaire", "Pont fessier", "Tirage vertical").inOrder()
    }

    private companion object {
        fun entry(id: String, equipment: String, muscle: String, en: String, fr: String, warmup: Boolean = false, avoid: String = "") =
            """
            { "id": "$id", "equipment": "$equipment", "primaryMuscles": ["$muscle"], "secondaryMuscles": [],
              "measure": "REPS", "warmupOnly": $warmup, "beginnerSafe": true, "avoidIf": [$avoid], "avoidReason": "",
              "name": {"en": "$en", "fr": "$fr", "ar": "$en"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": {"en": "XXXXXXXXXXX"} }
            """.trimIndent()

        /** The finisher walk: listed with the warm-ups. */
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
                entry("lat_pulldown", "MACHINE", "lats", "Lat pulldown", "Tirage vertical"),
                entry("glute_bridge", "MAT", "glutes", "Glute bridge", "Pont fessier"),
                entry("back_extension", "BODYWEIGHT", "lower_back", "Back extension", "Extension lombaire", avoid = "\"lower_back_pain\""),
                entry("cat_cow", "MAT", "lower_back", "Cat cow", "Chat vache", warmup = true),
                WALK,
            ).joinToString(",")
        } ] }"""
    }
}
