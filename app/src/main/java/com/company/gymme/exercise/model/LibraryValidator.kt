package com.company.gymme.exercise.model

object LibraryValidator {

    private val idRegex = Regex("^[a-z][a-z0-9_]*$")
    private val videoRegex = Regex("^[A-Za-z0-9_-]{11}$")

    /** Returns one message per violation, each naming the exercise id. Empty = valid. */
    fun validate(library: ExerciseLibrary, requireVideos: Boolean): List<String> {
        val errors = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (e in library.exercises) {
            val id = e.id
            if (!seen.add(id)) errors += "$id: duplicate id"
            if (!idRegex.matches(id)) errors += "$id: id must be lower snake_case"

            if (listOf(e.name.en, e.name.fr, e.name.ar).any { it.isBlank() }) errors += "$id: blank name"
            val steps = listOf(e.setupSteps.en, e.setupSteps.fr, e.setupSteps.ar)
            val mistakes = listOf(e.commonMistakes.en, e.commonMistakes.fr, e.commonMistakes.ar)
            if (steps.any { l -> l.any { it.isBlank() } }) errors += "$id: blank setup step"
            if (mistakes.any { l -> l.any { it.isBlank() } }) errors += "$id: blank common mistake"
            if (steps.any { it.size !in 3..5 }) errors += "$id: setupSteps must have 3..5 items"
            if (steps.map { it.size }.distinct().size > 1) errors += "$id: setupSteps count differs across languages"
            if (mistakes.any { it.size !in 2..3 }) errors += "$id: commonMistakes must have 2..3 items"
            if (mistakes.map { it.size }.distinct().size > 1) errors += "$id: commonMistakes count differs across languages"

            if (e.primaryMuscles.isEmpty()) errors += "$id: primaryMuscles is empty"

            val en = e.videoIds["en"]
            if (requireVideos && (en == null || !videoRegex.matches(en))) {
                errors += "$id: missing or malformed English video id"
            }
            e.videoIds.forEach { (lang, v) ->
                if (!videoRegex.matches(v)) errors += "$id: malformed video id for '$lang'"
            }

            if (e.warmupOnly && e.equipment != Equipment.MACHINE && e.equipment != Equipment.BODYWEIGHT) {
                errors += "$id: warmupOnly requires MACHINE or BODYWEIGHT equipment"
            }
            if (e.warmupOnly && e.measure != Measure.DURATION_SEC) errors += "$id: warmupOnly requires DURATION_SEC measure"
            if (e.finisherOnly) {
                if (e.equipment != Equipment.MACHINE) errors += "$id: finisherOnly requires MACHINE equipment"
                if (e.measure != Measure.DURATION_SEC) errors += "$id: finisherOnly requires DURATION_SEC measure"
                if (e.warmupOnly) errors += "$id: finisherOnly and warmupOnly cannot both be set"
            }
            if (!e.beginnerSafe) errors += "$id: not beginner safe"
        }
        return errors
    }
}
