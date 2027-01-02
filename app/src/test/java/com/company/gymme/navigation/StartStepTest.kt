package com.company.gymme.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StartStepTest {
    private fun step(busy: Boolean = false, onTab: Boolean = true, ready: Boolean = true) =
        StartStep.of(busy, onTab, ready)

    @Test fun startsOnlyFromATabWithItsOptions() {
        assertThat(step()).isEqualTo(StartStep.START)
        assertThat(step(ready = false)).isEqualTo(StartStep.WAIT)
    }

    @Test fun leavesASubScreenButNeverSomethingUnfinished() {
        assertThat(step(onTab = false)).isEqualTo(StartStep.GO_HOME)
        assertThat(step(onTab = false, busy = true)).isEqualTo(StartStep.STAY)
        assertThat(step(busy = true)).isEqualTo(StartStep.STAY)
    }
}
