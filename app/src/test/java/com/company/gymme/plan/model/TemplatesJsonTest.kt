package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.testing.repoFile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertThrows
import org.junit.Test

class TemplatesJsonTest {

    private companion object {
        val MACHINE_OR_CABLE = setOf(Equipment.MACHINE, Equipment.CABLE)
    }

    private val library by lazy { ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()) }
    private val templates by lazy { TemplatesJson.parse(repoFile("library/templates.json").readText()) }

    @Test fun parsesSlotDefaults() {
        val file = TemplatesJson.parse(
            """
            { "templatesVersion": 1, "templates": [ { "archetype": "GENERAL", "days": 2,
              "warmupCardio": ["bike_5min"], "warmupActivation": ["cat_cow", "dead_bug"],
              "plan": [ { "name": "Full body A", "nameKey": "full_body_a", "slots": [
                { "candidates": ["goblet_squat", "bodyweight_squat"], "sets": 3, "reps": "8-12", "restSec": 90, "main": true },
                { "candidates": ["plank"], "sets": 3, "reps": "20-30s", "restSec": 45, "optional": true,
                  "rotations": [["side_plank"]] } ] } ] } ] }
            """.trimIndent(),
        )
        assertThat(file.templatesVersion).isEqualTo(1)
        val template = file.templates.single()
        assertThat(template.fromStage).isEqualTo(1)
        assertThat(template.toStage).isNull()
        assertThat(template.plan.single().nameKey).isEqualTo("full_body_a")
        val slots = template.plan.single().slots
        assertThat(slots[0].candidates).containsExactly("goblet_squat", "bodyweight_squat").inOrder()
        assertThat(slots[0].optional).isFalse()
        assertThat(slots[0].main).isTrue()
        assertThat(slots[0].rotations).isEmpty()
        assertThat(slots[1].optional).isTrue()
        assertThat(slots[1].main).isFalse()
        assertThat(slots[1].rotations).containsExactly(listOf("side_plank"))
    }

    @Test fun malformedJsonThrows() {
        assertThrows(Exception::class.java) { TemplatesJson.parse("""{ "templatesVersion": 1 }""") }
    }

    @Test fun unknownKeysAreRejected() {
        // A typo such as "optinal" must fail instead of silently making a slot required.
        assertThrows(Exception::class.java) {
            TemplatesJson.parse(
                """
                { "templatesVersion": 1, "templates": [ { "archetype": "GENERAL", "days": 2,
                  "warmupCardio": ["bike_5min"], "warmupActivation": ["cat_cow", "dead_bug"],
                  "plan": [ { "name": "Full body A", "nameKey": "full_body_a", "slots": [
                    { "candidates": ["plank"], "sets": 3, "reps": "20-30s", "restSec": 45, "optinal": true } ] } ] } ] }
                """.trimIndent(),
            )
        }
    }

    @Test fun bundledTemplatesParse() {
        val byId = library.exercises.associateBy { it.id }
        assertThat(templates.templatesVersion).isEqualTo(6)
        // (archetype, days, fromStage, toStage): full body at stage 1, the splits after it.
        val keys = templates.templates.map { listOf(it.archetype, it.days, it.fromStage, it.toStage) }
        assertThat(keys).containsExactly(
            listOf("GLUTES_BACK", 3, 1, 1), listOf("GLUTES_BACK", 2, 1, null),
            listOf("UPPER_MUSCLE", 3, 1, null), listOf("UPPER_MUSCLE", 2, 1, null),
            listOf("GENERAL", 3, 1, null), listOf("GENERAL", 2, 1, null),
            listOf("UPPER_MUSCLE", 4, 2, null), listOf("UPPER_MUSCLE", 5, 4, null),
            listOf("GLUTES_BACK", 3, 2, null), listOf("GLUTES_BACK", 4, 4, null),
            listOf("GENERAL", 4, 4, null),
        )

        templates.templates.forEach { t ->
            val label = "${t.archetype}/${t.days}"
            assertWithMessage(label).that(t.plan).hasSize(t.days)
            assertWithMessage(label).that(t.warmupCardio).isNotEmpty()
            t.warmupCardio.forEach { id ->
                assertWithMessage("$label cardio $id").that(byId[id]?.warmupOnly).isTrue()
            }
            assertWithMessage(label).that(t.warmupActivation.size).isAtLeast(2)
            t.warmupActivation.forEach { id ->
                val e = byId[id]
                assertWithMessage("$label activation $id").that(e).isNotNull()
                assertWithMessage("$label activation $id").that(e!!.equipment).isAnyOf(Equipment.MAT, Equipment.BODYWEIGHT)
                assertWithMessage("$label activation $id").that(e.warmupOnly).isFalse()
            }
            t.plan.forEach { day ->
                // The main slot holds the day's main lift: exactly one per day, a reps target, never rotating.
                val mains = day.slots.filter { it.main }
                assertWithMessage("$label ${day.name} main slots").that(mains).hasSize(1)
                assertWithMessage("$label ${day.name} main reps").that(RepsTokens.parse(mains.single().reps)).isInstanceOf(RepsToken.Reps::class.java)
                assertWithMessage("$label ${day.name} main rotations").that(mains.single().rotations).isEmpty()
                // PlanExplanation's goal line assumes a 90 s main slot (the tuning's main rest).
                assertWithMessage("$label ${day.name} main restSec").that(mains.single().restSec).isEqualTo(90)
                day.slots.flatMap { slot -> (listOf(slot.candidates) + slot.rotations).map { slot to it } }.forEach { (slot, candidates) ->
                    val where = "$label ${day.name} $candidates"
                    assertWithMessage(where).that(candidates).isNotEmpty()
                    assertWithMessage("$where duplicates").that(candidates).containsNoDuplicates()
                    assertWithMessage("$where sets").that(slot.sets).isIn(1..5)
                    assertWithMessage("$where restSec").that(slot.restSec).isGreaterThan(0)
                    assertWithMessage("$where reps ${slot.reps}").that(RepsTokens.parse(slot.reps)).isNotNull()
                    candidates.forEach { id ->
                        val e = byId[id]
                        assertWithMessage("$where unknown $id").that(e).isNotNull()
                        assertWithMessage("$where $id is a working exercise").that(e!!.warmupOnly).isFalse()
                        assertWithMessage("$where $id is not the finisher").that(e.finisherOnly).isFalse()
                        // The "/side" suffix of a reps token follows the picked exercise (a machine row has no sides).
                        val reps = RepsTokens.forMeasure(slot.reps, e.measure)
                        assertWithMessage("$where $id fits ${slot.reps} as $reps")
                            .that(RepsTokens.fits(RepsTokens.parse(reps)!!, e.measure, e.warmupOnly)).isTrue()
                    }
                    // Confirmed machines come before the MAT/BODYWEIGHT fallbacks, and a gym without them keeps one.
                    val equipment = candidates.map { byId.getValue(it).equipment }
                    val lastMachine = equipment.indexOfLast { it in MACHINE_OR_CABLE }
                    val firstFloor = equipment.indexOfFirst { it == Equipment.MAT || it == Equipment.BODYWEIGHT }
                    if (lastMachine >= 0 && firstFloor >= 0) {
                        assertWithMessage("$where machines/cables before MAT/BODYWEIGHT").that(lastMachine).isLessThan(firstFloor)
                    }
                    assertWithMessage("$where has a non-machine fallback").that(equipment.any { it !in MACHINE_OR_CABLE }).isTrue()
                }
            }
        }
    }

    @Test fun stageRangesOfTheSameDaysDoNotOverlap() {
        templates.templates.groupBy { it.archetype to it.days }.forEach { (key, list) ->
            val stages = list.flatMap { t -> (t.fromStage..(t.toStage ?: 99)).toList() }
            assertWithMessage("$key").that(stages).containsNoDuplicates()
            list.forEach { t -> assertWithMessage("$key").that(t.toStage ?: t.fromStage).isAtLeast(t.fromStage) }
        }
    }

    @Test fun machineCandidatesFollowTheSpec() {
        val byId = library.exercises.associateBy { it.id }
        fun machines(t: Template) = t.plan.flatMap { d -> d.slots.flatMap { s -> s.candidates + s.rotations.flatten() } }
            .filter { byId.getValue(it).equipment in MACHINE_OR_CABLE }.toSet()
        val allowed = mapOf(
            Archetype.UPPER_MUSCLE to setOf(
                "chest_press_machine", "seated_row_machine", "lat_pulldown", "seated_cable_row", "shoulder_press_machine",
                "leg_press", "pec_deck", "cable_chest_fly",
                // Added on purpose: without dumbbells the machine presses alone leave shoulders short of
                // the priority rule, so the lateral-raise slots take the cable version first.
                "cable_lateral_raise",
            ),
            Archetype.GLUTES_BACK to setOf(
                "seated_row_machine", "lat_pulldown", "seated_cable_row", "leg_press", "hip_abduction_machine",
                "glute_kickback_machine", "cable_glute_kickback",
            ),
            Archetype.GENERAL to setOf("leg_press", "chest_press_machine", "seated_row_machine", "lat_pulldown"),
        )
        // The stage-1 full-body templates and the splits each have their own machines.
        templates.templates.filter { it.fromStage == 1 }.forEach { t ->
            val label = "${t.archetype}/${t.days}"
            assertWithMessage(label).that(machines(t)).isNotEmpty()
            assertWithMessage(label).that(allowed.getValue(Archetype.valueOf(t.archetype))).containsAtLeastElementsIn(machines(t))
        }
        // GLUTES_BACK: glute kickbacks only in optional slots; the stage-1 hip thrust slots stay dumbbell first
        // (the splits start the hip-thrust day on the Smith machine, on purpose).
        templates.templates.filter { it.archetype == Archetype.GLUTES_BACK.name }.forEach { t ->
            t.plan.flatMap { it.slots }.forEach { slot ->
                if ((slot.candidates + slot.rotations.flatten()).any { it in setOf("glute_kickback_machine", "cable_glute_kickback") }) {
                    assertWithMessage("${slot.candidates}").that(slot.optional).isTrue()
                }
                if (t.fromStage == 1 && "dumbbell_hip_thrust" in slot.candidates) assertThat(slot.candidates.first()).isEqualTo("dumbbell_hip_thrust")
            }
        }
        // Machines go before the dumbbells, except lists that start with the incline dumbbell press (angle, variety).
        val lists = templates.templates.flatMap { it.plan }.flatMap { it.slots }.flatMap { listOf(it.candidates) + it.rotations }
        lists.filter { it.first() != "incline_dumbbell_press" }.forEach { candidates ->
            val equipment = candidates.map { byId.getValue(it).equipment }
            val lastMachine = equipment.indexOfLast { it in MACHINE_OR_CABLE }
            val firstDumbbell = equipment.indexOfFirst { it == Equipment.DUMBBELL }
            if (lastMachine >= 0 && firstDumbbell >= 0) {
                assertWithMessage("$candidates").that(lastMachine).isLessThan(firstDumbbell)
            }
        }
    }

    @Test fun glutesBackWarmupActivation() {
        templates.templates.filter { it.archetype == Archetype.GLUTES_BACK.name }.forEach {
            assertThat(it.warmupActivation).containsExactly("cat_cow", "glute_bridge", "dead_bug").inOrder()
        }
    }

    @Test fun dayNamesAndSlotCounts() {
        val names = listOf("Full body A", "Full body B", "Full body C")
        templates.templates.forEach { t ->
            val label = "${t.archetype}/${t.days}/${t.fromStage}"
            t.plan.forEach { day ->
                assertWithMessage("$label ${day.name}").that(DayNames.ENGLISH[day.nameKey]).isEqualTo(day.name)
                assertWithMessage("$label ${day.name}").that(DayNames.keyOf(day.name)).isEqualTo(day.nameKey)
            }
            if (t.fromStage == 1) {
                assertThat(t.plan.map { it.name }).isEqualTo(names.take(t.days))
                t.plan.forEach { day -> assertWithMessage("$label ${day.name}").that(day.slots.size).isIn(5..7) }
            } else {
                // Split days: names are unique in a template; 4 to 9 slots (upper days carry more small moves).
                assertWithMessage(label).that(t.plan.map { it.name }).containsNoDuplicates()
                t.plan.forEach { day -> assertWithMessage("$label ${day.name}").that(day.slots.size).isIn(4..9) }
            }
        }
    }
}
