package com.company.gymme.data.local

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Sex
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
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
class ProfileDaoTest {
    private lateinit var db: GymDatabase
    private lateinit var dao: ProfileDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            GymDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.profileDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun profile(
        uid: String = "u1",
        name: String = "A",
        updatedAt: Long = 1,
        syncState: SyncState = SyncState.PENDING,
        goals: Set<Goal> = setOf(Goal.TONE),
        injuries: Set<Injury> = emptySet(),
    ) = ProfileEntity(
        uid = uid,
        name = name,
        sex = Sex.FEMALE,
        age = 28,
        heightCm = 165,
        weightKg = 60.5,
        waistCm = 70,
        goals = goals,
        focusAreas = setOf(FocusArea.GLUTES, FocusArea.BACK),
        injuries = injuries,
        level = Level.BEGINNER,
        trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
        language = "en",
        updatedAt = updatedAt,
        syncState = syncState,
    )

    @Test
    fun upsertThenObserveReturnsRow() = runTest {
        val p = profile()
        dao.upsert(p)
        assertThat(dao.observe("u1").first()).isEqualTo(p)
    }

    @Test
    fun upsertSameUidReplacesRow() = runTest {
        dao.upsert(profile(name = "A"))
        dao.upsert(profile(name = "B"))
        assertThat(dao.observe("u1").first()?.name).isEqualTo("B")
    }

    @Test
    fun pendingReturnsOnlyPendingRows() = runTest {
        dao.upsert(profile(uid = "u1", syncState = SyncState.PENDING))
        dao.upsert(profile(uid = "u2", syncState = SyncState.SYNCED))
        assertThat(dao.pending().map { it.uid }).containsExactly("u1")
    }

    @Test
    fun markSyncedClearsPending() = runTest {
        dao.upsert(profile(updatedAt = 1))
        dao.markSynced("u1", 1)
        assertThat(dao.pending()).isEmpty()
    }

    @Test
    fun markSyncedIgnoresStaleUpdatedAt() = runTest {
        dao.upsert(profile(updatedAt = 2))
        dao.markSynced("u1", 1)
        assertThat(dao.pending()).hasSize(1)
    }

    @Test
    fun setsRoundTripThroughRoom() = runTest {
        val p = profile(goals = setOf(Goal.TONE, Goal.GET_STRONGER), injuries = emptySet())
        dao.upsert(p)
        assertThat(dao.get("u1")).isEqualTo(p)
    }

    @Test
    fun getReturnsNullForUnknownUid() = runTest {
        assertThat(dao.get("nobody")).isNull()
    }

    @Test
    fun deleteAllClearsRows() = runTest {
        dao.upsert(profile(uid = "u1"))
        dao.upsert(profile(uid = "u2"))
        dao.deleteAll()
        assertThat(dao.get("u1")).isNull()
        assertThat(dao.get("u2")).isNull()
    }
}
