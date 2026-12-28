package com.company.gymme.plan

import com.company.gymme.R
import com.company.gymme.plan.ai.AiPlanFailure
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanReviewTitleTest {
    @Test fun aiFailureKeepsTheAiTitle() {
        val state = PlanReviewUiState(phase = PlanReviewPhase.ERROR, aiFailure = AiPlanFailure.entries.first())
        assertThat(planReviewTitleRes(state)).isEqualTo(R.string.plan_review_title_ai)
    }

    @Test fun plainErrorKeepsTheStarterTitle() {
        assertThat(planReviewTitleRes(PlanReviewUiState(phase = PlanReviewPhase.ERROR))).isEqualTo(R.string.plan_review_title)
    }

    @Test fun updateWinsAndAiLoadingUsesAiTitle() {
        assertThat(planReviewTitleRes(PlanReviewUiState(update = true))).isEqualTo(R.string.plan_review_update_title)
        assertThat(planReviewTitleRes(PlanReviewUiState(aiBuilding = true))).isEqualTo(R.string.plan_review_title_ai)
    }
}
