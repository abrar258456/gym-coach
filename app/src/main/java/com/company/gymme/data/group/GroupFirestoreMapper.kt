package com.company.gymme.data.group

import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.ChallengeType
import com.company.gymme.group.model.CheerKind
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.GroupEventType
import com.company.gymme.group.model.TrainingGroup
import com.google.firebase.Timestamp
import java.util.Date

/**
 * Group documents with exactly the keys firestore.rules allow. Every `...FromMap` throws [IllegalArgumentException]
 * on a malformed document: other people write them, so nothing is trusted.
 */
object GroupFirestoreMapper {
    private val MONTH = Regex("""\d{4}-\d{2}""")
    private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

    private val INT_PARAMS = mapOf(
        GroupEventType.WORKOUT_DONE to setOf("exercises", "minutes"),
        GroupEventType.CHALLENGE_SET to setOf("target"),
        GroupEventType.CHALLENGE_DONE to setOf("target"),
    )
    private val TEXT_PARAMS = mapOf(
        GroupEventType.RECORD to setOf("exerciseId"),
        GroupEventType.CHALLENGE_SET to setOf("challenge"),
        GroupEventType.CHALLENGE_DONE to setOf("challenge"),
        GroupEventType.CHEER to setOf("toUid", "kind"),
    )

    fun createMap(group: TrainingGroup, createdAt: Long): Map<String, Any?> = mapOf(
        "name" to group.name,
        "members" to group.members,
        "createdAt" to createdAt,
        "challenge" to challengeMap(group.challenge),
    ) + inviteMap(group.inviteCode, group.inviteExpiresAt)

    fun inviteMap(code: String?, expiresAt: Long?): Map<String, Any?> =
        mapOf("inviteCode" to code, "inviteExpiresAt" to expiresAt?.let { Timestamp(Date(it)) })

    fun challengeMap(c: Challenge): Map<String, Any> = mapOf("type" to c.type.name, "target" to c.target)

    fun groupFromMap(id: String, d: Map<String, Any?>): TrainingGroup {
        val members = (d["members"] as? List<*>).orEmpty().map { text(it, "member") }
        require(members.size in 1..TrainingGroup.MAX_MEMBERS) { "Bad members" }
        val challenge = d["challenge"] as? Map<*, *> ?: throw IllegalArgumentException("No challenge")
        return TrainingGroup(
            id = id,
            name = text(d["name"], "name").take(TrainingGroup.NAME_MAX),
            members = members,
            challenge = Challenge(ChallengeType.valueOf(text(challenge["type"], "type")), count(challenge["target"], "target").coerceAtLeast(1)),
            inviteCode = d["inviteCode"] as? String,
            inviteExpiresAt = (d["inviteExpiresAt"] as? Timestamp)?.toDate()?.time,
        )
    }

    fun cardToMap(c: GroupCard, updatedAt: Long): Map<String, Any> = mapOf(
        "name" to c.name,
        "streakWeeks" to c.streakWeeks,
        "workoutsThisMonth" to c.workoutsThisMonth,
        "month" to c.month,
        "prCount" to c.prCount,
        "weekStart" to c.weekStart,
        "weekDone" to c.weekDone,
        "weekPlanned" to c.weekPlanned,
        "activeWeeks" to c.activeWeeks,
        "joinedWeek" to c.joinedWeek,
        "updatedAt" to updatedAt,
    )

    fun cardFromMap(d: Map<String, Any?>) = GroupCard(
        name = (d["name"] as? String).orEmpty().take(60),
        streakWeeks = count(d["streakWeeks"], "streakWeeks"),
        workoutsThisMonth = count(d["workoutsThisMonth"], "workoutsThisMonth"),
        month = matching(d["month"], MONTH, "month"),
        prCount = count(d["prCount"], "prCount"),
        weekStart = matching(d["weekStart"], DAY, "weekStart"),
        weekDone = count(d["weekDone"], "weekDone"),
        weekPlanned = count(d["weekPlanned"], "weekPlanned").coerceAtLeast(1),
        activeWeeks = (d["activeWeeks"] as? List<*>).orEmpty().map { matching(it, DAY, "activeWeeks") },
        joinedWeek = matching(d["joinedWeek"], DAY, "joinedWeek"),
    )

    fun eventToMap(e: GroupEvent): Map<String, Any> =
        mapOf("type" to e.type.name, "uid" to e.uid, "params" to e.params, "createdAt" to e.createdAt)

    fun eventFromMap(id: String, d: Map<String, Any?>): GroupEvent {
        val type = GroupEventType.valueOf(text(d["type"], "type"))
        val raw = d["params"] as? Map<*, *> ?: emptyMap<String, Any>()
        val params: Map<String, Any> = INT_PARAMS[type].orEmpty().associateWith { count(raw[it], it) } +
            TEXT_PARAMS[type].orEmpty().associateWith { text(raw[it], it) }
        params["kind"]?.let { CheerKind.valueOf(it as String) }
        params["challenge"]?.let { ChallengeType.valueOf(it as String) }
        val createdAt = (d["createdAt"] as? Number)?.toLong() ?: throw IllegalArgumentException("No createdAt")
        return GroupEvent(id, type, text(d["uid"], "uid"), params, createdAt)
    }

    private fun text(v: Any?, what: String): String =
        (v as? String)?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("Bad $what")

    private fun count(v: Any?, what: String): Int {
        val n = (v as? Number)?.toLong() ?: throw IllegalArgumentException("Bad $what")
        require(n in 0..1_000_000) { "Bad $what" }
        return n.toInt()
    }

    private fun matching(v: Any?, pattern: Regex, what: String): String =
        text(v, what).also { require(pattern.matches(it)) { "Bad $what" } }
}
