package com.company.gymme.data.plan

import com.company.gymme.data.local.SyncState
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.testing.samplePlan
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanEntityMapperTest {
    // Days JSON exactly as written before plan days had a home variant.
    private val oldDaysJson =
        """[{"name":"Full body A","warmup":["bike_5min","glute_bridge"],""" +
            """"exercises":[{"exerciseId":"clamshell","sets":3,"reps":"15/side","restSec":45}]},""" +
            """{"name":"Full body B","warmup":["bike_5min"],""" +
            """"exercises":[{"exerciseId":"glute_bridge","sets":3,"reps":"8-12","restSec":90}]}]"""

    @Test fun oldDaysJsonDecodesWithoutHome() {
        val entity = samplePlan().toEntity(SyncState.SYNCED).copy(daysJson = oldDaysJson)
        val plan = entity.toDomain()
        assertThat(plan).isEqualTo(samplePlan())
        assertThat(plan.days.map { it.home }).containsExactly(null, null)
    }

    @Test fun planWithoutHomeWritesTheOldJson() {
        assertThat(samplePlan().toEntity(SyncState.SYNCED).daysJson).isEqualTo(oldDaysJson)
    }

    @Test fun homeVariantRoundTrips() {
        val base = samplePlan()
        val home = PlanDayVariant(listOf("march_in_place_5min"), listOf(PlanExercise("glute_bridge", 3, "8-12", 60)))
        val plan = base.copy(days = listOf(base.days[0], base.days[1].copy(home = home)))
        val entity = plan.toEntity(SyncState.PENDING)
        assertThat(entity.daysJson).contains(""""home":{"warmup":["march_in_place_5min"]""")
        assertThat(entity.toDomain()).isEqualTo(plan)
    }

    @Test fun stageAndFinisherRoundTrip() {
        val base = samplePlan()
        val walk = PlanExercise("incline_treadmill_walk", 1, "900s", 0)
        val plan = base.copy(stage = 3, days = listOf(base.days[0].copy(finisher = walk), base.days[1]))
        val entity = plan.toEntity(SyncState.PENDING)
        assertThat(entity.stage).isEqualTo(3)
        assertThat(entity.daysJson).contains(""""finisher":{"exerciseId":"incline_treadmill_walk"""")
        assertThat(entity.toDomain()).isEqualTo(plan)
    }

    @Test fun oldPlansAreStageOneWithoutFinisher() {
        val plan = samplePlan().toEntity(SyncState.SYNCED).copy(daysJson = oldDaysJson).toDomain()
        assertThat(plan.stage).isEqualTo(1)
        assertThat(plan.days.map { it.finisher }).containsExactly(null, null)
    }
}
