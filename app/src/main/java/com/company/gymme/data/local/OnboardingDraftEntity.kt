package com.company.gymme.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.Sex
import java.time.DayOfWeek

@Entity(tableName = "onboarding_draft")
data class OnboardingDraftEntity(
    @PrimaryKey val uid: String,
    val step: Int,
    val name: String?,
    val sex: Sex?,
    val age: Int?,
    val heightCm: Int?,
    val weightKg: Double?,
    val waistCm: Int?,
    val goals: Set<Goal>,
    val focusAreas: Set<FocusArea>,
    val injuries: Set<Injury>,
    // Distinguishes "None" chosen from "not answered yet".
    val injuriesAnswered: Boolean,
    val trainingDays: Set<DayOfWeek>,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "60") val sessionMinutes: Int = ProfileRules.DEFAULT_SESSION_MINUTES,
)
