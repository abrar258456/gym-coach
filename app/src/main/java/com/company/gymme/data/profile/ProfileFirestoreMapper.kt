package com.company.gymme.data.profile

import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.Sex
import java.time.DayOfWeek

sealed interface RemoteProfile {
    data class Complete(val profile: Profile) : RemoteProfile
    data class Incomplete(val draft: OnboardingDraftEntity) : RemoteProfile
}

object ProfileFirestoreMapper {
    private val DUMBBELLS_KG = 1..60
    private val LANGUAGES = setOf("en", "fr", "ar")
    private val DAY_TOKENS = mapOf(
        DayOfWeek.MONDAY to "mon", DayOfWeek.TUESDAY to "tue", DayOfWeek.WEDNESDAY to "wed",
        DayOfWeek.THURSDAY to "thu", DayOfWeek.FRIDAY to "fri", DayOfWeek.SATURDAY to "sat",
        DayOfWeek.SUNDAY to "sun",
    )

    private fun token(e: Enum<*>) = e.name.lowercase()

    fun toMap(profile: Profile): Map<String, Any> = buildMap {
        put("name", profile.name)
        put("sex", token(profile.sex))
        put("age", profile.age)
        put("heightCm", profile.heightCm)
        profile.weightKg?.let { put("weightKg", it) }
        profile.waistCm?.let { put("waistCm", it) }
        put("goals", profile.goals.map(::token))
        put("focusAreas", profile.focusAreas.map(::token))
        put("injuries", profile.injuries.map(::token))
        put("level", token(profile.level))
        put("trainingDays", profile.trainingDays.sorted().map { DAY_TOKENS.getValue(it) })
        put("sessionMinutes", profile.sessionMinutes)
        put("language", profile.language)
        put("updatedAt", profile.updatedAt)
        profile.availableEquipment?.let { put("availableEquipment", equipmentMap(it)) }
        profile.homeEquipment?.let { put("homeEquipment", equipmentMap(it)) }
        put("defaultPlace", profile.defaultPlace.token)
    }

    private fun equipmentMap(e: AvailableEquipment): Map<String, Any> = buildMap {
        e.dumbbellsMaxKg?.let { put("dumbbellsMaxKg", it) }
        put("hasMats", e.hasMats)
        put("hasBench", e.hasBench)
        put("hasBands", e.hasBands)
    }

    /** Keys of optional fields that are null, so a merge-write must delete them remotely. */
    fun clearedOptionalKeys(profile: Profile): Set<String> = buildSet {
        if (profile.weightKg == null) add("weightKg")
        if (profile.waistCm == null) add("waistCm")
        if (profile.availableEquipment == null) add("availableEquipment")
        if (profile.homeEquipment == null) add("homeEquipment")
    }

    fun fromMap(uid: String, data: Map<String, Any?>): RemoteProfile {
        val name = (data["name"] as? String)?.let(ProfileRules::normalizeName)
        val sex = enumOf<Sex>(data["sex"])
        val age = wholeNumber(data["age"], ProfileRules.AGE)
        val heightCm = wholeNumber(data["heightCm"], ProfileRules.HEIGHT_CM)
        val weightKg = (data["weightKg"] as? Number)?.toDouble()
            ?.takeIf { it in ProfileRules.WEIGHT_KG }
        val waistCm = wholeNumber(data["waistCm"], ProfileRules.WAIST_CM)
        val goals = enumSet<Goal>(data["goals"])
        val focusAreas = enumSet<FocusArea>(data["focusAreas"])
        val injuries = enumSet<Injury>(data["injuries"])
        val days = (data["trainingDays"] as? List<*>).orEmpty()
            .mapNotNull { t -> DAY_TOKENS.entries.firstOrNull { it.value == t }?.key }.toSet()
        val sessionMinutes = (data["sessionMinutes"] as? Number)?.toInt()
            ?.takeIf { it in ProfileRules.SESSION_MINUTES } ?: ProfileRules.DEFAULT_SESSION_MINUTES
        val language = (data["language"] as? String)?.takeIf { it in LANGUAGES }
        val updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L
        val availableEquipment = equipmentOf(data["availableEquipment"])
        val homeEquipment = equipmentOf(data["homeEquipment"])
        val defaultPlace = Place.fromToken(data["defaultPlace"])

        if (name != null && sex != null && age != null && heightCm != null && language != null &&
            ProfileRules.isValidGoals(goals) && ProfileRules.isValidFocusAreas(focusAreas) &&
            ProfileRules.isValidTrainingDays(days)
        ) {
            return RemoteProfile.Complete(
                Profile(
                    uid = uid, name = name, sex = sex, age = age, heightCm = heightCm,
                    weightKg = weightKg, waistCm = waistCm, goals = goals, focusAreas = focusAreas,
                    injuries = injuries, level = Level.BEGINNER, trainingDays = days,
                    language = language, updatedAt = updatedAt, availableEquipment = availableEquipment,
                    sessionMinutes = sessionMinutes, homeEquipment = homeEquipment, defaultPlace = defaultPlace,
                ),
            )
        }
        val step = when {
            name == null || sex == null || age == null || heightCm == null || language == null -> 2
            !ProfileRules.isValidGoals(goals) || !ProfileRules.isValidFocusAreas(focusAreas) -> 3
            else -> 5
        }
        return RemoteProfile.Incomplete(
            OnboardingDraftEntity(
                uid = uid, step = step, name = name, sex = sex, age = age, heightCm = heightCm,
                weightKg = weightKg, waistCm = waistCm, goals = goals, focusAreas = focusAreas,
                injuries = injuries, injuriesAnswered = data.containsKey("injuries"),
                trainingDays = days, updatedAt = updatedAt, sessionMinutes = sessionMinutes,
            ),
        )
    }

    /** Absent or malformed map is null; an out-of-range `dumbbellsMaxKg` means no dumbbells. */
    private fun equipmentOf(v: Any?): AvailableEquipment? {
        val m = v as? Map<*, *> ?: return null
        return AvailableEquipment(
            dumbbellsMaxKg = wholeNumber(m["dumbbellsMaxKg"], DUMBBELLS_KG),
            hasMats = m["hasMats"] == true,
            hasBench = m["hasBench"] == true,
            hasBands = m["hasBands"] == true,
        )
    }

    private fun wholeNumber(v: Any?, range: IntRange): Int? {
        val d = (v as? Number)?.toDouble() ?: return null
        return d.takeIf { it == Math.rint(it) && it >= range.first && it <= range.last }?.toInt()
    }

    private inline fun <reified E : Enum<E>> enumOf(v: Any?): E? =
        (v as? String)?.let { s -> enumValues<E>().firstOrNull { token(it) == s } }

    private inline fun <reified E : Enum<E>> enumSet(v: Any?): Set<E> =
        (v as? List<*>).orEmpty().mapNotNull { enumOf<E>(it) }.toSet()
}
