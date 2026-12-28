package com.company.gymme.data.profile

import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileFirestoreMapperTest {
    private val profile = Profile(
        uid = "u1",
        name = "Sara",
        sex = Sex.FEMALE,
        age = 28,
        heightCm = 165,
        weightKg = 60.5,
        waistCm = 70,
        goals = setOf(Goal.TONE),
        focusAreas = setOf(FocusArea.GLUTES, FocusArea.BACK),
        injuries = setOf(Injury.LOWER_BACK_PAIN),
        level = Level.BEGINNER,
        trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
        language = "fr",
        updatedAt = 1234L,
    )

    private fun validMap(): MutableMap<String, Any?> =
        ProfileFirestoreMapper.toMap(profile).toMutableMap()

    private fun incomplete(m: Map<String, Any?>) =
        ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Incomplete

    @Test fun clearedOptionalKeysListsNullOptionals() {
        val keys = ProfileFirestoreMapper.clearedOptionalKeys(profile.copy(weightKg = null, waistCm = null))
        assertEquals(setOf("weightKg", "waistCm", "availableEquipment", "homeEquipment"), keys)
        assertEquals(
            setOf("waistCm", "availableEquipment", "homeEquipment"),
            ProfileFirestoreMapper.clearedOptionalKeys(profile.copy(waistCm = null)),
        )
    }

    @Test fun clearedOptionalKeysEmptyWhenAllSet() {
        assertTrue(
            ProfileFirestoreMapper.clearedOptionalKeys(
                profile.copy(
                    availableEquipment = AvailableEquipment(null, false, false, false),
                    homeEquipment = AvailableEquipment(null, false, false, false),
                ),
            ).isEmpty(),
        )
    }

    @Test fun toMapUsesSpecTokens() {
        val m = ProfileFirestoreMapper.toMap(profile)
        assertEquals(listOf("lower_back_pain"), m["injuries"])
        assertEquals(listOf("mon", "wed", "fri"), m["trainingDays"])
        assertEquals("female", m["sex"])
        assertEquals("beginner", m["level"])
        assertEquals("fr", m["language"])
        assertEquals(1234L, m["updatedAt"])
    }

    @Test fun toMapOmitsNullOptionals() {
        val m = ProfileFirestoreMapper.toMap(profile.copy(weightKg = null, waistCm = null))
        assertFalse(m.containsKey("weightKg"))
        assertFalse(m.containsKey("waistCm"))
    }

    @Test fun roundTrip() {
        assertEquals(
            RemoteProfile.Complete(profile),
            ProfileFirestoreMapper.fromMap("u1", ProfileFirestoreMapper.toMap(profile)),
        )
    }

    @Test fun firestoreLongsAccepted() {
        val m = validMap().apply {
            put("age", 28L); put("heightCm", 165L); put("weightKg", 60L); put("waistCm", 70L)
        }
        val r = ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Complete
        assertEquals(60.0, r.profile.weightKg!!, 0.0)
        assertEquals(28, r.profile.age)
    }

    @Test fun unknownTokensDropped() {
        val m = validMap().apply { put("goals", listOf("tone", "yoga")) }
        val r = ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Complete
        assertEquals(setOf(Goal.TONE), r.profile.goals)
    }

    @Test fun fourTrainingDaysFromTheNextBlockStayComplete() {
        val four = profile.copy(trainingDays = profile.trainingDays + DayOfWeek.SUNDAY)
        assertEquals(RemoteProfile.Complete(four), ProfileFirestoreMapper.fromMap("u1", ProfileFirestoreMapper.toMap(four)))
    }

    @Test fun missingTrainingDaysIsIncompleteAtStep5() {
        val r = incomplete(validMap().apply { remove("trainingDays") })
        assertEquals(5, r.draft.step)
        assertEquals("Sara", r.draft.name)
        assertTrue(r.draft.injuriesAnswered)
    }

    @Test fun missingNameIsIncompleteAtStep2() {
        assertEquals(2, incomplete(validMap().apply { remove("name") }).draft.step)
    }

    @Test fun invalidGoalsIsIncompleteAtStep3() {
        assertEquals(3, incomplete(validMap().apply { put("goals", emptyList<String>()) }).draft.step)
    }

    @Test fun missingInjuriesStaysComplete() {
        val r = ProfileFirestoreMapper.fromMap("u1", validMap().apply { remove("injuries") })
            as RemoteProfile.Complete
        assertEquals(emptySet<Injury>(), r.profile.injuries)
    }

    @Test fun outOfRangeAndBadLanguageCountAsMissing() {
        assertEquals(2, incomplete(validMap().apply { put("age", 5L) }).draft.step)
        assertEquals(2, incomplete(validMap().apply { put("language", "de") }).draft.step)
        assertEquals(2, incomplete(validMap().apply { put("age", 28.5) }).draft.step)
    }

    @Test fun garbageTypesDoNotCrash() {
        val m = validMap().apply { put("age", "abc"); put("goals", 42) }
        assertTrue(ProfileFirestoreMapper.fromMap("u1", m) is RemoteProfile.Incomplete)
    }

    @Test fun equipmentRoundTrip() {
        val p = profile.copy(availableEquipment = AvailableEquipment(25, hasMats = true, hasBench = true, hasBands = false))
        assertEquals(RemoteProfile.Complete(p), ProfileFirestoreMapper.fromMap("u1", ProfileFirestoreMapper.toMap(p)))
        val noDumbbells = profile.copy(availableEquipment = AvailableEquipment(null, true, false, false))
        val map = ProfileFirestoreMapper.toMap(noDumbbells)
        assertFalse((map["availableEquipment"] as Map<*, *>).containsKey("dumbbellsMaxKg"))
        assertEquals(RemoteProfile.Complete(noDumbbells), ProfileFirestoreMapper.fromMap("u1", map))
    }

    @Test fun missingEquipmentIsNull() {
        val m = validMap()
        assertFalse(m.containsKey("availableEquipment"))
        assertEquals(setOf("availableEquipment", "homeEquipment"), ProfileFirestoreMapper.clearedOptionalKeys(profile))
        assertEquals(null, (ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Complete).profile.availableEquipment)
    }

    @Test fun outOfRangeDumbbellsIsNoDumbbells() {
        for (bad in listOf(0, 61, -5)) {
            val m = validMap().apply {
                put("availableEquipment", mapOf("dumbbellsMaxKg" to bad, "hasMats" to true, "hasBench" to false, "hasBands" to false))
            }
            val eq = (ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Complete).profile.availableEquipment
            assertEquals(AvailableEquipment(null, true, false, false), eq)
        }
    }

    @Test fun sessionMinutesRoundTripKeepsThirty() {
        val p30 = profile.copy(sessionMinutes = 30)
        val map = ProfileFirestoreMapper.toMap(p30)
        assertEquals(30, map["sessionMinutes"])
        assertEquals(RemoteProfile.Complete(p30), ProfileFirestoreMapper.fromMap("u1", map))
    }

    @Test fun missingOrInvalidSessionMinutesReadsAsSixty() {
        val missing = validMap().apply { remove("sessionMinutes") }
        assertEquals(60, (ProfileFirestoreMapper.fromMap("u1", missing) as RemoteProfile.Complete).profile.sessionMinutes)
        val invalid = validMap().apply { put("sessionMinutes", 50) }
        assertEquals(60, (ProfileFirestoreMapper.fromMap("u1", invalid) as RemoteProfile.Complete).profile.sessionMinutes)
    }

    @Test fun homeEquipmentAndDefaultPlaceRoundTrip() {
        val p = profile.copy(
            homeEquipment = AvailableEquipment(10, hasMats = true, hasBench = false, hasBands = true),
            defaultPlace = Place.HOME,
        )
        val map = ProfileFirestoreMapper.toMap(p)
        assertEquals("home", map["defaultPlace"])
        assertEquals(
            mapOf("dumbbellsMaxKg" to 10, "hasMats" to true, "hasBench" to false, "hasBands" to true),
            map["homeEquipment"],
        )
        assertEquals(RemoteProfile.Complete(p), ProfileFirestoreMapper.fromMap("u1", map))
        val noDumbbells = profile.copy(homeEquipment = AvailableEquipment(null, false, false, true))
        val m2 = ProfileFirestoreMapper.toMap(noDumbbells)
        assertFalse((m2["homeEquipment"] as Map<*, *>).containsKey("dumbbellsMaxKg"))
        assertEquals(RemoteProfile.Complete(noDumbbells), ProfileFirestoreMapper.fromMap("u1", m2))
    }

    @Test fun gymIsWrittenAsItsToken() {
        assertEquals("gym", ProfileFirestoreMapper.toMap(profile)["defaultPlace"])
    }

    @Test fun missingHomeEquipmentIsNullAndOmitted() {
        val m = validMap()
        assertFalse(m.containsKey("homeEquipment"))
        assertEquals(null, (ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Complete).profile.homeEquipment)
    }

    @Test fun missingOrUnknownDefaultPlaceReadsAsGym() {
        for (bad in listOf(null, "beach", "HOME", 3)) {
            val m = validMap().apply { if (bad == null) remove("defaultPlace") else put("defaultPlace", bad) }
            val p = (ProfileFirestoreMapper.fromMap("u1", m) as RemoteProfile.Complete).profile
            assertEquals(Place.GYM, p.defaultPlace)
        }
    }
}
