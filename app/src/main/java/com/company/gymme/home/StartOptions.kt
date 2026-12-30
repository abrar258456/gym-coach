package com.company.gymme.home

import com.company.gymme.today.TodayMode
import com.company.gymme.today.TodayUiState

/** What the start button can do. */
enum class StartOption { RESUME, PLANNED_TODAY, PLANNED_NEXT, EXPRESS, FREE, GET_PLAN }

object StartOptions {
    /**
     * Nothing while loading; only [StartOption.RESUME] while a session is in progress. Otherwise the planned
     * session and its 20-minute version (never once today's is done or while the plan has a conflict), the way to a plan when there is
     * none, and always a free session.
     */
    fun of(state: TodayUiState): List<StartOption> {
        if (state.loading) return emptyList()
        if (state.active != null) return listOf(StartOption.RESUME)
        val plan = state.plan
        val mode = plan?.mode.takeIf { !state.planConflict }
        return buildList {
            if (mode == TodayMode.TRAIN) add(StartOption.PLANNED_TODAY)
            if (mode == TodayMode.REST) add(StartOption.PLANNED_NEXT)
            if ((mode == TodayMode.TRAIN || mode == TodayMode.REST) && plan?.express != null) add(StartOption.EXPRESS)
            if (plan == null && state.needsStarterPlan) add(StartOption.GET_PLAN)
            add(StartOption.FREE)
        }
    }
}
