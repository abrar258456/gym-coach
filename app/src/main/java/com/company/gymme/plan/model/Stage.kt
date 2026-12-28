package com.company.gymme.plan.model

/**
 * The phase of a stage: stage 1 learns the movements, stage 2 builds volume, then odd
 * stages train strength and even ones volume.
 */
enum class Phase {
    LEARN,
    BUILD,
    STRENGTH,
    VOLUME,
    ;

    companion object {
        fun of(stage: Int): Phase {
            require(stage >= 1) { "Stage must be at least 1, was $stage" }
            return when {
                stage == 1 -> LEARN
                stage == 2 -> BUILD
                stage % 2 == 1 -> STRENGTH
                else -> VOLUME
            }
        }
    }
}

/** The number of training days a stage aims for; an offer, never forced on the profile. */
object Schedule {
    private const val AGE_CAP = 4

    fun daysFor(archetype: Archetype, stage: Int, age: AgeBand): Int {
        require(stage >= 1) { "Stage must be at least 1, was $stage" }
        val days = when (archetype) {
            Archetype.UPPER_MUSCLE -> when {
                stage == 1 -> 3
                stage <= 3 -> 4
                else -> 5
            }
            Archetype.GLUTES_BACK, Archetype.GENERAL -> if (stage <= 3) 3 else 4
        }
        return if (age == AgeBand.UNDER_50) days else minOf(days, AGE_CAP)
    }
}
