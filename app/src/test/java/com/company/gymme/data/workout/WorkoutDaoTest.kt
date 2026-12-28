package com.company.gymme.data.workout

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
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
class WorkoutDaoTest {
    private lateinit var db: GymDatabase
    private lateinit var dao: WorkoutDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            GymDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.workoutDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun session(
        id: String,
        uid: String = "u1",
        startedAt: Long = 1,
        finishedAt: Long? = null,
        updatedAt: Long = 1,
        syncState: SyncState = SyncState.PENDING,
    ) = WorkoutSessionEntity(id, uid, null, startedAt, finishedAt, updatedAt, syncState)

    private fun set(id: String, sessionId: String, exerciseId: String = "squat", loggedAt: Long = 1) =
        WorkoutSetEntity(id, sessionId, exerciseId, 0, 1, 20.0, 10, null, Effort.GOOD, loggedAt)

    private fun count(table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    @Test fun observeActiveReturnsUnfinishedOnly() = runTest {
        dao.insertSession(session("done", startedAt = 1, finishedAt = 5))
        assertThat(dao.observeActive("u1").first()).isNull()
        dao.insertSession(session("live", startedAt = 10))
        assertThat(dao.observeActive("u1").first()?.session?.id).isEqualTo("live")
        assertThat(dao.getActive("u1")?.id).isEqualTo("live")
    }

    @Test fun recentOrderedByFinishedAtDescAndLimited() = runTest {
        (1..7).forEach { dao.insertSession(session("s$it", startedAt = it.toLong(), finishedAt = it * 10L)) }
        val recent = dao.observeRecent("u1", 5).first()
        assertThat(recent.map { it.session.id }).containsExactly("s7", "s6", "s5", "s4", "s3").inOrder()
    }

    @Test fun finishedObservedByStartedAtAscendingForOneUser() = runTest {
        dao.insertSession(session("late", startedAt = 30, finishedAt = 31))
        dao.insertSession(session("early", startedAt = 10, finishedAt = 99))
        dao.insertSession(session("live", startedAt = 20))
        dao.insertSession(session("other", uid = "u2", startedAt = 5, finishedAt = 6))
        dao.insertSet(set("a", "early"))
        val finished = dao.observeFinished("u1").first()
        assertThat(finished.map { it.session.id }).containsExactly("early", "late").inOrder()
        assertThat(finished.first().sets).hasSize(1)
    }

    @Test fun deletingSessionCascades() = runTest {
        dao.insertSession(session("s1"))
        dao.upsertExercises(listOf(SessionExerciseEntity("s1", 0, 0, "squat", false)))
        dao.insertSet(set("a", "s1"))
        dao.deleteSession("s1")
        assertThat(dao.get("s1")).isNull()
        assertThat(count("session_exercise")).isEqualTo(0)
        assertThat(count("workout_set")).isEqualTo(0)
    }

    @Test fun markSyncedRequiresSameUpdatedAt() = runTest {
        dao.insertSession(session("s1", finishedAt = 5, updatedAt = 7))
        dao.markSynced("s1", 6)
        assertThat(dao.get("s1")?.session?.syncState).isEqualTo(SyncState.PENDING)
        dao.markSynced("s1", 7)
        assertThat(dao.get("s1")?.session?.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(dao.pendingFinished("u1")).isEmpty()
    }

    @Test fun unsentCountCountsActiveAndPendingFinished() = runTest {
        dao.insertSession(session("live", startedAt = 1, syncState = SyncState.SYNCED))
        dao.insertSession(session("pending", finishedAt = 5))
        dao.insertSession(session("sent", finishedAt = 6, syncState = SyncState.SYNCED))
        dao.insertSession(session("other", uid = "u2", finishedAt = 7))
        assertThat(dao.unsentCount("u1")).isEqualTo(2)
        assertThat(dao.countFor("u1")).isEqualTo(3)
    }

    @Test fun mapperRoundTrip() = runTest {
        val domain = WorkoutSession(
            id = "s1", uid = "u1", planDayId = "d1", startedAt = 1, finishedAt = 9, updatedAt = 9,
            exercises = listOf(
                SessionExercise(slot = 1, sortOrder = 0, exerciseId = "press", stopped = true, targetSets = 3, targetReps = "8-12", restSec = 90),
                SessionExercise(slot = 0, sortOrder = 1, exerciseId = "squat", stopped = false),
            ),
            sets = listOf(
                LoggedSet("a", "s1", "press", 1, 1, 30.0, 10, null, Effort.EASY, 3),
                LoggedSet("b", "s1", "squat", 0, 1, null, null, 45, Effort.HARD, 4),
            ),
        )
        val (s, ex, sets) = domain.toEntities(SyncState.PENDING)
        dao.insertSession(s)
        dao.upsertExercises(ex)
        sets.forEach { dao.insertSet(it) }
        assertThat(dao.get("s1")!!.toDomain()).isEqualTo(domain)
    }

    @Test fun painExerciseIdsSinceIsDistinctFinishedAndRecent() = runTest {
        dao.insertSession(session("in", startedAt = 100, finishedAt = 110))
        dao.insertSession(session("before", startedAt = 99, finishedAt = 110))
        dao.insertSession(session("live", startedAt = 200))
        dao.insertSession(session("other", uid = "u2", startedAt = 100, finishedAt = 110))
        fun pain(id: String, s: String, ex: String, e: Effort = Effort.PAIN) =
            WorkoutSetEntity(id, s, ex, 0, 1, 20.0, 10, null, e, 1)
        dao.insertSet(pain("1", "in", "squat"))
        dao.insertSet(pain("2", "in", "squat"))
        dao.insertSet(pain("3", "in", "press", Effort.HARD))
        dao.insertSet(pain("4", "before", "row"))
        dao.insertSet(pain("5", "live", "curl"))
        dao.insertSet(pain("6", "other", "lunge"))
        assertThat(dao.painExerciseIdsSince("u1", 100)).containsExactly("squat")
    }

    @Test fun firstFinishedAtIsEarliestFinishedOfUser() = runTest {
        assertThat(dao.firstFinishedAt("u1")).isNull()
        dao.insertSession(session("live", startedAt = 1))
        dao.insertSession(session("b", finishedAt = 50))
        dao.insertSession(session("a", finishedAt = 20))
        dao.insertSession(session("o", uid = "u2", finishedAt = 5))
        assertThat(dao.firstFinishedAt("u1")).isEqualTo(20L)
    }
}
