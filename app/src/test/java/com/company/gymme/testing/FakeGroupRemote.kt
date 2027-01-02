package com.company.gymme.testing

import android.content.Context
import androidx.work.WorkManager
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.group.GroupDeniedException
import com.company.gymme.data.group.GroupRemoteDataSource
import com.company.gymme.data.group.GroupRepository
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.TrainingGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** A tiny group server shared by several phones; it refuses what the security rules refuse. */
class FakeGroupRemote(var now: () -> Long = { 0L }) : GroupRemoteDataSource {
    data class Server(
        val groups: Map<String, TrainingGroup> = emptyMap(),
        val cards: Map<String, Map<String, GroupCard>> = emptyMap(),
        val events: Map<String, List<GroupEvent>> = emptyMap(),
        val invites: Map<String, String> = emptyMap(),
    )

    val server = MutableStateFlow(Server())
    var error: Exception? = null
    /** Fails only the posts it returns true for. */
    var failPost: (GroupEvent) -> Boolean = { false }
    var beforePost: suspend () -> Unit = {}
    /** The next create or join works, but its answer is lost and the repeated attempt is refused. */
    var loseAnswer = false
    var reads = 0

    private fun read() { reads++; error?.let { throw it } }
    private fun need(ok: Boolean) { if (!ok) throw GroupDeniedException() }
    private fun change(block: (Server) -> Server) { error?.let { throw it }; server.value = block(server.value) }
    fun events(groupId: String) = server.value.events[groupId].orEmpty()

    override suspend fun findMine(uid: String): TrainingGroup? { read(); return server.value.groups.values.firstOrNull { uid in it.members } }
    override suspend fun get(groupId: String): TrainingGroup? { read(); return server.value.groups[groupId] ?: throw GroupDeniedException() }
    override suspend fun cards(groupId: String): Map<String, GroupCard> { read(); return server.value.cards[groupId].orEmpty() }
    override suspend fun groupIdOf(code: String): String? { read(); return server.value.invites[code] }

    private fun answer() { if (loseAnswer) { loseAnswer = false; throw GroupDeniedException() } }

    override suspend fun create(group: TrainingGroup, card: GroupCard, joined: GroupEvent) {
        doCreate(group, card, joined)
        answer()
    }

    private fun doCreate(group: TrainingGroup, card: GroupCard, joined: GroupEvent) = change { s ->
        need(group.inviteCode !in s.invites)
        s.copy(
            groups = s.groups + (group.id to group), cards = s.cards + (group.id to mapOf(joined.uid to card)),
            events = s.events + (group.id to listOf(joined)), invites = s.invites + (group.inviteCode!! to group.id),
        )
    }

    override suspend fun join(uid: String, groupId: String, code: String, card: GroupCard, joined: GroupEvent) {
        doJoin(uid, groupId, code, card, joined)
        answer()
    }

    private fun doJoin(uid: String, groupId: String, code: String, card: GroupCard, joined: GroupEvent) = change { s ->
        val g = s.groups[groupId] ?: throw GroupDeniedException()
        need(g.members.size < TrainingGroup.MAX_MEMBERS && uid !in g.members && g.inviteCode == code && g.inviteExpiresAt!! > now())
        s.copy(
            groups = s.groups + (groupId to g.copy(members = g.members + uid)),
            cards = s.cards + (groupId to s.cards[groupId].orEmpty() + (uid to card)),
            events = s.events + (groupId to s.events[groupId].orEmpty() + joined),
        )
    }

    override suspend fun renewCode(group: TrainingGroup, code: String, expiresAt: Long) = change { s ->
        s.copy(
            groups = s.groups + (group.id to s.groups.getValue(group.id).copy(inviteCode = code, inviteExpiresAt = expiresAt)),
            invites = s.invites.filterKeys { it != group.inviteCode } + (code to group.id),
        )
    }

    override suspend fun leave(uid: String, group: TrainingGroup) = change { s ->
        val left = s.groups.getValue(group.id).let { it.copy(members = it.members - uid) }
        s.copy(
            groups = if (left.members.isEmpty()) s.groups - group.id else s.groups + (group.id to left),
            cards = s.cards + (group.id to s.cards[group.id].orEmpty() - uid),
            invites = if (left.members.isEmpty()) s.invites.filterValues { it != group.id } else s.invites,
        )
    }

    override suspend fun remove(group: TrainingGroup, memberUid: String) = change { s ->
        val g = s.groups.getValue(group.id)
        s.copy(
            groups = s.groups + (group.id to g.copy(members = g.members - memberUid, inviteCode = null, inviteExpiresAt = null)),
            cards = s.cards + (group.id to s.cards[group.id].orEmpty() - memberUid),
            invites = s.invites.filterKeys { it != g.inviteCode },
        )
    }

    override suspend fun setChallenge(groupId: String, challenge: Challenge) =
        change { s -> s.copy(groups = s.groups + (groupId to s.groups.getValue(groupId).copy(challenge = challenge))) }

    override suspend fun writeCard(groupId: String, uid: String, card: GroupCard) = change { s ->
        need(uid in s.groups[groupId]?.members.orEmpty())
        s.copy(cards = s.cards + (groupId to s.cards[groupId].orEmpty() + (uid to card)))
    }

    override suspend fun post(groupId: String, event: GroupEvent) {
        beforePost()
        if (failPost(event)) throw IOException("offline")
        change { s ->
            need(event.uid in s.groups[groupId]?.members.orEmpty())
            val old = s.events[groupId].orEmpty()
            if (old.any { it.id == event.id }) s else s.copy(events = s.events + (groupId to old + event))
        }
    }

    override fun observeGroup(groupId: String): Flow<TrainingGroup?> = server.map { it.groups[groupId] }
    override fun observeCards(groupId: String): Flow<Map<String, GroupCard>> = server.map { it.cards[groupId].orEmpty() }
    override fun observeActivity(groupId: String, limit: Int): Flow<List<GroupEvent>> =
        server.map { s -> s.events[groupId].orEmpty().sortedByDescending { it.createdAt }.take(limit) }
}

private val counter = AtomicInteger()

/** A [GroupRepository] on [db]; WorkManager must already be initialised for tests. */
fun testGroups(
    db: GymDatabase,
    context: Context,
    remote: GroupRemoteDataSource = FakeGroupRemote(),
    clock: Clock = Clock { 1_000L },
    online: () -> Boolean = { true },
    codes: () -> String = { "ABC2" + "%02d".format(22 + counter.incrementAndGet() % 77).replace('0', 'Z').replace('1', 'Y') },
): GroupRepository {
    val scheduler = SyncScheduler(WorkManager.getInstance(context))
    val ids = IdGenerator { "id${counter.incrementAndGet()}" }
    return GroupRepository(
        db.groupDao(), db, remote,
        ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), scheduler, clock),
        WorkoutRepository(db.workoutDao(), db, FakeSessionRemote(), scheduler, clock, ids),
        ExerciseRepository(db.exerciseDao()) { "{}" },
        scheduler, { online() }, { codes() }, ids, clock,
    )
}
