package com.company.gymme.exercise.model

import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury

enum class Equipment { MACHINE, CABLE, DUMBBELL, MAT, BODYWEIGHT }

/** Tokens are the enum names; library/tokens.json must list the same values. */
enum class Measure { REPS, REPS_PER_SIDE, DURATION_SEC, DURATION_PER_SIDE_SEC }

enum class Muscle(val token: String, val focusArea: FocusArea) {
    CHEST("chest", FocusArea.CHEST),
    SHOULDERS("shoulders", FocusArea.SHOULDERS),
    UPPER_BACK("upper_back", FocusArea.BACK),
    LATS("lats", FocusArea.BACK),
    LOWER_BACK("lower_back", FocusArea.BACK),
    GLUTES("glutes", FocusArea.GLUTES),
    HIP_ABDUCTORS("hip_abductors", FocusArea.GLUTES),
    HIP_ADDUCTORS("hip_adductors", FocusArea.LEGS),
    QUADS("quads", FocusArea.LEGS),
    HAMSTRINGS("hamstrings", FocusArea.LEGS),
    CALVES("calves", FocusArea.LEGS),
    BICEPS("biceps", FocusArea.ARMS),
    TRICEPS("triceps", FocusArea.ARMS),
    CORE("core", FocusArea.CORE),
}

/** Facilities (gym or home) an exercise needs on top of its equipment type; tokens must match library/tokens.json. */
enum class Requirement(val token: String) { BENCH("bench"), BANDS("bands") }

data class LocalizedText(val en: String, val fr: String, val ar: String) {
    fun forLanguage(lang: String): String = when (lang) {
        "fr" -> fr
        "ar" -> ar
        else -> en
    }
}

data class LocalizedList(val en: List<String>, val fr: List<String>, val ar: List<String>) {
    fun forLanguage(lang: String): List<String> = when (lang) {
        "fr" -> fr
        "ar" -> ar
        else -> en
    }
}

data class Exercise(
    val id: String,
    val equipment: Equipment,
    val primaryMuscles: List<Muscle>,
    val secondaryMuscles: List<Muscle>,
    val measure: Measure,
    val warmupOnly: Boolean,
    val beginnerSafe: Boolean,
    val avoidIf: Set<Injury>,
    val name: LocalizedText,
    val setupSteps: LocalizedList,
    val commonMistakes: LocalizedList,
    val videoIds: Map<String, String>,
    val requires: Set<Requirement> = emptySet(),
    /** The end-of-session walk (DURATION_SEC on a machine): never in a plan slot or a swap list. */
    val finisherOnly: Boolean = false,
)

data class ExerciseLibrary(val libraryVersion: Int, val exercises: List<Exercise>)
