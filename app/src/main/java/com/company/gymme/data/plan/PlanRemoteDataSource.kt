package com.company.gymme.data.plan

import com.company.gymme.plan.model.Plan

interface PlanRemoteDataSource {
    /** Uploads one ACTIVE or ARCHIVED plan; throws on failure. */
    suspend fun upload(plan: Plan)

    /** Fetches every plan of [uid]; throws on failure. */
    suspend fun fetchAll(uid: String): List<Plan>
}
