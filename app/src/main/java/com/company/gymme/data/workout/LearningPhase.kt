package com.company.gymme.data.workout

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The learning phase: the first 14 days from the user's first finished session; before that, always learning. */
@Singleton
class LearningPhase @Inject constructor(
    private val workouts: WorkoutDao,
) {
    /** Null when [uid] has no finished session yet. Dates use the device time zone. */
    suspend fun learningPhaseStart(uid: String): LocalDate? =
        sessionDate(workouts.firstFinishedAt(uid), ZoneId.systemDefault())

    companion object {
        const val DAYS = 14L

        /** No finished session yet counts as learning. */
        fun isLearning(start: LocalDate?, today: LocalDate): Boolean = start == null || today < start.plusDays(DAYS)

        fun sessionDate(firstFinishedAt: Long?, zone: ZoneId): LocalDate? =
            firstFinishedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    }
}
