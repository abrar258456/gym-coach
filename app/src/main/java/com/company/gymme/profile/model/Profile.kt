package com.company.gymme.profile.model

import java.time.DayOfWeek

enum class Sex { MALE, FEMALE }

enum class Goal { BUILD_MUSCLE, LOSE_FAT, TONE, GET_STRONGER }

enum class FocusArea { CHEST, SHOULDERS, BACK, GLUTES, LEGS, ARMS, CORE }

enum class Injury { LOWER_BACK_PAIN, KNEE_PAIN, SHOULDER_PAIN, WRIST_PAIN, NECK_PAIN }

enum class Level { BEGINNER }

/** Where a user trains; [token] is the Firestore value. Missing or unknown tokens read as [GYM]. */
enum class Place(val token: String) {
    GYM("gym"),
    HOME("home"),
    ;

    companion object {
        fun fromToken(token: Any?): Place = entries.firstOrNull { it.token == token } ?: ProfileRules.DEFAULT_PLACE
    }
}

/** What a place (the gym or home) offers beyond machines; [dumbbellsMaxKg] null means no dumbbells. */
data class AvailableEquipment(
    val dumbbellsMaxKg: Int?,
    val hasMats: Boolean,
    val hasBench: Boolean,
    val hasBands: Boolean,
)

data class Profile(
    val uid: String,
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
    /** Null until the user has answered the gym equipment questions. */
    val availableEquipment: AvailableEquipment? = null,
    val sessionMinutes: Int = ProfileRules.DEFAULT_SESSION_MINUTES,
    /** Null until the user has answered the home equipment questions; home never has machines. */
    val homeEquipment: AvailableEquipment? = null,
    val defaultPlace: Place = ProfileRules.DEFAULT_PLACE,
)
