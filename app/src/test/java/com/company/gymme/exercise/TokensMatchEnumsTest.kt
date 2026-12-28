package com.company.gymme.exercise

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.exercise.model.Measure
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.exercise.model.Requirement
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.repoFile
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

/** library/tokens.json is read by the TS upload validator; it must match the Kotlin enums exactly. */
class TokensMatchEnumsTest {

    private val tokens: JsonObject by lazy { Json.parseToJsonElement(repoFile("library/tokens.json").readText()).jsonObject }

    private fun list(key: String): List<String> = tokens.getValue(key).jsonArray.map { it.jsonPrimitive.content }

    @Test fun equipmentMatches() {
        assertThat(list("equipment")).containsExactlyElementsIn(Equipment.entries.map { it.name }).inOrder()
    }

    @Test fun measureMatches() {
        assertThat(list("measure")).containsExactlyElementsIn(Measure.entries.map { it.name }).inOrder()
    }

    @Test fun musclesMatch() {
        assertThat(list("muscles")).containsExactlyElementsIn(Muscle.entries.map { it.token }).inOrder()
    }

    @Test fun injuriesMatchTokenTable() {
        assertThat(ExerciseLibraryJson.injuryTokens.values).containsExactlyElementsIn(Injury.entries)
        assertThat(list("injuries")).containsExactlyElementsIn(ExerciseLibraryJson.injuryTokens.keys).inOrder()
    }

    @Test fun requiresMatch() {
        assertThat(list("requires")).containsExactlyElementsIn(Requirement.entries.map { it.token }).inOrder()
    }
}
