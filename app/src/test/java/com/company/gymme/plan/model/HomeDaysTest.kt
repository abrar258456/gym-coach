package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Place
import com.company.gymme.testing.samplePlan
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek

class HomeDaysTest {
    private val library = PlanTestData.library
    private val templates = PlanTestData.templates
    private val machineOrCable = setOf(Equipment.MACHINE, Equipment.CABLE)

    private fun PlanDayVariant.ids() = warmup + exercises.map { it.exerciseId }

    private fun assertFitsHome(variant: PlanDayVariant, profile: com.company.gymme.profile.model.Profile) {
        assertThat(variant.exercises).isNotEmpty()
        assertThat(variant.warmup.first()).isEqualTo(HomeDays.HOME_CARDIO)
        variant.ids().forEach { id ->
            val e = PlanTestData.byId.getValue(id)
            assertThat(e.equipment in machineOrCable).isFalse()
            assertThat(PlanRules.suits(e, profile, emptySet(), Place.HOME)).isTrue()
        }
    }

    @Test fun storedHomeVariantsAreUsedAsTheyAre() {
        val profile = PlanTestData.profile()
        val stored = PlanDayVariant(listOf("march_in_place_5min"), listOf(PlanExercise("superman", 2, "10", 30)))
        val plan = samplePlan().let { p -> p.copy(days = p.days.map { it.copy(home = stored) }) }
        assertThat(HomeDays.of(plan, profile, library, templates)).containsExactly(stored, stored)
    }

    @Test fun missingHomeVariantIsTheBuildersOneForThatDayIndex() {
        val profile = PlanTestData.profile(days = 2).copy(
            homeEquipment = AvailableEquipment(dumbbellsMaxKg = null, hasMats = true, hasBench = false, hasBands = true),
        )
        val built = PlanBuilder.homeVariants(profile, library, templates)
        val stored = PlanDayVariant(listOf("march_in_place_5min"), listOf(PlanExercise("superman", 2, "10", 30)))
        // An old plan: day A has no home variant, day B has one.
        val plan = samplePlan().let { p -> p.copy(days = listOf(p.days[0], p.days[1].copy(home = stored))) }
        val home = HomeDays.of(plan, profile, library, templates)
        assertThat(home).containsExactly(built[0], stored).inOrder()
        assertFitsHome(home[0], profile)
    }

    @Test fun withoutATemplateTheGymDayIsFilteredForHome() {
        // No template for the profile's archetype, so the builder cannot make a home variant.
        val profile = PlanTestData.profile()
        val withoutHers = TemplatesFile(templates.templatesVersion, templates.templates.filter { it.archetype != Archetype.GLUTES_BACK.name })
        val gymDay = PlanDay(
            "Full body A", listOf("bike_5min", "glute_bridge", "cat_cow"),
            listOf(
                PlanExercise("leg_press", 3, "8-12", 90),
                PlanExercise("clamshell", 3, "15/side", 45),
                PlanExercise("seated_cable_row", 3, "8-12", 90),
                PlanExercise("dead_bug", 3, "8-12/side", 45),
            ),
        )
        val plan = samplePlan().copy(days = listOf(gymDay))
        val home = HomeDays.of(plan, profile, library, withoutHers).single()
        assertThat(home.warmup).containsExactly("march_in_place_5min", "glute_bridge", "cat_cow").inOrder()
        assertThat(home.exercises.map { it.exerciseId }).containsExactly("clamshell", "dead_bug").inOrder()
        assertFitsHome(home, profile)
    }

    @Test fun aGymDayOnlyOnMachinesStillGivesAHomeSession() {
        val profile = PlanTestData.profile().copy(
            trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
        )
        val gymDay = PlanDay(
            "Full body A", listOf("bike_5min"),
            listOf(PlanExercise("leg_press", 3, "8-12", 90), PlanExercise("lat_pulldown", 3, "8-12", 90)),
        )
        val home = HomeDays.of(samplePlan().copy(days = listOf(gymDay)), profile, library, templates).single()
        assertFitsHome(home, profile)
    }
}
