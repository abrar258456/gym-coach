package com.company.gymme.plan.model

import com.company.gymme.plan.model.PlanTestData.library
import com.company.gymme.plan.model.PlanTestData.templates
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test
import java.time.DayOfWeek

/**
 * library/plan-validation-cases.json is shared with the generatePlan Cloud Function tests: the Kotlin and the
 * TypeScript validators must give the same errors (compared as sorted lists) for every case.
 */
class PlanValidationCasesTest {

    @Serializable
    private data class CasesFile(val cases: List<Case>)

    @Serializable
    private data class Case(val name: String, val inputs: Inputs, val plan: CasePlan, val expectedErrors: List<String>)

    @Serializable
    private data class Inputs(
        val focusAreas: List<FocusArea>,
        val injuries: List<Injury>,
        val trainingDays: Int,
        val availableEquipment: CaseEquipment?,
        val machineExerciseIds: List<String>,
    )

    @Serializable
    private data class CaseEquipment(val dumbbellsMaxKg: Int?, val hasMats: Boolean, val hasBench: Boolean, val hasBands: Boolean)

    @Serializable
    private data class CasePlan(val days: List<CaseDay>)

    @Serializable
    private data class CaseDay(val warmup: List<String>, val exercises: List<PlanExercise>)

    private val file = Json.decodeFromString<CasesFile>(repoFile("library/plan-validation-cases.json").readText())
    private val weekdays = listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)

    private fun errorsOf(case: Case): List<String> {
        val i = case.inputs
        val profile = sampleProfile().copy(
            focusAreas = i.focusAreas.toSet(),
            injuries = i.injuries.toSet(),
            trainingDays = weekdays.take(i.trainingDays).toSet(),
            availableEquipment = i.availableEquipment?.let { AvailableEquipment(it.dumbbellsMaxKg, it.hasMats, it.hasBench, it.hasBands) },
        )
        val archetype = PlanRules.archetypeFor(profile.focusAreas)
        val plan = Plan(
            id = "p", uid = profile.uid, blockNumber = 1, startDate = null, endDate = null, status = PlanStatus.PROPOSED,
            source = PlanSource.AI, archetype = archetype, inputsSignature = "",
            days = case.plan.days.mapIndexed { n, d -> PlanDay("Full body ${'A' + n}", d.warmup, d.exercises) },
            coachNote = "note", coachNoteKey = null, createdAt = 1, updatedAt = 1,
        )
        return PlanValidator.validate(plan, profile, i.machineExerciseIds.toSet(), library, templates)
    }

    @Test fun everySharedCaseGivesItsExpectedErrors() {
        assertThat(file.cases.size).isAtLeast(20)
        assertThat(file.cases.map { it.name }.toSet()).hasSize(file.cases.size)
        for (case in file.cases) {
            assertWithMessage(case.name).that(errorsOf(case).sorted()).isEqualTo(case.expectedErrors.sorted())
        }
    }

    @Test fun casesUseOnlyLibraryIdsExceptTheUnknownIdCase() {
        val ids = library.map { it.id }.toSet()
        val strangers = file.cases.flatMap { c ->
            c.inputs.machineExerciseIds + c.plan.days.flatMap { d -> d.warmup + d.exercises.map { it.exerciseId } }
        }.filter { it !in ids }.toSet()
        assertThat(strangers).containsExactly("flying_kick")
    }
}
