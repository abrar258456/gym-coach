package com.company.gymme.data.plan

import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.plan.model.PlanStatus
import com.company.gymme.testing.samplePlan
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class PlanFirestoreMapperTest {
    @Test fun roundTrip() {
        val plan = samplePlan()
        val map = PlanFirestoreMapper.toMap(plan)
        assertThat(map["startDate"]).isEqualTo("2026-10-26")
        assertThat(map["endDate"]).isEqualTo("2026-11-22")
        assertThat(map["status"]).isEqualTo("ACTIVE")
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map)).isEqualTo(plan)
    }

    @Test fun nullDatesAndNoteTextKept() {
        val plan = samplePlan(status = PlanStatus.ARCHIVED, startDate = null).copy(coachNote = "Hello", coachNoteKey = null)
        val map = PlanFirestoreMapper.toMap(plan)
        assertThat(map).containsKey("startDate")
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map)).isEqualTo(plan)
    }

    @Test fun daysFollowThePlanSchema() {
        @Suppress("UNCHECKED_CAST")
        val days = PlanFirestoreMapper.toMap(samplePlan())["days"] as List<Map<String, Any?>>
        assertThat(days[0]["name"]).isEqualTo("Full body A")
        assertThat(days[0]["warmup"]).isEqualTo(listOf("bike_5min", "glute_bridge"))
        @Suppress("UNCHECKED_CAST")
        val first = (days[0]["exercises"] as List<Map<String, Any?>>)[0]
        assertThat(first).containsExactly("exerciseId", "clamshell", "sets", 3, "reps", "15/side", "restSec", 45)
    }

    @Test fun readsLongOrDoubleNumbers() {
        val map = PlanFirestoreMapper.toMap(samplePlan()).toMutableMap()
        map["blockNumber"] = 1.0
        map["updatedAt"] = 5_000.0
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map)).isEqualTo(samplePlan())
    }

    @Test fun malformedDocumentsThrowIllegalArgument() {
        val good = PlanFirestoreMapper.toMap(samplePlan())
        listOf(
            good - "days",
            good + ("status" to "DELETED"),
            good + ("startDate" to "not-a-date"),
            good + ("blockNumber" to "one"),
            good + ("days" to listOf(mapOf("name" to "A"))),
        ).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { PlanFirestoreMapper.fromMap("u1", "p1", bad) }
        }
    }

    @Test fun datesWriteAsIso() {
        val map = PlanFirestoreMapper.toMap(samplePlan(startDate = LocalDate.of(2027, 1, 3)))
        assertThat(map["startDate"]).isEqualTo("2027-01-03")
    }

    @Test fun homeVariantRoundTripsWithTheDaySchema() {
        val home = PlanDayVariant(listOf("march_in_place_5min", "cat_cow"), listOf(PlanExercise("glute_bridge", 3, "8-12", 60)))
        val base = samplePlan()
        val plan = base.copy(days = listOf(base.days[0].copy(home = home), base.days[1]))
        val map = PlanFirestoreMapper.toMap(plan)
        @Suppress("UNCHECKED_CAST")
        val days = map["days"] as List<Map<String, Any?>>
        assertThat(days[0]["home"]).isEqualTo(
            mapOf(
                "warmup" to listOf("march_in_place_5min", "cat_cow"),
                "exercises" to listOf(mapOf("exerciseId" to "glute_bridge", "sets" to 3, "reps" to "8-12", "restSec" to 60)),
            ),
        )
        assertThat(days[1]).doesNotContainKey("home")
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map)).isEqualTo(plan)
    }

    @Test fun oldDaysWithoutHomeReadAsNull() {
        val map = PlanFirestoreMapper.toMap(samplePlan())
        @Suppress("UNCHECKED_CAST")
        (map["days"] as List<Map<String, Any?>>).forEach { assertThat(it).doesNotContainKey("home") }
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map).days.map { it.home }).containsExactly(null, null)
    }

    @Test fun malformedHomeVariantThrowsIllegalArgument() {
        val good = PlanFirestoreMapper.toMap(samplePlan())
        @Suppress("UNCHECKED_CAST")
        val days = good["days"] as List<Map<String, Any?>>
        val bad = good + ("days" to listOf(days[0] + ("home" to mapOf("warmup" to listOf("cat_cow"))), days[1]))
        assertThrows(IllegalArgumentException::class.java) { PlanFirestoreMapper.fromMap("u1", "p1", bad) }
    }

    @Test fun stageAndFinisherRoundTripWithTheDaySchema() {
        val base = samplePlan()
        val walk = PlanExercise("incline_treadmill_walk", 1, "1200s", 0)
        val plan = base.copy(stage = 2, days = listOf(base.days[0].copy(finisher = walk), base.days[1]))
        val map = PlanFirestoreMapper.toMap(plan)
        assertThat(map["stage"]).isEqualTo(2)
        @Suppress("UNCHECKED_CAST")
        val days = map["days"] as List<Map<String, Any?>>
        assertThat(days[0]["finisher"]).isEqualTo(
            mapOf("exerciseId" to "incline_treadmill_walk", "sets" to 1, "reps" to "1200s", "restSec" to 0),
        )
        assertThat(days[1]).doesNotContainKey("finisher")
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map)).isEqualTo(plan)
    }

    @Test fun stageReadsLongOrDouble() {
        val map = PlanFirestoreMapper.toMap(samplePlan().copy(stage = 4)).toMutableMap()
        map["stage"] = 4.0
        assertThat(PlanFirestoreMapper.fromMap("u1", "p1", map).stage).isEqualTo(4)
    }

    @Test fun oldDocumentsAreStageOneWithoutFinisher() {
        val map = PlanFirestoreMapper.toMap(samplePlan()) - "stage"
        val plan = PlanFirestoreMapper.fromMap("u1", "p1", map)
        assertThat(plan.stage).isEqualTo(1)
        assertThat(plan.days.map { it.finisher }).containsExactly(null, null)
    }

    @Test fun malformedStageOrFinisherThrowsIllegalArgument() {
        val good = PlanFirestoreMapper.toMap(samplePlan())
        @Suppress("UNCHECKED_CAST")
        val days = good["days"] as List<Map<String, Any?>>
        listOf(
            good + ("stage" to "two"),
            good + ("stage" to 0),
            good + ("days" to listOf(days[0] + ("finisher" to mapOf("exerciseId" to "x")), days[1])),
        ).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { PlanFirestoreMapper.fromMap("u1", "p1", bad) }
        }
    }
}
