package com.company.gymme.data.group

import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.TrainingGroup
import kotlinx.coroutines.flow.Flow

/** The security rules refused the request, or the document is gone. */
class GroupDeniedException(cause: Throwable? = null) : Exception(cause?.message, cause)

/**
 * Groups in Firestore. Calls throw [GroupDeniedException] when refused and
 * an IOException when the server cannot be reached; a write that failed is not sent later.
 */
interface GroupRemoteDataSource {
    /** The group [uid] is in, or null. */
    suspend fun findMine(uid: String): TrainingGroup?

    /** Null when it no longer exists. */
    suspend fun get(groupId: String): TrainingGroup?
    suspend fun cards(groupId: String): Map<String, GroupCard>

    /** The group a code belongs to, or null for an unknown code. The code may no longer work. */
    suspend fun groupIdOf(code: String): String?

    /** Each of these is all or nothing. */
    suspend fun create(group: TrainingGroup, card: GroupCard, joined: GroupEvent)
    suspend fun join(uid: String, groupId: String, code: String, card: GroupCard, joined: GroupEvent)
    suspend fun renewCode(group: TrainingGroup, code: String, expiresAt: Long)
    /** The last member leaves an empty group behind, which nobody can open or join. */
    suspend fun leave(uid: String, group: TrainingGroup)
    suspend fun remove(group: TrainingGroup, memberUid: String)

    suspend fun setChallenge(groupId: String, challenge: Challenge)
    suspend fun writeCard(groupId: String, uid: String, card: GroupCard)

    /** An event already stored under this id counts as success. */
    suspend fun post(groupId: String, event: GroupEvent)

    /** Live data from the server only (never the local cache). Malformed documents are skipped. */
    fun observeGroup(groupId: String): Flow<TrainingGroup?>
    fun observeCards(groupId: String): Flow<Map<String, GroupCard>>
    fun observeActivity(groupId: String, limit: Int): Flow<List<GroupEvent>>
}
