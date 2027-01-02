package com.company.gymme.data.group

import android.util.Log
import com.company.gymme.data.profile.Clock
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.TrainingGroup
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject

/** The writes match firestore.rules exactly; see the rules before changing one. */
class FirestoreGroupRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val clock: Clock,
) : GroupRemoteDataSource {
    override suspend fun findMine(uid: String): TrainingGroup? = mapped {
        firestore.collection(GROUPS).whereArrayContains("members", uid).limit(1).get(Source.SERVER).await()
            .documents.firstNotNullOfOrNull { doc -> parse(doc.id) { GroupFirestoreMapper.groupFromMap(doc.id, doc.data.orEmpty()) } }
    }

    override suspend fun get(groupId: String): TrainingGroup? = mapped {
        val doc = group(groupId).get(Source.SERVER).await()
        if (!doc.exists()) null else parse(doc.id) { GroupFirestoreMapper.groupFromMap(doc.id, doc.data.orEmpty()) }
    }

    override suspend fun cards(groupId: String): Map<String, GroupCard> = mapped {
        toCards(group(groupId).collection(CARDS).get(Source.SERVER).await().documents.associate { it.id to it.data.orEmpty() })
    }

    override suspend fun groupIdOf(code: String): String? = mapped { invite(code).get(Source.SERVER).await().getString("groupId") }

    override suspend fun create(group: TrainingGroup, card: GroupCard, joined: GroupEvent) = write {
        set(group(group.id), GroupFirestoreMapper.createMap(group, joined.createdAt))
        group.inviteCode?.let { set(invite(it), mapOf("groupId" to group.id)) }
        set(card(group.id, joined.uid), GroupFirestoreMapper.cardToMap(card, clock.now()))
        set(event(group.id, joined.id), GroupFirestoreMapper.eventToMap(joined))
    }

    override suspend fun join(uid: String, groupId: String, code: String, card: GroupCard, joined: GroupEvent) = write {
        // I cannot read the group yet: arrayUnion appends me without knowing the others.
        update(group(groupId), mapOf("members" to FieldValue.arrayUnion(uid), "join" to mapOf("uid" to uid, "code" to code)))
        set(card(groupId, uid), GroupFirestoreMapper.cardToMap(card, clock.now()))
        set(event(groupId, joined.id), GroupFirestoreMapper.eventToMap(joined))
    }

    override suspend fun renewCode(group: TrainingGroup, code: String, expiresAt: Long) {
        write {
            update(group(group.id), GroupFirestoreMapper.inviteMap(code, expiresAt))
            set(invite(code), mapOf("groupId" to group.id))
        }
        forgetCode(group.inviteCode)
    }

    override suspend fun leave(uid: String, group: TrainingGroup) {
        val last = group.members == listOf(uid)
        if (last) forgetCode(group.inviteCode) // while I am still allowed to
        write {
            delete(card(group.id, uid))
            val without = mapOf("members" to FieldValue.arrayRemove(uid))
            // Kept empty rather than deleted: its id can then never be taken over to read the old activity.
            update(group(group.id), if (last) without + GroupFirestoreMapper.inviteMap(null, null) else without)
        }
    }

    override suspend fun remove(group: TrainingGroup, memberUid: String) {
        write {
            update(group(group.id), mapOf("members" to FieldValue.arrayRemove(memberUid)) + GroupFirestoreMapper.inviteMap(null, null))
            delete(card(group.id, memberUid))
        }
        forgetCode(group.inviteCode)
    }

    override suspend fun setChallenge(groupId: String, challenge: Challenge) = write {
        update(group(groupId), mapOf("challenge" to GroupFirestoreMapper.challengeMap(challenge)))
    }

    override suspend fun writeCard(groupId: String, uid: String, card: GroupCard) = write {
        set(card(groupId, uid), GroupFirestoreMapper.cardToMap(card, clock.now()))
    }

    override suspend fun post(groupId: String, event: GroupEvent) {
        val ref = event(groupId, event.id)
        try {
            write { set(ref, GroupFirestoreMapper.eventToMap(event)) }
        } catch (e: GroupDeniedException) {
            // Writing over an existing event is refused: it was sent before.
            if (!mapped { ref.get(Source.SERVER).await().exists() }) throw e
        }
    }

    override fun observeGroup(groupId: String): Flow<TrainingGroup?> = callbackFlow {
        val listener = group(groupId).addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            when {
                error != null -> close(map(error))
                snap == null || snap.metadata.isFromCache -> Unit
                !snap.exists() -> trySend(null)
                else -> parse(groupId) { GroupFirestoreMapper.groupFromMap(groupId, snap.data.orEmpty()) }?.let { trySend(it) }
            }
        }
        awaitClose { listener.remove() }
    }

    override fun observeCards(groupId: String): Flow<Map<String, GroupCard>> =
        observe(group(groupId).collection(CARDS)) { docs -> toCards(docs.toMap()) }

    override fun observeActivity(groupId: String, limit: Int): Flow<List<GroupEvent>> =
        observe(group(groupId).collection(ACTIVITY).orderBy("createdAt", Query.Direction.DESCENDING).limit(limit.toLong())) { docs ->
            docs.mapNotNull { (id, data) -> parse(id) { GroupFirestoreMapper.eventFromMap(id, data) } }
        }

    private fun <T> observe(query: Query, read: (List<Pair<String, Map<String, Any?>>>) -> T): Flow<T> = callbackFlow {
        val listener = query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            when {
                error != null -> close(map(error))
                snap == null || snap.metadata.isFromCache -> Unit
                else -> trySend(read(snap.documents.map { it.id to it.data.orEmpty() }))
            }
        }
        awaitClose { listener.remove() }
    }

    private fun toCards(docs: Map<String, Map<String, Any?>>): Map<String, GroupCard> = buildMap {
        docs.forEach { (uid, data) -> parse(uid) { GroupFirestoreMapper.cardFromMap(data) }?.let { put(uid, it) } }
    }

    private fun group(id: String) = firestore.collection(GROUPS).document(id)
    private fun card(groupId: String, uid: String) = group(groupId).collection(CARDS).document(uid)
    private fun event(groupId: String, id: String) = group(groupId).collection(ACTIVITY).document(id)
    private fun invite(code: String) = firestore.collection(INVITES).document(code)

    private inline fun <T> parse(id: String, read: () -> T): T? = try {
        read()
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Skipping malformed document $id", e)
        null
    }

    /**
     * Tidies up an old code. On its own and allowed to fail: the group document decides whether a code works, and a
     * refusal here must never stop somebody from being removed.
     */
    private suspend fun forgetCode(code: String?) {
        if (code == null) return
        try {
            withTimeoutOrNull(TIDY_TIMEOUT_MS) { write { delete(invite(code)) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete an old code", e)
        }
    }

    /** All or nothing. A transaction fails when offline, where a batch would be kept and sent much later. */
    private suspend fun write(block: Transaction.() -> Unit) {
        mapped { firestore.runTransaction<Unit> { it.block() }.await() }
    }

    private suspend fun <T> mapped(block: suspend () -> T): T = try {
        block()
    } catch (e: FirebaseFirestoreException) {
        throw map(e)
    }

    private fun map(e: FirebaseFirestoreException): Exception = when (e.code) {
        Code.PERMISSION_DENIED, Code.NOT_FOUND -> GroupDeniedException(e)
        Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> IOException(e)
        else -> e
    }

    private companion object {
        const val TAG = "GroupRemote"
        const val TIDY_TIMEOUT_MS = 5_000L
        const val GROUPS = "groups"
        const val INVITES = "groupInvites"
        const val CARDS = "cards"
        const val ACTIVITY = "activity"
    }
}
