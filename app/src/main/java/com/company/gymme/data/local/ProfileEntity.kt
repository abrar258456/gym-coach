package com.company.gymme.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.Sex
import java.time.DayOfWeek

@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val uid: String,
    val name: String,
    val sex: Sex,
    val age: Int,
    val heightCm: Int,
    val weightKg: Double?,
    val waistCm: Int?,
    val goals: Set<Goal>,
    val focusAreas: Set<FocusArea>,
    val injuries: Set<Injury>,
    val level: Level,
    val trainingDays: Set<DayOfWeek>,
    val language: String,
    val updatedAt: Long,
    val syncState: SyncState,
    @ColumnInfo(defaultValue = "0") val equipmentSet: Boolean = false,
    val dumbbellsMaxKg: Int? = null,
    @ColumnInfo(defaultValue = "0") val hasMats: Boolean = false,
    @ColumnInfo(defaultValue = "0") val hasBench: Boolean = false,
    @ColumnInfo(defaultValue = "0") val hasBands: Boolean = false,
    @ColumnInfo(defaultValue = "60") val sessionMinutes: Int = ProfileRules.DEFAULT_SESSION_MINUTES,
    // Home equipment: all null until answered.
    val homeDumbbellsMaxKg: Int? = null,
    val homeHasMats: Boolean? = null,
    val homeHasBench: Boolean? = null,
    val homeHasBands: Boolean? = null,
    @ColumnInfo(defaultValue = "GYM") val defaultPlace: Place = ProfileRules.DEFAULT_PLACE,
)
