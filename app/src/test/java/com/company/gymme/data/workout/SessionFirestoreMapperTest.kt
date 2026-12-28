package com.company.gymme.data.workout

import com.company.gymme.profile.model.Place
import com.company.gymme.testing.sampleSession
import com.company.gymme.workout.model.SessionExercise
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class SessionFirestoreMapperTest {
    private val paris = ZoneId.of("Europe/Paris")

    @Test fun roundTrip() {
        // 23:30 in Paris on 2026-10-28 is 21:30 UTC, which is already the 29th in UTC+3.
        val started = Instant.parse("2026-10-28T21:30:00Z").toEpochMilli()
        val finished = started + 3_600_000
        val session = sampleSession().copy(startedAt = started, finishedAt = finished, updatedAt = finished)
        val map = SessionFirestoreMapper.toMap(session, paris)
        assertThat(map["date"]).isEqualTo("2026-10-28")
        assertThat(SessionFirestoreMapper.toMap(session, ZoneId.of("Asia/Riyadh"))["date"]).isEqualTo("2026-10-29")
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map)).isEqualTo(session)
    }

    @Test fun nullOptionalFieldsKept() {
        val base = sampleSession()
        val session = base.copy(
            planDayId = null,
            sets = listOf(base.sets.first().copy(weightKg = null, reps = null, durationSec = null)),
        )
        val map = SessionFirestoreMapper.toMap(session, paris)
        assertThat(map).containsKey("planDayId")
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map)).isEqualTo(session)
    }

    @Test fun readsLongOrDoubleNumbers() {
        val map = SessionFirestoreMapper.toMap(sampleSession(), paris).toMutableMap()
        map["startedAt"] = 1_000.0
        map["finishedAt"] = 2_000
        @Suppress("UNCHECKED_CAST")
        map["sets"] = (map["sets"] as List<Map<String, Any?>>).map {
            it + mapOf("reps" to 10.0, "weightKg" to 20L, "loggedAt" to 1_500.0)
        }
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map)).isEqualTo(sampleSession())
    }

    @Test fun rejectsUnknownEffort() {
        val map = SessionFirestoreMapper.toMap(sampleSession(), paris).toMutableMap()
        @Suppress("UNCHECKED_CAST")
        map["sets"] = (map["sets"] as List<Map<String, Any?>>).map { it + ("effort" to "TERRIBLE") }
        assertThrows(IllegalArgumentException::class.java) { SessionFirestoreMapper.fromMap("u1", "s1", map) }
    }

    @Test fun rejectsMissingField() {
        val map = SessionFirestoreMapper.toMap(sampleSession(), paris) - "startedAt"
        assertThrows(IllegalArgumentException::class.java) { SessionFirestoreMapper.fromMap("u1", "s1", map) }
    }

    @Test fun targetsRoundTrip() {
        val base = sampleSession()
        val session = base.copy(
            exercises = base.exercises.mapIndexed { i, e ->
                if (i == 0) e.copy(targetSets = 3, targetReps = "8-12", restSec = 90) else e
            },
        )
        val map = SessionFirestoreMapper.toMap(session, paris)
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map)).isEqualTo(session)
    }

    @Test fun missingTargetsAreNull() {
        val map = SessionFirestoreMapper.toMap(sampleSession(), paris)
        @Suppress("UNCHECKED_CAST")
        val exercises = (map["exercises"] as List<Map<String, Any?>>).map { it - "targetSets" - "targetReps" - "restSec" }
        val read = SessionFirestoreMapper.fromMap("u1", "s1", map + ("exercises" to exercises))
        assertThat(read.exercises.map { Triple(it.targetSets, it.targetReps, it.restSec) }.toSet())
            .containsExactly(Triple(null, null, null))
    }

    @Test fun manualSessionRoundTrip() {
        val session = sampleSession().copy(planDayId = null, manualFinishAt = 2_000)
        val map = SessionFirestoreMapper.toMap(session, paris)
        assertThat(map["manual"]).isEqualTo(true)
        val back = SessionFirestoreMapper.fromMap("u1", "s1", map)
        assertThat(back.manual).isTrue()
        assertThat(back.manualFinishAt).isEqualTo(back.finishedAt)
        assertThat(back).isEqualTo(session)
    }

    @Test fun documentWithoutManualOrFalseIsNotManual() {
        val map = SessionFirestoreMapper.toMap(sampleSession(), paris)
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map).manual).isFalse()
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map + ("manual" to false)).manual).isFalse()
    }

    @Test fun liveSessionMapHasNoManualKey() {
        assertThat(SessionFirestoreMapper.toMap(sampleSession(), paris)).doesNotContainKey("manual")
    }

    @Test fun placeRoundTripsAsItsToken() {
        val home = sampleSession().copy(place = Place.HOME)
        val map = SessionFirestoreMapper.toMap(home, paris)
        assertThat(map["place"]).isEqualTo("home")
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", map)).isEqualTo(home)
        assertThat(SessionFirestoreMapper.toMap(sampleSession(), paris)["place"]).isEqualTo("gym")
    }

    @Test fun missingOrUnknownPlaceReadsAsGym() {
        val home = SessionFirestoreMapper.toMap(sampleSession().copy(place = Place.HOME), paris)
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", home - "place").place).isEqualTo(Place.GYM)
        assertThat(SessionFirestoreMapper.fromMap("u1", "s1", home + ("place" to "park")).place).isEqualTo(Place.GYM)
    }
}
