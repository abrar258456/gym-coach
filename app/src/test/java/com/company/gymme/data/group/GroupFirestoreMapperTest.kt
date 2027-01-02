package com.company.gymme.data.group

import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.ChallengeType
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.GroupEventType
import com.company.gymme.group.model.TrainingGroup
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class GroupFirestoreMapperTest {
    private val m = GroupFirestoreMapper
    private val group = TrainingGroup("g", "Team", listOf("a", "b"), Challenge(ChallengeType.STREAK, 4), "ABC234", 5_000)
    private val card = GroupCard("A", 2, 5, "2026-12", 3, "2026-12-28", 1, 3, listOf("2026-12-28"), "2026-12-21")

    /** Firestore gives every whole number back as a Long. */
    private fun Map<String, Any?>.stored(): Map<String, Any?> = mapValues { (_, v) ->
        when (v) {
            is Int -> v.toLong()
            is Map<*, *> -> @Suppress("UNCHECKED_CAST") (v as Map<String, Any?>).stored()
            else -> v
        }
    }

    @Test fun documentsHaveExactlyTheKeysTheRulesAllow() {
        assertThat(m.createMap(group, 1).keys).containsExactly("name", "members", "createdAt", "inviteCode", "inviteExpiresAt", "challenge")
        assertThat(m.cardToMap(card, 1).keys).containsExactly(
            "name", "streakWeeks", "workoutsThisMonth", "month", "prCount", "weekStart", "weekDone", "weekPlanned", "activeWeeks", "joinedWeek", "updatedAt",
        )
        assertThat(m.inviteMap(null, null)).containsExactly("inviteCode", null, "inviteExpiresAt", null)
    }

    @Test fun roundTrips() {
        assertThat(m.groupFromMap("g", m.createMap(group, 1).stored())).isEqualTo(group)
        assertThat(m.cardFromMap(m.cardToMap(card, 1).stored())).isEqualTo(card)
        listOf(
            GroupEvent("1", GroupEventType.JOINED, "a", emptyMap(), 9),
            GroupEvent("2", GroupEventType.WORKOUT_DONE, "a", mapOf("exercises" to 5, "minutes" to 40), 9),
            GroupEvent("3", GroupEventType.RECORD, "a", mapOf("exerciseId" to "bench"), 9),
            GroupEvent("4", GroupEventType.CHALLENGE_SET, "a", mapOf("challenge" to "TOGETHER", "target" to 20), 9),
            GroupEvent("5", GroupEventType.CHEER, "a", mapOf("toUid" to "b", "kind" to "FIRE"), 9),
        ).forEach {
            assertThat(m.eventFromMap(it.id, m.eventToMap(it).stored())).isEqualTo(it)
            assertThat(it.toEntity("g").toDomain()).isEqualTo(it)
        }
        assertThat(card.toEntity("g", "a").toDomain()).isEqualTo(card)
    }

    @Test fun malformedDocumentsAreRefused() {
        val event = m.eventToMap(GroupEvent("5", GroupEventType.CHEER, "a", mapOf("toUid" to "b", "kind" to "FIRE"), 9))
        listOf(
            { m.groupFromMap("g", m.createMap(group, 1) - "members") },
            { m.groupFromMap("g", m.createMap(group, 1) + ("challenge" to mapOf("type" to "RUN", "target" to 3L))) },
            { m.cardFromMap(m.cardToMap(card, 1) + ("weekStart" to "soon")) },
            { m.cardFromMap(m.cardToMap(card, 1) + ("prCount" to -1L)) },
            { m.eventFromMap("5", event + ("params" to mapOf("toUid" to "b", "kind" to "BOO"))) },
            { m.eventFromMap("5", event + ("type" to "OTHER")) },
        ).forEach { read -> assertThrows(IllegalArgumentException::class.java) { read() } }
    }
}
