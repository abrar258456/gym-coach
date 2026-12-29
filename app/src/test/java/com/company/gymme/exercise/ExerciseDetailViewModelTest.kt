package com.company.gymme.exercise

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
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
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.seed
import com.company.gymme.testing.ViewModelTestScope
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ExerciseDetailViewModelTest {
    private lateinit var db: GymDatabase
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var exercises: ExerciseRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var workouts: WorkoutRepository
    private val auth = FakeAuthRepository()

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
        workouts = WorkoutRepository(
            db.workoutDao(), db, FakeSessionRemote(), SyncScheduler(WorkManager.getInstance(context)), Clock { 1000L },
            IdGenerator { "id" },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(
        id: String = "glute_bridge",
        locale: AppLanguage = AppLanguage.ENGLISH,
        systemLanguage: String = "en",
    ) = vmScope.create {
        ExerciseDetailViewModel(
            SavedStateHandle(mapOf("id" to id)), exercises, profiles, auth, workouts,
            FakeLocaleManager(locale), SystemLanguageProvider { systemLanguage }, Dispatchers.IO,
        )
    }

    private suspend fun ExerciseDetailViewModel.await(condition: (ExerciseDetailUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    @Test fun loadsExerciseAndPicksVideoForLanguage() = runTest {
        exercises.ensureLoaded()
        val state = newViewModel(locale = AppLanguage.FRENCH).await { it.exercise != null }
        assertThat(state.exercise?.id).isEqualTo("glute_bridge")
        assertThat(state.language).isEqualTo("fr")
        assertThat(state.videoId).isEqualTo("FRFRFRFRFRF")
        assertThat(state.notFound).isFalse()
    }

    @Test fun systemLocaleUsesProviderLanguage() = runTest {
        exercises.ensureLoaded()
        val state = newViewModel(locale = AppLanguage.SYSTEM, systemLanguage = "ar").await { it.exercise != null }
        assertThat(state.language).isEqualTo("ar")
        assertThat(state.videoId).isEqualTo("ENENENENENE")
    }

    @Test fun unknownIdIsNotFound() = runTest {
        exercises.ensureLoaded()
        val state = newViewModel(id = "nope").await { it.notFound }
        assertThat(state.exercise).isNull()
    }

    @Test fun fillsInWhenLibraryLoadsAfterOpening() = runTest {
        val vm = newViewModel()
        assertThat(vm.uiState.value.notFound).isFalse()
        exercises.ensureLoaded()
        assertThat(vm.await { it.exercise != null }.notFound).isFalse()
    }

    @Test fun avoidBannerFromProfileInjuries() = runTest {
        db.profileDao().upsert(
            sampleProfile().copy(injuries = setOf(Injury.LOWER_BACK_PAIN, Injury.KNEE_PAIN)).toEntity(SyncState.SYNCED),
        )
        auth.currentUid.value = "u1"
        exercises.ensureLoaded()
        val state = newViewModel(id = "back_extension").await { it.avoidFor.isNotEmpty() }
        assertThat(state.avoidFor).containsExactly(Injury.LOWER_BACK_PAIN)
    }

    @Test fun resultsAndSexOfTheSignedInUser() = runTest {
        db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED))
        db.seed(session("a", 1_000L, "glute_bridge", 10))
        db.seed(session("b", 2_000L, "glute_bridge", 12))
        auth.currentUid.value = "u1"
        exercises.ensureLoaded()
        val state = newViewModel().await { it.results?.points?.size == 2 && it.sex != null }
        assertThat(state.sex).isEqualTo(sampleProfile().sex)
        assertThat(state.results!!.points).hasSize(2)
        assertThat(state.results!!.latest.reps).isEqualTo(12)
    }

    @Test fun noResultsForAnExerciseNeverLogged() = runTest {
        db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED))
        db.seed(session("a", 1_000L, "back_extension", 10))
        auth.currentUid.value = "u1"
        exercises.ensureLoaded()
        val state = newViewModel().await { it.exercise != null && it.sex != null }
        assertThat(state.results).isNull()
    }

    private fun session(id: String, startedAt: Long, exerciseId: String, reps: Int) = WorkoutSession(
        id = id, uid = "u1", planDayId = null, startedAt = startedAt, finishedAt = startedAt + 500, updatedAt = startedAt + 500,
        exercises = listOf(SessionExercise(0, 0, exerciseId, false)),
        sets = listOf(LoggedSet("${id}_0_1", id, exerciseId, 0, 1, null, reps, null, Effort.GOOD, startedAt)),
    )

    private companion object {
        fun entry(id: String, videos: String, avoid: String = "") =
            """
            { "id": "$id", "equipment": "MAT", "primaryMuscles": ["glutes"], "secondaryMuscles": [],
              "measure": "REPS", "warmupOnly": false, "beginnerSafe": true, "avoidIf": [$avoid], "avoidReason": "",
              "name": {"en": "$id", "fr": "$id", "ar": "$id"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": $videos }
            """.trimIndent()

        val LIBRARY = """{ "libraryVersion": 1, "exercises": [ ${
            listOf(
                entry("glute_bridge", """{"en": "ENENENENENE", "fr": "FRFRFRFRFRF"}"""),
                entry("back_extension", """{"en": "ENENENENENE"}""", "\"lower_back_pain\""),
            ).joinToString(",")
        } ] }"""
    }
}
