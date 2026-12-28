package com.company.gymme.data.exercise

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.exercise.model.Equipment
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ExerciseRepositoryTest {
    private lateinit var db: GymDatabase
    private lateinit var dao: ExerciseDao
    private var json = ""
    private lateinit var repo: ExerciseRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
        dao = db.exerciseDao()
        repo = ExerciseRepository(dao) { json }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(id: String) = """
        { "id": "$id", "equipment": "MAT", "primaryMuscles": ["glutes"], "secondaryMuscles": ["hamstrings"],
          "measure": "REPS", "warmupOnly": false, "beginnerSafe": true, "avoidIf": [], "avoidReason": "",
          "name": {"en": "Name $id", "fr": "Nom $id", "ar": "اسم $id"},
          "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
          "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
          "videoIds": {"en": "XXXXXXXXXXX"} }
    """.trimIndent()

    private fun library(version: Int, vararg ids: String) =
        """{ "libraryVersion": $version, "exercises": [ ${ids.joinToString(",") { entry(it) }} ] }"""

    @Test fun firstStartLoadsLibrary() = runTest {
        json = library(1, "a", "b")
        repo.ensureLoaded()
        assertThat(repo.observeAll().first()).hasSize(2)
        assertThat(dao.version()).isEqualTo(1)
    }

    @Test fun sameVersionDoesNotRewrite() = runTest {
        json = library(1, "a", "b")
        repo.ensureLoaded()
        dao.insertAll(listOf(dao.get("a")!!.copy(equipment = Equipment.CABLE)))
        repo.ensureLoaded()
        assertThat(dao.get("a")!!.equipment).isEqualTo(Equipment.CABLE)
    }

    @Test fun higherVersionReplacesAndDropsRemoved() = runTest {
        json = library(1, "a", "b")
        repo.ensureLoaded()
        json = library(2, "a", "c")
        repo.ensureLoaded()
        assertThat(repo.observeAll().first().map { it.id }).containsExactly("a", "c")
        assertThat(dao.version()).isEqualTo(2)
    }

    @Test fun getReturnsParsedExercise() = runTest {
        json = library(1, "a")
        repo.ensureLoaded()
        val e = repo.get("a")!!
        assertThat(e.name.fr).isEqualTo("Nom a")
        assertThat(e.equipment).isEqualTo(Equipment.MAT)
        assertThat(repo.get("missing")).isNull()
    }
}
