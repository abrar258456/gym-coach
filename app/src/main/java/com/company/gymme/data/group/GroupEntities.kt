package com.company.gymme.data.group

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.ChallengeType
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.GroupEventType
import com.company.gymme.group.model.TrainingGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The group of the signed-in [uid] (one row). [members] is comma-separated. Sessions finished after [announcedUntil]
 * still have to be announced; [joinedWeek] is the Monday of the week I joined.
 */
@Entity(tableName = "training_group", primaryKeys = ["uid"])
data class TrainingGroupEntity(
    val uid: String,
    val groupId: String,
    val name: String,
    val members: String,
    val challengeType: String,
    val challengeTarget: Int,
    val inviteCode: String?,
    val inviteExpiresAt: Long?,
    val joinedWeek: String,
    val announcedUntil: Long,
)

/** A member's last downloaded card; [activeWeeks] is comma-separated. */
@Entity(tableName = "group_card", primaryKeys = ["groupId", "uid"])
data class GroupCardEntity(
    val groupId: String,
    val uid: String,
    val name: String,
    val streakWeeks: Int,
    val workoutsThisMonth: Int,
    val month: String,
    val prCount: Int,
    val weekStart: String,
    val weekDone: Int,
    val weekPlanned: Int,
    val activeWeeks: String,
    val joinedWeek: String,
)

/** The latest events of the feed; [params] is a JSON object. */
@Entity(tableName = "group_activity", primaryKeys = ["groupId", "id"])
data class GroupActivityEntity(
    val groupId: String,
    val id: String,
    val type: String,
    val uid: String,
    val params: String,
    val createdAt: Long,
)

@Dao
interface GroupDao {
    @Query("SELECT * FROM training_group WHERE uid = :uid") fun observeGroup(uid: String): Flow<TrainingGroupEntity?>
    @Query("SELECT * FROM training_group WHERE uid = :uid") suspend fun getGroup(uid: String): TrainingGroupEntity?
    @Upsert suspend fun upsertGroup(row: TrainingGroupEntity)
    @Query("DELETE FROM training_group WHERE uid = :uid") suspend fun deleteGroup(uid: String)

    @Query("SELECT * FROM group_card WHERE groupId = :groupId") fun observeCards(groupId: String): Flow<List<GroupCardEntity>>
    @Query("SELECT * FROM group_card WHERE groupId = :groupId") suspend fun getCards(groupId: String): List<GroupCardEntity>
    @Upsert suspend fun upsertCards(rows: List<GroupCardEntity>)
    @Query("DELETE FROM group_card WHERE groupId = :groupId") suspend fun deleteCards(groupId: String)

    @Query("SELECT * FROM group_activity WHERE groupId = :groupId ORDER BY createdAt DESC, id DESC")
    fun observeActivity(groupId: String): Flow<List<GroupActivityEntity>>
    @Query("SELECT COUNT(*) FROM group_activity WHERE groupId = :groupId AND uid = :uid AND type = :type AND createdAt >= :since")
    suspend fun countSince(groupId: String, uid: String, type: String, since: Long): Int
    @Query("SELECT COUNT(*) > 0 FROM group_activity WHERE groupId = :groupId AND id = :id") suspend fun hasActivity(groupId: String, id: String): Boolean
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertActivity(rows: List<GroupActivityEntity>)
    @Query("DELETE FROM group_activity WHERE groupId = :groupId") suspend fun deleteActivity(groupId: String)

    @Query("DELETE FROM training_group") suspend fun deleteAllGroups()
    @Query("DELETE FROM group_card") suspend fun deleteAllCards()
    @Query("DELETE FROM group_activity") suspend fun deleteAllActivity()
}

internal fun List<String>.toCsv() = joinToString(",")
internal fun String.fromCsv() = split(',').filter { it.isNotEmpty() }

val TrainingGroupEntity.memberList: List<String> get() = members.fromCsv()

fun TrainingGroupEntity.toDomain() = TrainingGroup(
    groupId, name, memberList, Challenge(ChallengeType.valueOf(challengeType), challengeTarget), inviteCode, inviteExpiresAt,
)

fun GroupCardEntity.toDomain() = GroupCard(
    name, streakWeeks, workoutsThisMonth, month, prCount, weekStart, weekDone, weekPlanned, activeWeeks.fromCsv(), joinedWeek,
)

fun GroupCard.toEntity(groupId: String, uid: String) = GroupCardEntity(
    groupId, uid, name, streakWeeks, workoutsThisMonth, month, prCount, weekStart, weekDone, weekPlanned, activeWeeks.toCsv(), joinedWeek,
)

fun GroupEvent.toEntity(groupId: String) = GroupActivityEntity(
    groupId, id, type.name, uid,
    JsonObject(params.mapValues { (_, v) -> if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString()) }).toString(),
    createdAt,
)

fun GroupActivityEntity.toDomain() = GroupEvent(
    id, GroupEventType.valueOf(type), uid,
    Json.parseToJsonElement(params).jsonObject.mapValues { (_, v) -> v.jsonPrimitive.let { if (it.isString) it.content else it.int } },
    createdAt,
)
