package com.company.gymme.plan.ai

import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AiPlanInputsTest {

    @Test fun sendsTheTuningInputs() {
        val profile = sampleProfile().copy(age = 55, heightCm = 172, weightKg = 81.5, sessionMinutes = 45)
        val map = AiPlanInputs.from(profile, emptySet(), emptySet()).toMap()
        assertThat(map["age"]).isEqualTo(55)
        assertThat(map["heightCm"]).isEqualTo(172)
        assertThat(map["weightKg"]).isEqualTo(81.5)
        assertThat(map["sessionMinutes"]).isEqualTo(45)
    }

    @Test fun leavesOutAnUnknownWeight() {
        val map = AiPlanInputs.from(sampleProfile().copy(weightKg = null), emptySet(), emptySet()).toMap()
        assertThat(map).doesNotContainKey("weightKg")
        assertThat(map).containsKey("heightCm")
    }
}
