package com.company.gymme.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface OnboardingDraftDao {
    @Upsert
    suspend fun upsert(d: OnboardingDraftEntity)

    @Query("SELECT * FROM onboarding_draft WHERE uid = :uid")
    suspend fun get(uid: String): OnboardingDraftEntity?

    @Query("DELETE FROM onboarding_draft")
    suspend fun deleteAll()
}
