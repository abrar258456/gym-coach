package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleProfile
import java.time.DayOfWeek

/** The bundled library and templates, parsed once for all plan tests. */
object PlanTestData {
    val library: List<Exercise> by lazy { ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises }
    val templates: TemplatesFile by lazy { TemplatesJson.parse(repoFile("library/templates.json").readText()) }
    val byId: Map<String, Exercise> by lazy { library.associateBy { it.id } }

    fun focusFor(archetype: Archetype): Set<FocusArea> = when (archetype) {
        Archetype.GLUTES_BACK -> setOf(FocusArea.GLUTES, FocusArea.BACK)
        Archetype.UPPER_MUSCLE -> setOf(FocusArea.CHEST, FocusArea.SHOULDERS)
        Archetype.GENERAL -> setOf(FocusArea.LEGS, FocusArea.CORE)
    }

    /** Valid weekdays for [days] training days (2 to 5; 4 days never three in a row, 5 days one run of three). */
    fun trainingDays(days: Int): Set<DayOfWeek> = when (days) {
        2 -> setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)
        3 -> setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        4 -> setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        5 -> setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        else -> error("no sample weekdays for $days days")
    }

    fun equipment(dumbbells: Boolean = true, bench: Boolean = true) =
        AvailableEquipment(dumbbellsMaxKg = if (dumbbells) 20 else null, hasMats = true, hasBench = bench, hasBands = false)

    fun profile(
        archetype: Archetype = Archetype.GLUTES_BACK,
        days: Int = 3,
        injuries: Set<Injury> = emptySet(),
        equipment: AvailableEquipment? = equipment(),
    ): Profile = sampleProfile().copy(
        focusAreas = focusFor(archetype),
        trainingDays = trainingDays(days),
        injuries = injuries,
        availableEquipment = equipment,
    )
}
