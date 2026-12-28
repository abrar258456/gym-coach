package com.company.gymme.data.local

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Sex
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class OnboardingDraftDaoTest {
    private lateinit var db: GymDatabase
    private lateinit var dao: OnboardingDraftDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            GymDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.onboardingDraftDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun draft(uid: String = "a") = OnboardingDraftEntity(
        uid = uid,
        step = 3,
        name = "Sam",
        sex = Sex.MALE,
        age = 30,
        heightCm = 180,
        weightKg = null,
        waistCm = 85,
        goals = setOf(Goal.BUILD_MUSCLE, Goal.LOSE_FAT),
        focusAreas = setOf(FocusArea.CHEST, FocusArea.SHOULDERS),
        injuries = emptySet(),
        injuriesAnswered = true,
        trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY),
        updatedAt = 5,
    )

    @Test
    fun upsertThenGet() = runTest {
        dao.upsert(draft())
        assertThat(dao.get("a")).isEqualTo(draft())
    }

    @Test
    fun deleteAllClears() = runTest {
        dao.upsert(draft())
        dao.deleteAll()
        assertThat(dao.get("a")).isNull()
    }

    @Test
    fun getForOtherUidIsNull() = runTest {
        dao.upsert(draft("a"))
        assertThat(dao.get("b")).isNull()
    }

    @Test
    fun injuryAndNullFieldsRoundTrip() = runTest {
        val d = draft().copy(injuries = setOf(Injury.KNEE_PAIN), name = null, sex = null)
        dao.upsert(d)
        assertThat(dao.get("a")).isEqualTo(d)
    }
}
