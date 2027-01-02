package com.company.gymme.data.workout

import androidx.room.withTransaction
import com.company.gymme.data.exercise.LibraryMetaEntity
import com.company.gymme.data.exercise.toDomain
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.plan.planDayId
import com.company.gymme.data.plan.toDomain as planToDomain
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Measure
import com.company.gymme.plan.model.ExpressSession
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.RepsTokens
import com.company.gymme.plan.model.WeekGuide
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.PastSession
import com.company.gymme.workout.model.SetInput
import com.company.gymme.workout.model.WorkoutDefaults
import com.company.gymme.workout.model.WorkoutSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

sealed interface PastStart {
    data class Started(val id: String) : PastStart
    data class Busy(val activeId: String) : PastStart
    data object Invalid : PastStart
}

fun interface IdGenerator {
    fun newId(): String
}

class WorkoutRepository @Inject constructor(
    private val dao: WorkoutDao,
    private val db: GymDatabase,
    private val remote: SessionRemoteDataSource,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
) {
    fun observeActive(uid: String): Flow<WorkoutSession?> = dao.observeActive(uid).map { it?.toDomain() }

    fun observeSession(id: String): Flow<WorkoutSession?> = dao.observe(id).map { it?.toDomain() }

    fun observeRecent(uid: String): Flow<List<WorkoutSession>> =
        dao.observeRecent(uid, WorkoutDefaults.RECENT_LIMIT).map { list -> list.map { it.toDomain() } }

    /** The stored day names of every plan [uid] trained with, by plan id, to name planned sessions in the history. */
    fun observePlanDayNames(uid: String): Flow<Map<String, List<String>>> =
        db.planDao().observeFollowed(uid).map { list -> list.associate { p -> p.id to p.planToDomain().days.map { it.name } } }

    /** Every finished session of [uid], oldest start first, for progress statistics. */
    fun observeFinished(uid: String): Flow<List<WorkoutSession>> =
        dao.observeFinished(uid).map { list -> list.map { it.toDomain() } }

    /** Starts a session at [place], or returns the id of the one already in progress. */
    suspend fun startSession(
        uid: String,
        planDayId: String?,
        exerciseIds: List<String>,
        place: Place = Place.GYM,
    ): String = start(uid, planDayId, exerciseIds.map { Target(it, null, null, null) }, place)

    /**
     * Starts day [dayIndex] of [plan]: its warm-up moves first (one set each; cardio for 5 minutes, activation
     * moves 10 reps or 30 seconds, per side where the move has sides, no rest), then the day's exercises with
     * their targets. The session records [place]. At HOME the day is [homeDay] (the caller's resolved home day,
     * see `PlanRepository.homeDays`) or the stored home variant; at the gym always the gym day. The working
     * exercises get this week's sets ([WeekGuide.forPlan] on today's date; warm-up moves never change); the plan
     * itself never changes. At the gym the day's finisher walk, when it has one, is the last row: its own single
     * timed set, no rest after it, never changed by the week's dose. It is left out when it no longer suits
     * [profile] (LOSE_FAT is no longer a goal, or an injury in its `avoidIf`); without a [profile] the plan's walk
     * is kept. Home sessions have no finisher. An [express] session is the short version of all that
     * ([ExpressSession]), without the walk, and counts as the same plan day. Returns the id of the session already in progress instead, if there
     * is one.
     * @throws IllegalArgumentException at HOME with neither a [homeDay] nor a stored home variant: the gym day
     * may hold machines, so it never becomes a home session.
     */
    suspend fun startPlannedSession(
        uid: String,
        plan: Plan,
        dayIndex: Int,
        place: Place = Place.GYM,
        homeDay: PlanDayVariant? = null,
        profile: Profile? = null,
        express: Boolean = false,
    ): String {
        val gymDay = plan.days[dayIndex]
        val day = when (place) {
            Place.HOME -> requireNotNull(homeDay ?: gymDay.home) { "No home day for day $dayIndex of ${plan.id}" }
            Place.GYM -> PlanDayVariant(gymDay.warmup, gymDay.exercises)
        }
        val warmup = day.warmup.map { id ->
            Target(id, 1, warmupReps(db.exerciseDao().get(id)?.toDomain()), null)
        }
        val firstPlanStart = db.planDao().firstStartEpochDay(uid)?.let(LocalDate::ofEpochDay)
        val guide = WeekGuide.forPlan(plan, today(clock.now()), firstPlanStart)
        val full = guide?.dose?.applyTo(day.exercises) ?: day.exercises
        val exercises = if (express) {
            val library = (day.exercises.map { it.exerciseId } + day.warmup).distinct()
                .mapNotNull { db.exerciseDao().get(it)?.toDomain() }.associateBy { it.id }
            ExpressSession.of(PlanDayVariant(day.warmup, full), library, profile)?.exercises ?: full
        } else {
            full
        }
        val working = exercises.map { Target(it.exerciseId, it.sets, it.reps, it.restSec) }
        val finisher = gymDay.finisher
            ?.takeIf { !express && place == Place.GYM && finisherSuits(it, profile) }
            ?.let { Target(it.exerciseId, it.sets, it.reps, null) }
        return start(uid, planDayId(plan.id, dayIndex), warmup + working + listOfNotNull(finisher), place)
    }

    // The plan's walk is kept unless the profile no longer has the goal or now has to avoid it.
    private suspend fun finisherSuits(finisher: PlanExercise, profile: Profile?): Boolean {
        if (profile == null) return true
        if (Goal.LOSE_FAT !in profile.goals) return false
        val walk = db.exerciseDao().get(finisher.exerciseId)?.toDomain() ?: return false
        return PlanRules.suits(walk, profile, emptySet(), Place.GYM)
    }

    /**
     * Whether [session] is a planned session started in its plan's lighter week: its first sets start lighter
     * and its results do not count as usual weights. Free and hand-added sessions never are.
     */
    suspend fun isLighterWeek(session: WorkoutSession): Boolean = isLighterWeek(session.planDayId, session.startedAt)

    private suspend fun isLighterWeek(planDayId: String?, startedAt: Long): Boolean {
        val planId = planDayId?.substringBeforeLast(PLAN_DAY_SEPARATOR, missingDelimiterValue = "")?.takeIf { it.isNotEmpty() }
            ?: return false
        val plan = db.planDao().get(planId)?.planToDomain() ?: return false
        return WeekGuide.isLighter(plan, today(startedAt))
    }

    private fun today(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()

    private suspend fun start(uid: String, planDayId: String?, targets: List<Target>, place: Place): String =
        db.withTransaction {
            dao.getActive(uid)?.let { return@withTransaction it.id }
            val id = idGenerator.newId()
            val now = clock.now()
            dao.insertSession(WorkoutSessionEntity(id, uid, planDayId, now, null, now, SyncState.PENDING, place = place))
            dao.upsertExercises(
                targets.mapIndexed { i, t ->
                    SessionExerciseEntity(id, i, i, t.exerciseId, false, t.sets, t.reps, t.restSec)
                },
            )
            id
        }

    /**
     * Starts a hand-added session for a workout that already happened: it began at [startedAt] and lasted
     * [durationMin] minutes, and [finish] ends it at that time. [PastStart.Invalid] for a duration outside
     * [WorkoutDefaults.PAST_DURATION_MIN] or an end in the future; [PastStart.Busy] while a session is in progress.
     * The session records [place] (the gym unless given).
     */
    suspend fun startPastSession(
        uid: String,
        startedAt: Long,
        durationMin: Int,
        place: Place = Place.GYM,
    ): PastStart = db.withTransaction {
        val now = clock.now()
        val finishAt = startedAt + durationMin * MS_PER_MINUTE
        if (durationMin !in WorkoutDefaults.PAST_DURATION_MIN || finishAt > now) return@withTransaction PastStart.Invalid
        dao.getActive(uid)?.let { return@withTransaction PastStart.Busy(it.id) }
        val id = idGenerator.newId()
        dao.insertSession(WorkoutSessionEntity(id, uid, null, startedAt, null, now, SyncState.PENDING, finishAt, place))
        PastStart.Started(id)
    }

    /**
     * Adds [exerciseId] at the end of the in-progress session and returns its slot; before a finisher walk that ends
     * it (the walk stays last, as in [moveToEnd]).
     */
    suspend fun addExercise(sessionId: String, exerciseId: String): Int = db.withTransaction {
        val session = inProgress(sessionId)
        val slot = (session.exercises.maxOfOrNull { it.slot } ?: -1) + 1
        val lastEntry = session.exercises.maxByOrNull { it.sortOrder }
        val walk = lastEntry?.takeIf { db.exerciseDao().get(it.exerciseId)?.toDomain()?.finisherOnly == true }
        val sortOrder = if (walk != null) {
            dao.setSortOrder(sessionId, walk.slot, walk.sortOrder + 1)
            walk.sortOrder
        } else {
            (lastEntry?.sortOrder ?: -1) + 1
        }
        dao.upsertExercises(listOf(SessionExerciseEntity(sessionId, slot, sortOrder, exerciseId, false)))
        touch(session)
        slot
    }

    /**
     * Inserts [exerciseId] right after [afterSlot] (a swap) and returns its slot. It inherits the sets and rest
     * of that exercise's target, and its reps when they fit the new exercise's measure, else the default reps
     * for that measure.
     */
    suspend fun insertAfter(sessionId: String, afterSlot: Int, exerciseId: String): Int = db.withTransaction {
        val session = inProgress(sessionId)
        val after = session.exercises.first { it.slot == afterSlot }
        val slot = session.exercises.maxOf { it.slot } + 1
        val reps = after.targetReps?.let { inheritedReps(it, db.exerciseDao().get(exerciseId)?.toDomain()) }
        dao.shiftAfter(sessionId, after.sortOrder)
        dao.upsertExercises(
            listOf(
                SessionExerciseEntity(
                    sessionId, slot, after.sortOrder + 1, exerciseId, false, after.targetSets, reps, after.restSec,
                ),
            ),
        )
        touch(session)
        slot
    }

    /**
     * Puts [exerciseId] in the place of the exercise in [slot] for this session only (its machine is busy), with the
     * same sets and rest, and its reps as in [insertAfter]. Returns false, changing nothing, when the slot already
     * has a set or is a warm-up move.
     */
    suspend fun replaceExercise(sessionId: String, slot: Int, exerciseId: String): Boolean = db.withTransaction {
        val session = inProgress(sessionId)
        val row = session.exercises.first { it.slot == slot }
        if (session.sets.any { it.slot == slot } || WorkoutDefaults.isWarmup(session.toDomain().exercises, slot)) {
            return@withTransaction false
        }
        val reps = row.targetReps?.let { inheritedReps(it, db.exerciseDao().get(exerciseId)?.toDomain()) }
        dao.upsertExercises(listOf(row.copy(exerciseId = exerciseId, targetReps = reps)))
        touch(session)
        true
    }

    /**
     * Moves [slot] after every other exercise of the in-progress session (a machine is busy: do it later), but
     * before a finisher walk that ends it: the walk stays last. The session stays PENDING, and its order is
     * uploaded with it once finished. Returns false, changing nothing, when the slot already has a set or is a
     * warm-up move ([WorkoutDefaults.isWarmup]).
     */
    suspend fun moveToEnd(sessionId: String, slot: Int): Boolean = db.withTransaction {
        val session = inProgress(sessionId)
        val domain = session.toDomain()
        if (domain.sets.any { it.slot == slot } || WorkoutDefaults.isWarmup(domain.exercises, slot)) {
            return@withTransaction false
        }
        val lastEntry = session.exercises.maxBy { it.sortOrder }
        val last = lastEntry.sortOrder
        dao.setSortOrder(sessionId, slot, last + 1)
        val walkLast = lastEntry.slot != slot && db.exerciseDao().get(lastEntry.exerciseId)?.toDomain()?.finisherOnly == true
        if (walkLast) dao.setSortOrder(sessionId, lastEntry.slot, last + 2)
        dao.updateSession(session.session.copy(updatedAt = clock.now(), syncState = SyncState.PENDING))
        true
    }

    suspend fun logSet(sessionId: String, slot: Int, input: SetInput, effort: Effort): LoggedSet =
        db.withTransaction {
            val session = inProgress(sessionId)
            val exercise = session.exercises.first { it.slot == slot }
            check(!exercise.stopped) { "Exercise in slot $slot is stopped" }
            val now = clock.now()
            val set = WorkoutSetEntity(
                id = idGenerator.newId(),
                sessionId = sessionId,
                exerciseId = exercise.exerciseId,
                slot = slot,
                setNumber = session.sets.count { it.slot == slot } + 1,
                weightKg = input.weightKg,
                reps = input.reps,
                durationSec = input.durationSec,
                effort = effort,
                loggedAt = now,
            )
            dao.insertSet(set)
            if (effort == Effort.PAIN) dao.setStopped(sessionId, slot, true)
            dao.updateSession(session.session.copy(updatedAt = now))
            set.toDomain()
        }

    /** Removes the latest set of the slot; a no-op on finished sessions. */
    suspend fun undoLastSet(sessionId: String, slot: Int) = db.withTransaction {
        val session = dao.get(sessionId) ?: return@withTransaction
        if (session.session.finishedAt != null) return@withTransaction
        val last = session.sets.filter { it.slot == slot }.maxByOrNull { it.setNumber } ?: return@withTransaction
        dao.deleteSet(last.id)
        if (last.effort == Effort.PAIN) dao.setStopped(sessionId, slot, false)
        touch(session)
    }

    /** Returns false (and changes nothing) when no set was logged. */
    suspend fun finish(sessionId: String): Boolean {
        val finished = db.withTransaction {
            val session = dao.get(sessionId) ?: return@withTransaction false
            if (session.session.finishedAt != null || session.sets.isEmpty()) return@withTransaction false
            val now = clock.now()
            val finishedAt = session.session.manualFinishAt ?: now
            dao.updateSession(session.session.copy(finishedAt = finishedAt, updatedAt = now, syncState = SyncState.PENDING))
            true
        }
        if (finished) syncScheduler.syncNow()
        return finished
    }

    /** Deletes an in-progress session; finished sessions are never removed. */
    suspend fun discard(sessionId: String) = db.withTransaction {
        val session = dao.get(sessionId) ?: return@withTransaction
        if (session.session.finishedAt == null) dao.deleteSession(sessionId)
    }

    /**
     * Deletes a finished hand-added session and queues the removal of its cloud document. Returns false (and
     * changes nothing) for any other session.
     */
    suspend fun deleteManual(sessionId: String): Boolean {
        val deleted = db.withTransaction {
            val row = dao.get(sessionId)?.session ?: return@withTransaction false
            if (row.finishedAt == null || row.manualFinishAt == null) return@withTransaction false
            dao.deleteSession(sessionId)
            dao.queueDelete(SessionDeleteEntity(sessionId, row.uid))
            true
        }
        if (deleted) syncScheduler.syncNow()
        return deleted
    }

    /**
     * The 2 most recent finished sessions (newest first) of [uid] containing [exerciseId], leaving out
     * [excludeSessionId], plus any lighter-week session newer than the second of them ([PastSession.lighterWeek]:
     * those are not the usual weights). In each, only the first slot (by sortOrder) of the same kind as the one
     * being opened ([warmup]: a warm-up move or a working exercise) that has logged sets counts, with that slot's
     * own target; a session with no such slot is skipped.
     */
    suspend fun progressionHistory(
        uid: String,
        exerciseId: String,
        excludeSessionId: String,
        warmup: Boolean,
    ): List<PastSession> {
        val history = mutableListOf<PastSession>()
        for (id in dao.recentSessionIdsWith(uid, exerciseId, excludeSessionId, HISTORY_CANDIDATES)) {
            val session = dao.get(id)?.toDomain() ?: continue
            val ordered = session.exercises.sortedBy { it.sortOrder }
            val withSets = session.sets.map { it.slot }.toSet()
            val row = ordered.firstOrNull {
                it.exerciseId == exerciseId && it.slot in withSets && WorkoutDefaults.isWarmup(ordered, it.slot) == warmup
            } ?: continue
            history += PastSession(
                sets = dao.setsInSlot(id, row.slot).map { it.toDomain() },
                targetSets = row.targetSets,
                targetReps = row.targetReps?.let(RepsTokens::parse),
                lighterWeek = isLighterWeek(session.planDayId, session.startedAt),
            )
            if (history.count { !it.lighterWeek } == HISTORY_SESSIONS) break
        }
        return history
    }

    suspend fun hasUnsent(uid: String): Boolean = dao.unsentCount(uid) > 0 || dao.pendingDeleteCount(uid) > 0

    /** Whether the history stored in the cloud has been restored on this phone. */
    suspend fun hasPulled(uid: String): Boolean = dao.hasMarker(pullMarkerKey(uid))

    /**
     * First login or reinstall: restores finished sessions from the cloud. Runs until one pull succeeds for [uid]
     * (a per-uid marker is stored with the rows), even if sessions were started locally meanwhile; pulled rows
     * never overwrite local ones.
     */
    suspend fun pullOnce(uid: String) {
        val marker = pullMarkerKey(uid)
        if (dao.hasMarker(marker)) return
        val sessions = remote.fetchAll(uid)
        db.withTransaction {
            // A session deleted on this device whose cloud delete is still queued must not come back.
            val deleting = dao.pendingDeletes(uid).map { it.id }.toSet()
            val entities = sessions.filter { it.id !in deleting }.map { it.toEntities(SyncState.SYNCED) }
            dao.insertSessionsIfAbsent(entities.map { it.first })
            dao.insertExercisesIfAbsent(entities.flatMap { it.second })
            dao.insertSetsIfAbsent(entities.flatMap { it.third })
            dao.setMarker(LibraryMetaEntity(key = marker, version = 1))
        }
    }

    /** Removes all sessions and pull markers, so the next sign-in pulls again. */
    suspend fun clearLocal() = db.withTransaction {
        dao.deleteAll()
        dao.deleteAllDeletes()
        dao.deletePullMarkers()
    }

    private suspend fun inProgress(sessionId: String): SessionWithDetails {
        val session = dao.get(sessionId) ?: error("Unknown session $sessionId")
        check(session.session.finishedAt == null) { "Session $sessionId is finished" }
        return session
    }

    private suspend fun touch(session: SessionWithDetails) =
        dao.updateSession(session.session.copy(updatedAt = clock.now()))

    private data class Target(val exerciseId: String, val sets: Int?, val reps: String?, val restSec: Int?)

    companion object {
        private const val MS_PER_MINUTE = 60_000L
        private const val HISTORY_SESSIONS = 2
        private const val HISTORY_CANDIDATES = 20
        private const val PLAN_DAY_SEPARATOR = '#'

        fun pullMarkerKey(uid: String) = "sessions_pulled:$uid"

        // The stopped exercise's reps when they fit [e], else the default for its measure; none for an unknown move.
        private fun inheritedReps(reps: String, e: Exercise?): String? {
            if (e == null) return null
            val fits = RepsTokens.parse(reps)?.let { RepsTokens.fits(it, e.measure, e.warmupOnly, e.finisherOnly) } == true
            return if (fits) {
                reps
            } else {
                when (e.measure) {
                    Measure.REPS -> "8-12"
                    Measure.REPS_PER_SIDE -> "10-12/side"
                    Measure.DURATION_SEC -> "20-30s"
                    Measure.DURATION_PER_SIDE_SEC -> "20-30s/side"
                }
            }
        }

        // A move missing from the library (never in a validated plan) gets the plain reps target.
        private fun warmupReps(e: Exercise?): String = when {
            e == null -> "10"
            e.warmupOnly -> "5min"
            else -> when (e.measure) {
                Measure.REPS -> "10"
                Measure.REPS_PER_SIDE -> "10/side"
                Measure.DURATION_SEC -> "30s"
                Measure.DURATION_PER_SIDE_SEC -> "30s/side"
            }
        }
    }
}
