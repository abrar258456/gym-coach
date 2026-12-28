package com.company.gymme.exercise.model

import com.company.gymme.profile.model.Injury
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object ExerciseLibraryJson {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** JSON avoidIf token for every [Injury]; library/tokens.json must list the same tokens. */
    internal val injuryTokens: Map<String, Injury> = mapOf(
        "lower_back_pain" to Injury.LOWER_BACK_PAIN,
        "knee_pain" to Injury.KNEE_PAIN,
        "shoulder_pain" to Injury.SHOULDER_PAIN,
        "wrist_pain" to Injury.WRIST_PAIN,
        "neck_pain" to Injury.NECK_PAIN,
    )
    private val tokenByInjury: Map<Injury, String> = injuryTokens.entries.associate { it.value to it.key }
    private val requirementByToken: Map<String, Requirement> = Requirement.entries.associateBy { it.token }
    private val muscleByToken: Map<String, Muscle> = Muscle.entries.associateBy { it.token }

    @Serializable
    private class TextDto(val en: String, val fr: String, val ar: String)

    @Serializable
    private class ListDto(val en: List<String>, val fr: List<String>, val ar: List<String>)

    @Serializable
    private class ExerciseDto(
        val id: String,
        val equipment: String,
        val primaryMuscles: List<String>,
        val secondaryMuscles: List<String> = emptyList(),
        val measure: String,
        val warmupOnly: Boolean = false,
        val finisherOnly: Boolean = false,
        val beginnerSafe: Boolean = true,
        val avoidIf: List<String> = emptyList(),
        val requires: List<String> = emptyList(),
        val avoidReason: String? = null,
        val name: TextDto,
        val setupSteps: ListDto,
        val commonMistakes: ListDto,
        val videoIds: Map<String, String> = emptyMap(),
    )

    @Serializable
    private class LibraryDto(val libraryVersion: Int, val exercises: List<ExerciseDto>)

    fun parse(json: String): ExerciseLibrary {
        val dto = this.json.decodeFromString<LibraryDto>(json)
        return ExerciseLibrary(dto.libraryVersion, dto.exercises.map { it.toDomain() })
    }

    fun encode(exercise: Exercise): String = json.encodeToString(exercise.toDto())

    fun decodeExercise(json: String): Exercise = this.json.decodeFromString<ExerciseDto>(json).toDomain()

    private fun ExerciseDto.toDomain(): Exercise {
        fun <T> token(kind: String, value: String, found: T?): T =
            found ?: throw IllegalArgumentException("Unknown $kind '$value' in exercise '$id'")
        return Exercise(
            id = id,
            equipment = token("equipment", equipment, Equipment.entries.firstOrNull { it.name == equipment }),
            primaryMuscles = primaryMuscles.map { token("muscle", it, muscleByToken[it]) },
            secondaryMuscles = secondaryMuscles.map { token("muscle", it, muscleByToken[it]) },
            measure = token("measure", measure, Measure.entries.firstOrNull { it.name == measure }),
            warmupOnly = warmupOnly,
            beginnerSafe = beginnerSafe,
            avoidIf = avoidIf.map { token("injury", it, injuryTokens[it]) }.toSet(),
            requires = requires.map { token("requirement", it, requirementByToken[it]) }.toSet(),
            name = LocalizedText(name.en, name.fr, name.ar),
            setupSteps = LocalizedList(setupSteps.en, setupSteps.fr, setupSteps.ar),
            commonMistakes = LocalizedList(commonMistakes.en, commonMistakes.fr, commonMistakes.ar),
            videoIds = videoIds,
            finisherOnly = finisherOnly,
        )
    }

    private fun Exercise.toDto() = ExerciseDto(
        id = id,
        equipment = equipment.name,
        primaryMuscles = primaryMuscles.map { it.token },
        secondaryMuscles = secondaryMuscles.map { it.token },
        measure = measure.name,
        warmupOnly = warmupOnly,
        finisherOnly = finisherOnly,
        beginnerSafe = beginnerSafe,
        avoidIf = avoidIf.map { tokenByInjury.getValue(it) }.sorted(),
        requires = requires.map { it.token }.sorted(),
        name = TextDto(name.en, name.fr, name.ar),
        setupSteps = ListDto(setupSteps.en, setupSteps.fr, setupSteps.ar),
        commonMistakes = ListDto(commonMistakes.en, commonMistakes.fr, commonMistakes.ar),
        videoIds = videoIds,
    )
}
