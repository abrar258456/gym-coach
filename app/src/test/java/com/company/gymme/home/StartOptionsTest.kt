package com.company.gymme.home

import com.company.gymme.home.StartOption.EXPRESS
import com.company.gymme.home.StartOption.FREE
import com.company.gymme.home.StartOption.GET_PLAN
import com.company.gymme.home.StartOption.PLANNED_NEXT
import com.company.gymme.home.StartOption.PLANNED_TODAY
import com.company.gymme.home.StartOption.RESUME
import com.company.gymme.today.ExpressPreview
import com.company.gymme.today.SessionSummary
import com.company.gymme.today.TodayMode
import com.company.gymme.today.TodayPlan
import com.company.gymme.today.TodayUiState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StartOptionsTest {
    private fun plan(mode: TodayMode) = TodayPlan("p1", 0, listOf("clamshell"), mode, walkTip = false)
    private val loaded = TodayUiState(loading = false)

    @Test fun loadingOffersNothing() {
        assertThat(StartOptions.of(TodayUiState())).isEmpty()
    }

    @Test fun activeOnlyResumes() {
        val state = loaded.copy(active = SessionSummary("s1", 1_000, 5, 1, 1), plan = plan(TodayMode.TRAIN))
        assertThat(StartOptions.of(state)).containsExactly(RESUME)
    }

    @Test fun trainingDay() {
        assertThat(StartOptions.of(loaded.copy(plan = plan(TodayMode.TRAIN)))).containsExactly(PLANNED_TODAY, FREE).inOrder()
    }

    @Test fun restDay() {
        assertThat(StartOptions.of(loaded.copy(plan = plan(TodayMode.REST)))).containsExactly(PLANNED_NEXT, FREE).inOrder()
    }

    @Test fun aLongDayAlsoOffersItsExpressVersionUntilItIsDone() {
        val express = ExpressPreview(20, emptyList(), listOf("Clamshell"), walkMinutes = null, restSec = null)
        fun of(mode: TodayMode) = StartOptions.of(loaded.copy(plan = plan(mode).copy(express = express)))
        assertThat(of(TodayMode.TRAIN)).containsExactly(PLANNED_TODAY, EXPRESS, FREE).inOrder()
        assertThat(of(TodayMode.REST)).containsExactly(PLANNED_NEXT, EXPRESS, FREE).inOrder()
        assertThat(of(TodayMode.DONE)).containsExactly(FREE)
    }

    @Test fun doneToday() {
        assertThat(StartOptions.of(loaded.copy(plan = plan(TodayMode.DONE)))).containsExactly(FREE)
    }

    @Test fun conflictOffersOnlyFree() {
        val state = loaded.copy(plan = plan(TodayMode.TRAIN), planConflict = true)
        assertThat(StartOptions.of(state)).containsExactly(FREE)
    }

    @Test fun noPlanOffersGetPlan() {
        assertThat(StartOptions.of(loaded.copy(needsStarterPlan = true))).containsExactly(GET_PLAN, FREE).inOrder()
    }

    @Test fun noPlanWithoutProfileOffersFree() {
        assertThat(StartOptions.of(loaded)).containsExactly(FREE)
    }
}
