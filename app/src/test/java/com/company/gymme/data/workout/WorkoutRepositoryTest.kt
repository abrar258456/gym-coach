package com.company.gymme.data.workout

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.plan.toDomain
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.samplePlan
import com.company.gymme.testing.seed
import com.company.gymme.plan.model.RepsTokens
import com.company.gymme.profile.model.Place
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.SetInput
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
class WorkoutRepositoryTest {
    private lateinit var db: GymDatabase
    private lateinit var workManager: WorkManager
    private lateinit var remote: FakeSessionRemote
    private lateinit var repo: WorkoutRepository
    private var now = 1000L
    private var idCounter = 0
    private val clock = Clock { now }
    private val ids = IdGenerator { "x${++idCounter}" }
    private val input = SetInput(20.0, 10, null)

    private fun newRepo() = WorkoutRepository(
        db.workoutDao(), db, remote, SyncScheduler(workManager), clock, ids,
    )

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java)
            .allowMainThreadQueries().build()
        remote = FakeSessionRemote()
        repo = newRepo()
    }

    @After fun tearDown() {
        db.close()
    }

    private suspend fun session(id: String) = repo.observeSession(id).first()!!

    private fun syncWork() = workManager.getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK).get()

    @Test fun startSessionCreatesOrderedExercises() = runTest {
        val id = repo.startSession("u1", "day1", listOf("a", "b", "c"))
        val s = session(id)
        assertThat(s.exercises.map { it.exerciseId }).containsExactly("a", "b", "c").inOrder()
        assertThat(s.exercises.map { it.slot }).containsExactly(0, 1, 2).inOrder()
        assertThat(s.exercises.map { it.sortOrder }).containsExactly(0, 1, 2).inOrder()
        assertThat(s.startedAt).isEqualTo(1000L)
        assertThat(s.updatedAt).isEqualTo(1000L)
        assertThat(s.planDayId).isEqualTo("day1")
        assertThat(db.workoutDao().getActive("u1")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun startSessionReturnsExistingActive() = runTest {
        val first = repo.startSession("u1", null, listOf("a"))
        val second = repo.startSession("u1", "d", listOf("b"))
        assertThat(second).isEqualTo(first)
        assertThat(session(first).exercises).hasSize(1)
    }

    @Test fun startPlannedSessionOrdersWarmupFirstWithTargets() = runTest {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        val plan = samplePlan().let { p ->
            p.copy(days = p.days.map { it.copy(warmup = listOf("bike_5min", "cat_cow", "dead_bug")) })
        }
        val id = repo.startPlannedSession("u1", plan, 1)
        val s = session(id)
        assertThat(s.planDayId).isEqualTo("p1#1")
        assertThat(s.exercises).containsExactly(
            SessionExercise(0, 0, "bike_5min", false, 1, "5min", null),
            SessionExercise(1, 1, "cat_cow", false, 1, "10", null),
            SessionExercise(2, 2, "dead_bug", false, 1, "10/side", null),
            SessionExercise(3, 3, "glute_bridge", false, 3, "8-12", 90),
        ).inOrder()
        // A session in progress is returned unchanged.
        assertThat(repo.startPlannedSession("u1", plan, 0)).isEqualTo(id)
        assertThat(session(id).exercises).hasSize(4)
    }

    @Test fun activeSessionSurvivesNewRepositoryInstance() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        val active = newRepo().observeActive("u1").first()!!
        assertThat(active.id).isEqualTo(id)
        assertThat(active.sets).hasSize(1)
    }

    @Test fun addExerciseAppends() = runTest {
        val id = repo.startSession("u1", null, listOf("a", "b"))
        now = 2000L
        val slot = repo.addExercise(id, "z")
        assertThat(slot).isEqualTo(2)
        val s = session(id)
        assertThat(s.exercises.map { it.exerciseId }).containsExactly("a", "b", "z").inOrder()
        assertThat(s.updatedAt).isEqualTo(2000L)
    }

    @Test fun insertAfterShiftsLaterExercises() = runTest {
        val id = repo.startSession("u1", null, listOf("A", "B", "C"))
        repo.logSet(id, 1, input, Effort.GOOD)
        val slot = repo.insertAfter(id, 0, "X")
        assertThat(slot).isEqualTo(3)
        val s = session(id)
        assertThat(s.exercises.map { it.exerciseId }).containsExactly("A", "X", "B", "C").inOrder()
        assertThat(s.exercises.map { it.sortOrder }).containsExactly(0, 1, 2, 3).inOrder()
        assertThat(s.exercises.first { it.exerciseId == "B" }.slot).isEqualTo(1)
        assertThat(s.sets.single().slot).isEqualTo(1)
    }

    @Test fun logSetNumbersPerSlot() = runTest {
        val id = repo.startSession("u1", null, listOf("a", "b"))
        val s1 = repo.logSet(id, 0, input, Effort.GOOD)
        val s2 = repo.logSet(id, 0, input, Effort.EASY)
        val s3 = repo.logSet(id, 1, input, Effort.GOOD)
        assertThat(listOf(s1.setNumber, s2.setNumber, s3.setNumber)).containsExactly(1, 2, 1).inOrder()
        assertThat(s3.exerciseId).isEqualTo("b")
        assertThat(session(id).sets).hasSize(3)
    }

    @Test fun painStopsExerciseAndBlocksMoreSets() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.PAIN)
        assertThat(session(id).exercises.single().stopped).isTrue()
        val result = runCatching { repo.logSet(id, 0, input, Effort.GOOD) }
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(session(id).sets).hasSize(1)
    }

    @Test fun undoPainSetUnstopsExercise() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.PAIN)
        repo.undoLastSet(id, 0)
        val s = session(id)
        assertThat(s.exercises.single().stopped).isFalse()
        assertThat(s.sets).isEmpty()
    }

    @Test fun undoOnlyRemovesLastSetOfSlot() = runTest {
        val id = repo.startSession("u1", null, listOf("a", "b"))
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.logSet(id, 1, input, Effort.GOOD)
        repo.undoLastSet(id, 0)
        val s = session(id)
        assertThat(s.sets.count { it.slot == 0 }).isEqualTo(1)
        assertThat(s.sets.count { it.slot == 1 }).isEqualTo(1)
        assertThat(s.sets.first { it.slot == 0 }.setNumber).isEqualTo(1)
    }

    @Test fun finishWithoutSetsReturnsFalse() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        assertThat(repo.finish(id)).isFalse()
        assertThat(session(id).finishedAt).isNull()
        assertThat(syncWork()).isEmpty()
    }

    @Test fun finishSetsPendingAndSchedulesSync() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        now = 5000L
        assertThat(repo.finish(id)).isTrue()
        val s = session(id)
        assertThat(s.finishedAt).isEqualTo(5000L)
        assertThat(s.updatedAt).isEqualTo(5000L)
        assertThat(db.workoutDao().get(id)!!.session.syncState).isEqualTo(SyncState.PENDING)
        assertThat(syncWork()).hasSize(1)
    }

    @Test fun finishedSessionRejectsLogAndUndoAndDiscard() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.finish(id)
        val before = session(id)
        now = 9000L
        val result = runCatching { repo.logSet(id, 0, input, Effort.GOOD) }
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        repo.undoLastSet(id, 0)
        repo.discard(id)
        assertThat(session(id)).isEqualTo(before)
    }

    @Test fun discardRemovesInProgressSession() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.discard(id)
        assertThat(repo.observeSession(id).first()).isNull()
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(0)
    }

    @Test fun hasUnsentTrueForActiveOrPending() = runTest {
        assertThat(repo.hasUnsent("u1")).isFalse()
        val id = repo.startSession("u1", null, listOf("a"))
        assertThat(repo.hasUnsent("u1")).isTrue()
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.finish(id)
        assertThat(repo.hasUnsent("u1")).isTrue()
        db.workoutDao().markSynced(id, session(id).updatedAt)
        assertThat(repo.hasUnsent("u1")).isFalse()
    }

    private val remoteSession = WorkoutSession(
        id = "r1", uid = "u1", planDayId = null, startedAt = 1, finishedAt = 2, updatedAt = 2,
        exercises = listOf(SessionExercise(0, 0, "a", false)),
        sets = listOf(LoggedSet("rs1", "r1", "a", 0, 1, 5.0, 10, null, Effort.GOOD, 1)),
    )

    private suspend fun hasPullMarker(uid: String) =
        db.workoutDao().hasMarker(WorkoutRepository.pullMarkerKey(uid))

    @Test fun pullOnceStoresSynced() = runTest {
        remote.fetchResult = listOf(remoteSession)
        repo.pullOnce("u1")
        assertThat(session("r1")).isEqualTo(remoteSession)
        assertThat(db.workoutDao().get("r1")!!.session.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(hasPullMarker("u1")).isTrue()
    }

    @Test fun pullSkipsSessionsWithAQueuedDelete() = runTest {
        db.workoutDao().queueDelete(SessionDeleteEntity("r1", "u1"))
        remote.fetchResult = listOf(remoteSession, remoteSession.copy(id = "r2"))
        repo.pullOnce("u1")
        assertThat(db.workoutDao().get("r1")).isNull()
        assertThat(db.workoutDao().get("r2")).isNotNull()
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(1)
        assertThat(hasPullMarker("u1")).isTrue()
    }

    @Test fun pullHappensOnlyOnceAfterSuccess() = runTest {
        remote.fetchResult = listOf(remoteSession)
        repo.pullOnce("u1")
        remote.fetchResult = listOf(remoteSession, remoteSession.copy(id = "r2", sets = emptyList(), exercises = emptyList()))
        repo.pullOnce("u1")
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(1)
        assertThat(remote.fetchCalls).isEqualTo(1)
    }

    @Test fun pullRunsUntilSuccessEvenIfUserStartedWorkout() = runTest {
        val local = repo.startSession("u1", null, listOf("a"))
        repo.logSet(local, 0, input, Effort.GOOD)
        remote.fetchError = java.io.IOException("offline")
        runCatching { repo.pullOnce("u1") }
        assertThat(hasPullMarker("u1")).isFalse()

        remote.fetchError = null
        remote.fetchResult = listOf(remoteSession)
        val before = session(local)
        repo.pullOnce("u1")
        assertThat(session("r1")).isEqualTo(remoteSession)
        assertThat(session(local)).isEqualTo(before)
        assertThat(hasPullMarker("u1")).isTrue()
    }

    @Test fun pullNeverOverwritesLocalRows() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.finish(id)
        val before = session(id)
        // A remote copy with the same ids but other values: the local rows win.
        remote.fetchResult = listOf(
            before.copy(
                updatedAt = 1, exercises = before.exercises.map { it.copy(exerciseId = "b") },
                sets = before.sets.map { it.copy(weightKg = 99.0) },
            ),
        )
        repo.pullOnce("u1")
        assertThat(session(id)).isEqualTo(before)
        assertThat(db.workoutDao().get(id)!!.session.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun clearLocalResetsMarker() = runTest {
        remote.fetchResult = listOf(remoteSession)
        repo.pullOnce("u1")
        db.exerciseDao().upsertMeta(com.company.gymme.data.exercise.LibraryMetaEntity(version = 3))
        repo.clearLocal()
        assertThat(hasPullMarker("u1")).isFalse()
        // The exercise library version is a library_meta row too and must survive.
        assertThat(db.exerciseDao().version()).isEqualTo(3)
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(2)
        assertThat(session("r1")).isEqualTo(remoteSession)
    }

    @Test fun clearLocalRemovesAll() = runTest {
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.clearLocal()
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(0)
        assertThat(repo.observeActive("u1").first()).isNull()
    }

    @Test fun replaceExerciseKeepsTheSlotAndAdaptsTheReps() = runTest {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        db.seed(
            WorkoutSession(
                id = "s", uid = "u1", planDayId = "p#0", startedAt = 1000, finishedAt = null, updatedAt = 1000,
                exercises = listOf(
                    SessionExercise(0, 0, "cat_cow", false, 1, "10", null),
                    SessionExercise(1, 1, "goblet_squat", false, 3, "8-12", 90),
                    SessionExercise(2, 2, "dead_bug", false, 3, "10-12/side", 45),
                ),
                sets = emptyList(),
            ),
        )
        assertThat(repo.replaceExercise("s", 1, "reverse_lunge")).isTrue()
        assertThat(session("s").exercises[1]).isEqualTo(SessionExercise(1, 1, "reverse_lunge", false, 3, "10-12/side", 90))
        assertThat(session("s").exercises).hasSize(3)
        // Neither a warm-up move nor an exercise with a set.
        assertThat(repo.replaceExercise("s", 0, "glute_bridge")).isFalse()
        repo.logSet("s", 2, input, Effort.GOOD)
        assertThat(repo.replaceExercise("s", 2, "plank")).isFalse()
        assertThat(session("s").exercises.map { it.exerciseId }).containsExactly("cat_cow", "reverse_lunge", "dead_bug").inOrder()
    }

    @Test fun insertAfterInheritsTheTarget() = runTest {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        db.seed(
            WorkoutSession(
                id = "s", uid = "u1", planDayId = "p#0", startedAt = 1000, finishedAt = null, updatedAt = 1000,
                exercises = listOf(
                    SessionExercise(0, 0, "cat_cow", false, 1, "10", null),
                    SessionExercise(1, 1, "goblet_squat", false, 3, "8-12", 90),
                    SessionExercise(2, 2, "dead_bug", false, 3, "10-12/side", 45),
                    SessionExercise(3, 3, "glute_bridge", false),
                ),
                sets = emptyList(),
            ),
        )
        fun target(slot: Int, s: WorkoutSession) = s.exercises.first { it.slot == slot }.let {
            Triple(it.targetSets, it.targetReps, it.restSec)
        }
        // The same measure keeps the target, warm-up entries included.
        var slot = repo.insertAfter("s", 1, "bodyweight_squat")
        assertThat(target(slot, session("s"))).isEqualTo(Triple(3, "8-12", 90))
        slot = repo.insertAfter("s", 0, "glute_bridge")
        assertThat(target(slot, session("s"))).isEqualTo(Triple(1, "10", null))
        // Another measure takes its default reps with the same sets and rest.
        val defaults = mapOf(
            "reverse_lunge" to "10-12/side", "plank" to "20-30s", "side_plank" to "20-30s/side",
        )
        defaults.forEach { (id, reps) ->
            slot = repo.insertAfter("s", 1, id)
            assertThat(target(slot, session("s"))).isEqualTo(Triple(3, reps, 90))
        }
        slot = repo.insertAfter("s", 2, "clamshell")
        assertThat(target(slot, session("s"))).isEqualTo(Triple(3, "10-12/side", 45))
        slot = repo.insertAfter("s", 2, "glute_bridge")
        assertThat(target(slot, session("s"))).isEqualTo(Triple(3, "8-12", 45))
        // No target to inherit.
        slot = repo.insertAfter("s", 3, "bird_dog")
        assertThat(target(slot, session("s"))).isEqualTo(Triple(null, null, null))
    }

    private suspend fun past(
        id: String,
        finishedAt: Long?,
        uid: String = "u1",
        rows: List<SessionExerciseEntity> = listOf(SessionExerciseEntity(id, 0, 0, "squat", false, 3, "8-12", 90)),
        sets: List<WorkoutSetEntity>? = null,
    ) {
        val dao = db.workoutDao()
        dao.insertSession(WorkoutSessionEntity(id, uid, null, 1, finishedAt, 1, SyncState.SYNCED))
        dao.upsertExercises(rows)
        // Unless given, one set in the first row's slot: sessions without a logged set do not count.
        val logged = sets ?: listOf(wset("${id}_set", id, rows.first().slot, 1, 1))
        logged.forEach { dao.insertSet(it) }
    }

    private fun wset(id: String, session: String, slot: Int, n: Int, at: Long, kg: Double = 20.0) =
        WorkoutSetEntity(id, session, "squat", slot, n, kg, 10, null, Effort.GOOD, at)

    @Test fun historyIsNewestFirstMaxTwoAndSkipsIgnoredSessions() = runTest {
        past("old", 10)
        past("mid", 20)
        past("new", 30)
        past("live", null)
        past("other", 40, uid = "u2")
        past("excluded", 50)
        past("else", 60, rows = listOf(SessionExerciseEntity("else", 0, 0, "lunge", false)), sets = emptyList())
        assertThat(repo.progressionHistory("u1", "squat", "excluded", false)).hasSize(2)
        // "probe" is the newest and has a distinct target, so order is checkable.
        past("probe", 31, rows = listOf(SessionExerciseEntity("probe", 0, 0, "squat", false, 4, "10", 90)))
        val h = repo.progressionHistory("u1", "squat", "excluded", false)
        assertThat(h.map { it.targetSets }).containsExactly(4, 3).inOrder()
    }

    @Test fun historyCarriesSetsInOrderAndTargets() = runTest {
        past(
            "a", 10,
            rows = listOf(SessionExerciseEntity("a", 0, 0, "squat", false, 2, "30s", 90)),
            sets = listOf(wset("s2", "a", 0, 2, 5, 25.0), wset("s1", "a", 0, 1, 9, 20.0)),
        )
        val h = repo.progressionHistory("u1", "squat", "none", false).single()
        assertThat(h.sets.map { it.weightKg }).containsExactly(20.0, 25.0).inOrder()
        assertThat(h.targetSets).isEqualTo(2)
        assertThat(h.targetReps).isEqualTo(RepsTokens.parse("30s"))
    }

    @Test fun historyUsesFirstSlotBySortOrderOnly() = runTest {
        past(
            "a", 10,
            rows = listOf(
                SessionExerciseEntity("a", 0, 5, "squat", false, 3, "8-12", 90),
                SessionExerciseEntity("a", 1, 2, "squat", false, 4, "10", 90),
            ),
            sets = listOf(wset("x", "a", 0, 1, 1, 20.0), wset("y", "a", 1, 1, 2, 30.0)),
        )
        val h = repo.progressionHistory("u1", "squat", "none", false).single()
        assertThat(h.sets.map { it.weightKg }).containsExactly(30.0)
        assertThat(h.targetSets).isEqualTo(4)
    }

    @Test fun historyWithoutTargetHasNulls() = runTest {
        past("a", 10, rows = listOf(SessionExerciseEntity("a", 0, 0, "squat", false)))
        val h = repo.progressionHistory("u1", "squat", "none", false).single()
        assertThat(h.targetSets).isNull()
        assertThat(h.targetReps).isNull()
    }

    @Test fun historySkipsSessionsWithoutLoggedSetsOfTheExercise() = runTest {
        past("empty", 50, sets = emptyList())
        past("real", 10)
        val h = repo.progressionHistory("u1", "squat", "none", false)
        assertThat(h).hasSize(1)
        assertThat(h.single().sets).isNotEmpty()
    }

    @Test fun historyUsesFirstSlotThatHasSets() = runTest {
        past(
            "a", 10,
            rows = listOf(
                SessionExerciseEntity("a", 0, 0, "squat", false, 3, "8-12", 90),
                SessionExerciseEntity("a", 1, 1, "squat", false, 4, "10", 90),
            ),
            sets = listOf(wset("y", "a", 1, 1, 2, 30.0)),
        )
        val h = repo.progressionHistory("u1", "squat", "none", false).single()
        assertThat(h.sets.map { it.weightKg }).containsExactly(30.0)
        assertThat(h.targetSets).isEqualTo(4)
    }

    @Test fun historyTieBreaksOnStartThenId() = runTest {
        val dao = db.workoutDao()
        listOf(Triple("b", 5L, 100L), Triple("a", 5L, 100L), Triple("c", 5L, 200L)).forEach { (id, started, fin) ->
            dao.insertSession(WorkoutSessionEntity(id, "u1", null, started, fin, 1, SyncState.SYNCED))
            dao.upsertExercises(listOf(SessionExerciseEntity(id, 0, 0, "squat", false, null, null)))
            dao.insertSet(wset("${id}_s", id, 0, 1, 1))
        }
        val sets = repo.progressionHistory("u1", "squat", "none", false).map { it.sets.single().sessionId }
        assertThat(sets).containsExactly("c", "a").inOrder()
    }

    @Test fun historyPicksTheSameKindOfSlotAsTheOpenedOne() = runTest {
        // The same move as a warm-up (no rest, before the first working row) and as a working exercise.
        val rows = { id: String ->
            listOf(
                SessionExerciseEntity(id, 0, 0, "squat", false, 1, "10"),
                SessionExerciseEntity(id, 1, 1, "bench", false, 3, "8-12", 90),
                SessionExerciseEntity(id, 2, 2, "squat", false, 3, "8-12", 90),
            )
        }
        listOf("a" to 10L, "b" to 20L).forEach { (id, at) ->
            past(id, at, rows = rows(id), sets = listOf(wset("${id}w", id, 0, 1, 1, 5.0), wset("${id}k", id, 2, 1, 2, 40.0)))
        }
        assertThat(repo.progressionHistory("u1", "squat", "none", false).map { it.sets.single().weightKg })
            .containsExactly(40.0, 40.0)
        assertThat(repo.progressionHistory("u1", "squat", "none", true).map { it.sets.single().weightKg })
            .containsExactly(5.0, 5.0)
    }

    @Test fun historySkipsSessionsWithoutASlotOfTheSameKind() = runTest {
        val warmupOnly = listOf(
            SessionExerciseEntity("w", 0, 0, "squat", false, 1, "10"),
            SessionExerciseEntity("w", 1, 1, "bench", false, 3, "8-12", 90),
        )
        past("w", 30, rows = warmupOnly)
        past("k1", 20)
        past("k2", 10)
        assertThat(repo.progressionHistory("u1", "squat", "none", false)).hasSize(2)
        assertThat(repo.progressionHistory("u1", "squat", "none", true)).hasSize(1)
    }

    private val day = 86_400_000L

    @Test fun startPastSessionStoresManualSession() = runTest {
        now = 10 * day
        val startedAt = now - 2 * day
        val r = repo.startPastSession("u1", startedAt, 45)
        assertThat(r).isInstanceOf(PastStart.Started::class.java)
        val id = (r as PastStart.Started).id
        val s = session(id)
        assertThat(s.startedAt).isEqualTo(startedAt)
        assertThat(s.manualFinishAt).isEqualTo(startedAt + 45 * 60_000L)
        assertThat(s.planDayId).isNull()
        assertThat(s.manual).isTrue()
        assertThat(s.finishedAt).isNull()
        assertThat(s.exercises).isEmpty()
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo(id)
        assertThat(db.workoutDao().get(id)!!.session.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun pastBusy() = runTest {
        now = 10 * day
        val live = repo.startSession("u1", null, listOf("a"))
        assertThat(repo.startPastSession("u1", now - day, 45)).isEqualTo(PastStart.Busy(live))
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(1)
    }

    @Test fun pastInvalid() = runTest {
        now = 10 * day
        assertThat(repo.startPastSession("u1", now - day, 4)).isEqualTo(PastStart.Invalid)
        assertThat(repo.startPastSession("u1", now - day, 301)).isEqualTo(PastStart.Invalid)
        assertThat(repo.startPastSession("u1", now - 30 * 60_000L, 45)).isEqualTo(PastStart.Invalid)
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(0)
    }

    @Test fun finishPastSessionUsesManualFinish() = runTest {
        now = 10 * day
        val id = (repo.startPastSession("u1", now - 2 * day, 45) as PastStart.Started).id
        val slot = repo.addExercise(id, "a")
        repo.logSet(id, slot, input, Effort.GOOD)
        assertThat(repo.finish(id)).isTrue()
        val s = session(id)
        assertThat(s.finishedAt).isEqualTo(s.manualFinishAt)
        assertThat(db.workoutDao().get(id)!!.session.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun finishLiveSessionStillUsesNow() = runTest {
        now = 10 * day
        val id = repo.startSession("u1", null, listOf("a"))
        repo.logSet(id, 0, input, Effort.GOOD)
        now += 5_000
        repo.finish(id)
        assertThat(session(id).finishedAt).isEqualTo(now)
    }

    @Test fun deleteManualRemovesAndQueues() = runTest {
        now = 10 * day
        val id = (repo.startPastSession("u1", now - 2 * day, 45) as PastStart.Started).id
        val slot = repo.addExercise(id, "a")
        repo.logSet(id, slot, input, Effort.GOOD)
        repo.finish(id)
        assertThat(repo.deleteManual(id)).isTrue()
        assertThat(repo.observeFinished("u1").first().map { it.id }).doesNotContain(id)
        assertThat(db.workoutDao().get(id)).isNull()
        assertThat(db.workoutDao().pendingDeletes("u1")).containsExactly(SessionDeleteEntity(id, "u1"))
    }

    @Test fun deleteManualRefusesOtherSessions() = runTest {
        now = 10 * day
        val live = repo.startSession("u1", null, listOf("a"))
        repo.logSet(live, 0, input, Effort.GOOD)
        repo.finish(live)
        assertThat(repo.deleteManual(live)).isFalse()
        val past = (repo.startPastSession("u1", now - 2 * day, 45) as PastStart.Started).id
        assertThat(repo.deleteManual(past)).isFalse()
        assertThat(repo.deleteManual("unknown")).isFalse()
        assertThat(db.workoutDao().countFor("u1")).isEqualTo(2)
        assertThat(db.workoutDao().pendingDeletes("u1")).isEmpty()
    }

    @Test fun deleteCountsAsUnsent() = runTest {
        db.workoutDao().queueDelete(SessionDeleteEntity("gone", "u1"))
        assertThat(repo.hasUnsent("u1")).isTrue()
        repo.clearLocal()
        assertThat(db.workoutDao().pendingDeletes("u1")).isEmpty()
        assertThat(repo.hasUnsent("u1")).isFalse()
    }

    @Test fun sessionsRecordGymUnlessAPlaceIsGiven() = runTest {
        val free = repo.startSession("u1", null, listOf("a"))
        assertThat(session(free).place).isEqualTo(Place.GYM)
        assertThat(db.workoutDao().get(free)!!.session.place).isEqualTo(Place.GYM)
        repo.discard(free)
        val home = repo.startSession("u1", null, listOf("a"), place = Place.HOME)
        assertThat(session(home).place).isEqualTo(Place.HOME)
        assertThat(db.workoutDao().get(home)!!.session.place).isEqualTo(Place.HOME)
    }

    @Test fun plannedSessionRecordsItsPlace() = runTest {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        val home = com.company.gymme.plan.model.PlanDayVariant(
            listOf("march_in_place_5min"), listOf(com.company.gymme.plan.model.PlanExercise("superman", 2, "10", 30)),
        )
        val id = repo.startPlannedSession("u1", samplePlan(), 0, place = Place.HOME, homeDay = home)
        assertThat(session(id).place).isEqualTo(Place.HOME)
    }

    @Test fun plannedSessionAtHomeNeverFallsBackToTheGymDay() = runTest {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        // No home day given and none stored: the gym day (with its bike) must not become a home session.
        val result = runCatching { repo.startPlannedSession("u1", samplePlan(), 0, place = Place.HOME) }
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(db.workoutDao().getActive("u1")).isNull()
    }

    @Test fun plannedSessionAtHomeFollowsTheHomeDay() = runTest {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        val stored = com.company.gymme.plan.model.PlanDayVariant(
            listOf("march_in_place_5min"), listOf(com.company.gymme.plan.model.PlanExercise("superman", 2, "10", 30)),
        )
        val plan = samplePlan().let { p -> p.copy(days = p.days.map { it.copy(home = stored) }) }
        val home = repo.startPlannedSession("u1", plan, 0, place = Place.HOME)
        assertThat(session(home).exercises.map { it.exerciseId }).containsExactly("march_in_place_5min", "superman").inOrder()
        assertThat(session(home).exercises[1].targetReps).isEqualTo("10")
        repo.discard(home)
        // A day resolved by the caller (for a plan without home variants) wins.
        val given = com.company.gymme.plan.model.PlanDayVariant(
            listOf("march_in_place_5min"), listOf(com.company.gymme.plan.model.PlanExercise("knee_push_up", 3, "8-12", 60)),
        )
        val resolved = repo.startPlannedSession("u1", samplePlan(), 1, place = Place.HOME, homeDay = given)
        assertThat(session(resolved).exercises.map { it.exerciseId }).containsExactly("march_in_place_5min", "knee_push_up").inOrder()
        assertThat(session(resolved).planDayId).isEqualTo("p1#1")
        repo.discard(resolved)
        // At the gym the home day is never used.
        val gym = repo.startPlannedSession("u1", plan, 0, place = Place.GYM)
        assertThat(session(gym).exercises.map { it.exerciseId }).containsExactly("bike_5min", "glute_bridge", "clamshell").inOrder()
    }

    @Test fun pastSessionRecordsGymUnlessAPlaceIsGiven() = runTest {
        now = 10 * day
        val gym = (repo.startPastSession("u1", now - 2 * day, 45) as PastStart.Started).id
        assertThat(session(gym).place).isEqualTo(Place.GYM)
        repo.discard(gym)
        val home = (repo.startPastSession("u1", now - 2 * day, 45, place = Place.HOME) as PastStart.Started).id
        assertThat(session(home).place).isEqualTo(Place.HOME)
    }

    @Test fun moveToEndKeepsTheOtherOrderAndStaysPending() = runTest {
        val id = repo.startSession("u1", null, listOf("a", "b", "c", "d"))
        repo.logSet(id, 2, input, Effort.GOOD)
        now = 3000L
        repo.moveToEnd(id, 1)
        val s = session(id)
        assertThat(s.exercises.map { it.exerciseId }).containsExactly("a", "c", "d", "b").inOrder()
        // The slot keeps its identity, so logged sets stay with their exercise.
        assertThat(s.exercises.last().slot).isEqualTo(1)
        assertThat(s.sets.single().slot).isEqualTo(2)
        assertThat(s.updatedAt).isEqualTo(3000L)
        assertThat(db.workoutDao().get(id)!!.session.syncState).isEqualTo(SyncState.PENDING)
        // Any number of times: the next one goes after it.
        assertThat(repo.moveToEnd(id, 0)).isTrue()
        assertThat(session(id).exercises.map { it.exerciseId }).containsExactly("c", "d", "b", "a").inOrder()
    }

    @Test fun moveToEndRefusesAnExerciseWithASetOrAWarmupMove() = runTest {
        val plan = samplePlan()
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
        val id = repo.startPlannedSession("u1", plan, 0)
        val before = session(id).exercises.map { it.exerciseId }
        // Slot 0 is the warm-up cardio.
        assertThat(repo.moveToEnd(id, 0)).isFalse()
        val working = plan.days[0].warmup.size
        repo.logSet(id, working, input, Effort.GOOD)
        assertThat(repo.moveToEnd(id, working)).isFalse()
        assertThat(session(id).exercises.map { it.exerciseId }).isEqualTo(before)
    }

    @Test fun moveToEndRefusesAFinishedSession() = runTest {
        val id = repo.startSession("u1", null, listOf("a", "b"))
        repo.logSet(id, 0, input, Effort.GOOD)
        repo.finish(id)
        assertThat(runCatching { repo.moveToEnd(id, 0) }.exceptionOrNull())
            .isInstanceOf(IllegalStateException::class.java)
        assertThat(session(id).exercises.map { it.exerciseId }).containsExactly("a", "b").inOrder()
    }

    // Guided weeks: the sample plan starts on Monday 2026-10-26 and lasts 4 weeks.
    private val blockStart: java.time.LocalDate = java.time.LocalDate.of(2026, 10, 26)

    private fun at(date: java.time.LocalDate): Long =
        date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun loadLibrary() = kotlinx.coroutines.runBlocking {
        ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }.ensureLoaded()
    }

    private fun fourSets(plan: com.company.gymme.plan.model.Plan) = plan.copy(
        days = plan.days.map { d -> d.copy(exercises = d.exercises.map { it.copy(sets = 4) }) },
    )

    @Test fun theLearningWeekStartsEveryWorkingExerciseWithTwoSets() = runTest {
        loadLibrary()
        val plan = fourSets(samplePlan())
        db.planDao().upsert(plan.toEntity(SyncState.SYNCED))
        now = at(blockStart.plusDays(2))
        val id = repo.startPlannedSession("u1", plan, 0)
        val s = session(id)
        // Warm-up moves keep their single set; the working exercise has 2 instead of 4.
        assertThat(s.exercises.map { it.targetSets }).containsExactly(1, 1, 2).inOrder()
        assertThat(s.exercises.last().targetReps).isEqualTo("15/side")
        // The stored plan never changes.
        assertThat(db.planDao().get(plan.id)!!.toDomain().days).isEqualTo(plan.days)
        repo.discard(id)
        // Week 2: the plan's sets.
        now = at(blockStart.plusDays(8))
        assertThat(session(repo.startPlannedSession("u1", plan, 0)).exercises.last().targetSets).isEqualTo(4)
    }

    @Test fun theLearningWeekIsOnlyTheUsersFirstBlock() = runTest {
        loadLibrary()
        // An earlier plan started weeks ago: this stage-1 plan repeats the stage, without a learning week.
        db.planDao().upsert(
            samplePlan(id = "old", status = com.company.gymme.plan.model.PlanStatus.ARCHIVED, startDate = blockStart.minusDays(28))
                .toEntity(SyncState.SYNCED),
        )
        val plan = fourSets(samplePlan())
        now = at(blockStart.plusDays(2))
        assertThat(session(repo.startPlannedSession("u1", plan, 0)).exercises.last().targetSets).isEqualTo(4)
    }

    @Test fun theLighterWeekRemovesOneSetAtTheGymAndAtHome() = runTest {
        loadLibrary()
        val plan = fourSets(samplePlan()).copy(stage = 3)
        now = at(blockStart.plusDays(23))
        val gym = repo.startPlannedSession("u1", plan, 0)
        assertThat(session(gym).exercises.map { it.targetSets }).containsExactly(1, 1, 3).inOrder()
        repo.discard(gym)
        val homeDay = com.company.gymme.plan.model.PlanDayVariant(
            listOf("march_in_place_5min"), listOf(com.company.gymme.plan.model.PlanExercise("superman", 1, "10", 30)),
        )
        val home = repo.startPlannedSession("u1", plan, 0, place = Place.HOME, homeDay = homeDay)
        // Never under one set.
        assertThat(session(home).exercises.map { it.targetSets }).containsExactly(1, 1).inOrder()
        repo.discard(home)
        // Stage 2 has no lighter week; after the block ends no dose applies.
        assertThat(session(repo.startPlannedSession("u1", plan.copy(stage = 2), 0)).exercises.last().targetSets).isEqualTo(4)
        db.workoutDao().getActive("u1")?.let { repo.discard(it.id) }
        now = at(blockStart.plusDays(30))
        assertThat(session(repo.startPlannedSession("u1", plan, 0)).exercises.last().targetSets).isEqualTo(4)
    }

    @Test fun freeAndHandAddedSessionsGetNoDose() = runTest {
        db.planDao().upsert(samplePlan().copy(stage = 3).toEntity(SyncState.SYNCED))
        now = at(blockStart.plusDays(23))
        val free = repo.startSession("u1", null, listOf("clamshell"))
        assertThat(repo.isLighterWeek(session(free))).isFalse()
        repo.discard(free)
        val past = (repo.startPastSession("u1", now - 2 * 3_600_000L, 45) as PastStart.Started).id
        assertThat(repo.isLighterWeek(session(past))).isFalse()
    }

    private suspend fun planned(id: String, planDayId: String, date: java.time.LocalDate, kg: Double) {
        val dao = db.workoutDao()
        val startedAt = at(date)
        dao.insertSession(WorkoutSessionEntity(id, "u1", planDayId, startedAt, startedAt + 3_600_000, startedAt, SyncState.SYNCED))
        dao.upsertExercises(listOf(SessionExerciseEntity(id, 0, 0, "squat", false, 3, "8-12", 90)))
        dao.insertSet(wset("${id}_set", id, 0, 1, startedAt, kg))
    }

    @Test fun historyMarksLighterWeekSessionsAndReachesTwoUsualOnes() = runTest {
        db.planDao().upsert(samplePlan().copy(stage = 3).toEntity(SyncState.SYNCED))
        planned("w2", "p1#0", blockStart.plusDays(8), 38.0)
        planned("w3", "p1#0", blockStart.plusDays(15), 40.0)
        planned("w4a", "p1#0", blockStart.plusDays(22), 25.0)
        planned("w4b", "p1#1", blockStart.plusDays(24), 25.0)
        val h = repo.progressionHistory("u1", "squat", "none", false)
        assertThat(h.map { it.lighterWeek }).containsExactly(true, true, false, false).inOrder()
        assertThat(h.map { it.sets.single().weightKg }).containsExactly(25.0, 25.0, 40.0, 38.0).inOrder()
        now = at(blockStart.plusDays(25))
        val live = repo.startPlannedSession("u1", samplePlan().copy(stage = 3), 0)
        assertThat(repo.isLighterWeek(session(live))).isTrue()
    }

    private fun withWalk(plan: com.company.gymme.plan.model.Plan) = plan.copy(
        days = plan.days.map {
            it.copy(finisher = com.company.gymme.plan.model.PlanExercise("incline_treadmill_walk", 1, "15min", 0))
        },
    )

    @Test fun aGymSessionEndsWithTheFinisherWalkAndAHomeSessionHasNone() = runTest {
        loadLibrary()
        val plan = withWalk(samplePlan())
        val gym = session(repo.startPlannedSession("u1", plan, 1))
        // The last row, one timed set of the plan's minutes, with no rest after it.
        assertThat(gym.exercises.last()).isEqualTo(SessionExercise(2, 2, "incline_treadmill_walk", false, 1, "15min", null))
        // It is not a warm-up move.
        assertThat(com.company.gymme.workout.model.WorkoutDefaults.isWarmup(gym.exercises, 2)).isFalse()
        repo.discard(gym.id)
        val homeDay = com.company.gymme.plan.model.PlanDayVariant(
            listOf("march_in_place_5min"), listOf(com.company.gymme.plan.model.PlanExercise("superman", 3, "10", 30)),
        )
        val home = session(repo.startPlannedSession("u1", plan, 1, place = Place.HOME, homeDay = homeDay))
        assertThat(home.exercises.map { it.exerciseId }).containsExactly("march_in_place_5min", "superman").inOrder()
    }

    @Test fun theFinisherWalkKeepsItsDoseInTheLighterWeek() = runTest {
        loadLibrary()
        val plan = withWalk(fourSets(samplePlan())).copy(stage = 3)
        now = at(blockStart.plusDays(23))
        val s = session(repo.startPlannedSession("u1", plan, 0))
        assertThat(s.exercises.last().targetSets).isEqualTo(1)
        assertThat(s.exercises.last().targetReps).isEqualTo("15min")
    }

    @Test fun anExerciseDoneLaterStillComesBeforeTheFinisherWalk() = runTest {
        loadLibrary()
        val plan = withWalk(samplePlan()).let { p ->
            p.copy(days = p.days.map { d -> d.copy(exercises = d.exercises + com.company.gymme.plan.model.PlanExercise("leg_press", 3, "8-12", 90)) })
        }
        val id = repo.startPlannedSession("u1", plan, 0)
        val working = plan.days[0].warmup.size
        assertThat(repo.moveToEnd(id, working)).isTrue()
        assertThat(session(id).exercises.map { it.exerciseId }.takeLast(3))
            .containsExactly("leg_press", "clamshell", "incline_treadmill_walk").inOrder()
    }
    private val fatLoss = com.company.gymme.testing.sampleProfile().copy(
        goals = setOf(com.company.gymme.profile.model.Goal.TONE, com.company.gymme.profile.model.Goal.LOSE_FAT),
    )

    @Test fun thePlannedStartKeepsTheWalkWhileItSuitsTheProfile() = runTest {
        loadLibrary()
        val s = session(repo.startPlannedSession("u1", withWalk(samplePlan()), 1, profile = fatLoss))
        assertThat(s.exercises.last().exerciseId).isEqualTo("incline_treadmill_walk")
    }

    @Test fun thePlannedStartDropsTheWalkAfterKneePain() = runTest {
        loadLibrary()
        val knee = fatLoss.copy(injuries = setOf(com.company.gymme.profile.model.Injury.KNEE_PAIN))
        val s = session(repo.startPlannedSession("u1", withWalk(samplePlan()), 1, profile = knee))
        assertThat(s.exercises.map { it.exerciseId }).doesNotContain("incline_treadmill_walk")
    }

    @Test fun thePlannedStartDropsTheWalkWithoutTheLoseFatGoal() = runTest {
        loadLibrary()
        val tone = fatLoss.copy(goals = setOf(com.company.gymme.profile.model.Goal.TONE))
        val s = session(repo.startPlannedSession("u1", withWalk(samplePlan()), 1, profile = tone))
        assertThat(s.exercises.map { it.exerciseId }).doesNotContain("incline_treadmill_walk")
    }

    @Test fun aHandAddedExerciseComesBeforeTheFinisherWalk() = runTest {
        loadLibrary()
        val id = repo.startPlannedSession("u1", withWalk(samplePlan()), 0)
        val slot = repo.addExercise(id, "leg_press")
        val s = session(id)
        assertThat(s.exercises.map { it.exerciseId }.takeLast(2)).containsExactly("leg_press", "incline_treadmill_walk").inOrder()
        assertThat(s.exercises.first { it.exerciseId == "leg_press" }.slot).isEqualTo(slot)
    }
}
