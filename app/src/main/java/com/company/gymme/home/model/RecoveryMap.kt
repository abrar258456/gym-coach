package com.company.gymme.home.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.workout.model.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class MuscleLoad { REST, LOW, MEDIUM, HIGH }

/**
 * How much each muscle worked in the 7 days ending today ([loads], every muscle), and the ones still [recovering].
 * It informs only: no session is ever blocked or changed by it.
 */
data class RecoveryMap(
    val loads: Map<Muscle, MuscleLoad> = Muscle.entries.associateWith { MuscleLoad.REST },
    val recovering: List<Muscle> = emptyList(),
    /** Any muscle worked today or yesterday, even too little to be listed in [recovering]. */
    val workedRecently: Boolean = false,
) {
    /** No working set in the window; there may still be a session with only a warm-up or a painful set. */
    val isEmpty: Boolean get() = loads.values.all { it == MuscleLoad.REST }

    companion object {
        private const val WINDOW_DAYS = 7L
        private const val SECONDARY_SHARE = 0.5
        private const val MEDIUM_FROM = 3.0
        private const val HIGH_FROM = 6.0
        private const val RECOVERING_SETS = 2

        /** Working sets only ([ProgressStats.workingSets]); the more recent the session, the more a set counts. */
        fun of(
            sessions: List<WorkoutSession>,
            library: Map<String, Exercise>,
            today: LocalDate,
            zone: ZoneId,
        ): RecoveryMap {
            val load = HashMap<Muscle, Double>()
            val recent = HashMap<Muscle, Int>()
            for (session in sessions) {
                if (session.finishedAt == null) continue
                val daysAgo = ChronoUnit.DAYS.between(Instant.ofEpochMilli(session.startedAt).atZone(zone).toLocalDate(), today)
                if (daysAgo !in 0 until WINDOW_DAYS) continue
                val freshness = freshness(daysAgo)
                for (set in ProgressStats.workingSets(session, library)) {
                    val exercise = library.getValue(set.exerciseId)
                    for (muscle in exercise.primaryMuscles.toSet()) {
                        load.merge(muscle, freshness, Double::plus)
                        if (daysAgo <= 1) recent.merge(muscle, 1, Int::plus)
                    }
                    for (muscle in exercise.secondaryMuscles.toSet() - exercise.primaryMuscles.toSet()) {
                        load.merge(muscle, freshness * SECONDARY_SHARE, Double::plus)
                    }
                }
            }
            return RecoveryMap(
                loads = Muscle.entries.associateWith { level(load[it] ?: 0.0) },
                recovering = Muscle.entries.filter { (recent[it] ?: 0) >= RECOVERING_SETS },
                workedRecently = recent.isNotEmpty(),
            )
        }

        private fun freshness(daysAgo: Long): Double = when {
            daysAgo <= 1 -> 1.0
            daysAgo <= 3 -> 0.6
            else -> 0.3
        }

        // The sums are made of 0.3 and 0.6 steps: a tiny margin keeps "5 sets at 0.6" at 3.
        private fun level(load: Double): MuscleLoad = when {
            load <= 0.0 -> MuscleLoad.REST
            load >= HIGH_FROM - 1e-6 -> MuscleLoad.HIGH
            load >= MEDIUM_FROM - 1e-6 -> MuscleLoad.MEDIUM
            else -> MuscleLoad.LOW
        }
    }
}
