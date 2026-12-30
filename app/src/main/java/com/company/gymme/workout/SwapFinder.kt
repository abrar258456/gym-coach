package com.company.gymme.workout

import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.profile.model.Place
import com.company.gymme.workout.model.SwapCandidates
import java.text.Collator
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Alternatives for an exercise of a session: stopped for pain, or its machine is busy. */
class SwapFinder @Inject constructor(
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository,
    private val profiles: ProfileRepository,
    private val machines: GymMachineRepository,
) {
    /**
     * Only what the session's place offers (at the gym the confirmed machines, at home no machine at all) and its
     * equipment allows ([SwapCandidates]). Null when the session or the exercise in [slot] is unknown.
     */
    suspend fun options(sessionId: String, slot: Int, language: String): List<Exercise>? {
        val session = workouts.observeSession(sessionId).first() ?: return null
        val current = session.exercises.firstOrNull { it.slot == slot }?.let { exercises.get(it.exerciseId) } ?: return null
        val profile = profiles.observe(session.uid).first()
        val machineIds = if (session.place == Place.GYM) machines.exerciseIds(session.uid) else emptySet()
        val available = exercises.observeAll().first().filter {
            if (profile != null) {
                PlanRules.suits(it, profile, machineIds, session.place)
            } else {
                PlanRules.isAvailable(it, null, machineIds, session.place)
            }
        }
        return SwapCandidates.pick(
            stopped = current,
            all = available,
            injuries = profile?.injuries.orEmpty(),
            inSession = session.exercises.map { it.exerciseId }.toSet(),
            nameOf = { it.name.forLanguage(language) },
            collator = Collator.getInstance(Locale.forLanguageTag(language)),
        )
    }
}
