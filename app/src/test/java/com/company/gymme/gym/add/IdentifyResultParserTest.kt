package com.company.gymme.gym.add

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IdentifyResultParserTest {
    private val known = setOf("chest_press_machine", "lat_pulldown", "cable_row")
    private val urls = listOf("https://x/machine.jpg")

    private fun parse(data: Any?) = IdentifyResultParser.parse(data, known, urls)

    @Test fun suggested() {
        val r = parse(mapOf("name" to "Chest press", "exerciseIds" to listOf("chest_press_machine"), "confidence" to 0.82, "needsConfirmation" to true))
        assertThat(r).isEqualTo(IdentifyResult.Suggested("Chest press", listOf("chest_press_machine"), 0.82, urls))
    }

    @Test fun unknownIdDropped() {
        val r = parse(mapOf("name" to "Row", "exerciseIds" to listOf("cable_row", "ghost"), "confidence" to 0.7))
        assertThat((r as IdentifyResult.Suggested).exerciseIds).containsExactly("cable_row")
    }

    @Test fun allUnknownIsNotRecognised() {
        val r = parse(mapOf("name" to "Row", "exerciseIds" to listOf("ghost"), "confidence" to 0.7))
        assertThat(r).isEqualTo(IdentifyResult.NotRecognised(urls))
    }

    @Test fun emptyIdsIsNotRecognised() {
        assertThat(parse(mapOf("name" to "", "exerciseIds" to emptyList<String>(), "confidence" to 0)))
            .isEqualTo(IdentifyResult.NotRecognised(urls))
    }

    @Test fun blankNameIsNotRecognised() {
        assertThat(parse(mapOf("name" to "  ", "exerciseIds" to listOf("cable_row"), "confidence" to 0.9)))
            .isEqualTo(IdentifyResult.NotRecognised(urls))
    }

    @Test fun garbageIsFailed() {
        val failed = IdentifyResult.Failed(IdentifyFailure.UNAVAILABLE)
        assertThat(parse(null)).isEqualTo(failed)
        assertThat(parse("nope")).isEqualTo(failed)
        assertThat(parse(mapOf("name" to 3, "exerciseIds" to listOf("cable_row"), "confidence" to 1))).isEqualTo(failed)
        assertThat(parse(mapOf("name" to "A", "exerciseIds" to "cable_row", "confidence" to 1))).isEqualTo(failed)
        assertThat(parse(mapOf("name" to "A", "exerciseIds" to listOf("cable_row")))).isEqualTo(failed)
    }

    @Test fun integerConfidenceAccepted() {
        val r = parse(mapOf("name" to "A", "exerciseIds" to listOf("cable_row"), "confidence" to 1))
        assertThat((r as IdentifyResult.Suggested).confidence).isEqualTo(1.0)
    }
}
