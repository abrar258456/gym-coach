package com.company.gymme.data.group

import android.util.Log
import androidx.room.withTransaction
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.CheerKind
import com.company.gymme.group.model.GroupCard
import com.company.gymme.group.model.GroupCodes
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.GroupEventType
import com.company.gymme.group.model.GroupStats
import com.company.gymme.group.model.TrainingGroup
import com.company.gymme.gym.add.NetworkStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** A fresh random invite code. */
fun interface GroupCodeGenerator {
    fun next(): String
}

enum class GroupResult { DONE, OFFLINE, FAILED, UNKNOWN_CODE, CODE_NOT_VALID, ALREADY_IN_GROUP, CHEER_LIMIT }

/** My group with its members' cards and latest events, as last downloaded. */
data class GroupSnapshot(val group: TrainingGroup, val cards: Map<String, GroupCard>, val activity: List<GroupEvent>)

/**
 * The group of the signed-in user. Screens read Room only. Joining, leaving, cheering and changing the challenge need
 * the network and are never queued; sessions are announced by the sync ([publish]), so they survive being offline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class GroupRepository @Inject constructor(
    private val dao: GroupDao,
    private val db: GymDatabase,
    private val remote: GroupRemoteDataSource,
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository,
    private val syncScheduler: SyncScheduler,
    private val network: NetworkStatus,
    private val codes: GroupCodeGenerator,
    private val ids: IdGenerator,
    private val clock: Clock,
) {
    /** Who was last refreshed, and when. */
    @Volatile private var lastRefresh: Pair<String, Long>? = null

    /** Null while I am in no group (as far as this phone knows). */
    fun observe(uid: String): Flow<GroupSnapshot?> = dao.observeGroup(uid).flatMapLatest { row ->
        if (row == null) {
            flowOf(null)
        } else {
            val group = row.toDomain()
            combine(dao.observeCards(group.id), dao.observeActivity(group.id)) { cards, events ->
                GroupSnapshot(
                    group,
                    cards.filter { it.uid in group.members }.associate { it.uid to it.toDomain() },
                    events.map { it.toDomain() },
                )
            }
        }
    }

    suspend fun create(uid: String, name: String): GroupResult = online("create") {
        val clean = name.trim().take(TrainingGroup.NAME_MAX)
        if (clean.isEmpty()) return@online GroupResult.FAILED
        if (current(uid) != null) return@online GroupResult.ALREADY_IN_GROUP
        restoreHistory(uid)
        val joinedWeek = GroupStats.weekOf(today())
        val card = myCard(uid, joinedWeek) ?: return@online GroupResult.FAILED
        withNewCode { code ->
            val group = TrainingGroup(ids.newId(), clean, listOf(uid), Challenge.DEFAULT, code, clock.now() + CODE_VALIDITY_MS)
            try {
                remote.create(group, card, joinedEvent(uid))
            } catch (e: GroupDeniedException) {
                // A taken code, or a second attempt after the answer to the first one was lost: then I have my group.
                if (current(uid) != null) return@withNewCode
                throw e
            }
            store(uid, group, mapOf(uid to card), joinedWeek)
        }
    }

    /** A refused join means the code expired, was replaced, or the group is full: the rules do not say which. */
    suspend fun join(uid: String, rawCode: String): GroupResult {
        val code = GroupCodes.normalize(rawCode) ?: return GroupResult.UNKNOWN_CODE
        return online("join") {
            if (current(uid) != null) return@online GroupResult.ALREADY_IN_GROUP
            val groupId = remote.groupIdOf(code) ?: return@online GroupResult.UNKNOWN_CODE
            restoreHistory(uid)
            val joinedWeek = GroupStats.weekOf(today())
            val card = myCard(uid, joinedWeek) ?: return@online GroupResult.FAILED
            try {
                remote.join(uid, groupId, code, card, joinedEvent(uid))
            } catch (e: GroupDeniedException) {
                // Refused too when a first attempt worked but its answer was lost: then I am in.
                return@online if (current(uid) != null) GroupResult.DONE else GroupResult.CODE_NOT_VALID
            }
            val group = remote.get(groupId) ?: return@online GroupResult.FAILED
            val cards = remote.cards(groupId) + (uid to card)
            store(uid, group, cards, joinedWeek)
            announceQuietly(uid, group, cards)
            GroupResult.DONE
        }
    }

    /** Replaces the invite code with a new one, valid for two days. */
    suspend fun renewCode(uid: String): GroupResult = inGroup("renew code", uid) { group ->
        withNewCode { code ->
            val expiresAt = clock.now() + CODE_VALIDITY_MS
            remote.renewCode(group, code, expiresAt)
            applyGroup(uid, group.id, group.copy(inviteCode = code, inviteExpiresAt = expiresAt))
        }
    }

    suspend fun leave(uid: String): GroupResult = inGroup("leave", uid) { group ->
        remote.leave(uid, group)
        clear(uid, group.id)
        GroupResult.DONE
    }

    /** Only the leader may; the invite code is cancelled too. */
    suspend fun remove(uid: String, memberUid: String): GroupResult = inGroup("remove", uid) { group ->
        if (group.leader != uid || memberUid == uid) return@inGroup GroupResult.FAILED
        if (memberUid in group.members) remote.remove(group, memberUid)
        val left = group.copy(members = group.members - memberUid, inviteCode = null, inviteExpiresAt = null)
        applyGroup(uid, group.id, left)
        announceQuietly(uid, left)
        GroupResult.DONE
    }

    suspend fun setChallenge(uid: String, challenge: Challenge): GroupResult = inGroup("challenge", uid) { group ->
        if (challenge.target !in Challenge.presets(challenge.type)) return@inGroup GroupResult.FAILED
        if (challenge == group.challenge) return@inGroup GroupResult.DONE
        remote.setChallenge(group.id, challenge)
        val changed = group.copy(challenge = challenge)
        applyGroup(uid, group.id, changed)
        remote.post(group.id, event(uid, GroupEventType.CHALLENGE_SET, challenge.params()))
        announceQuietly(uid, changed)
        GroupResult.DONE
    }

    suspend fun cheer(uid: String, toUid: String, kind: CheerKind): GroupResult = online("cheer") {
        val row = dao.getGroup(uid) ?: return@online GroupResult.FAILED
        val dayStart = today().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (dao.countSince(row.groupId, uid, GroupEventType.CHEER.name, dayStart) >= CHEERS_PER_DAY) return@online GroupResult.CHEER_LIMIT
        val event = event(uid, GroupEventType.CHEER, mapOf("toUid" to toUid, "kind" to kind.name))
        remote.post(row.groupId, event)
        showNow(uid, row.groupId, event)
        GroupResult.DONE
    }

    /** Downloads the group once: finds it after a reinstall, and forgets it when I am no longer in it. */
    suspend fun refresh(uid: String): GroupResult = online("refresh") {
        val group = current(uid) ?: return@online GroupResult.DONE
        val cards = remote.cards(group.id)
        applyCards(uid, group.id, cards)
        lastRefresh = uid to clock.now()
        announceQuietly(uid, group, cards)
        if (hasUnsent(uid)) syncScheduler.syncNow()
        GroupResult.DONE
    }

    /** For Home: [refresh], at most every [REFRESH_EVERY_MS], and only when this phone knows a group. */
    suspend fun refreshIfOld(uid: String) {
        val age = lastRefresh?.takeIf { it.first == uid }?.let { clock.now() - it.second }
        if (age != null && age in 0 until REFRESH_EVERY_MS) return
        if (dao.getGroup(uid) != null) refresh(uid)
    }

    /** Whether the group does not know my latest sessions or figures yet. */
    suspend fun hasUnsent(uid: String): Boolean {
        val row = dao.getGroup(uid) ?: return false
        if (!workouts.hasPulled(uid)) return false
        if (workouts.observeFinished(uid).first().any { !it.manual && (it.finishedAt ?: 0) > row.announcedUntil }) return true
        val card = myCard(uid, row.joinedWeek) ?: return false
        return card != storedCard(uid, row.groupId)
    }

    /** Keeps Room up to date with the server until cancelled. Ends quietly when I leave or am removed. */
    suspend fun follow(uid: String) {
        dao.observeGroup(uid).map { it?.groupId }.distinctUntilChanged().collectLatest { groupId ->
            if (groupId == null) return@collectLatest
            coroutineScope {
                launch { listening("group", { clear(uid, groupId) }) { remote.observeGroup(groupId).collect { applyGroup(uid, groupId, it) } } }
                launch { listening("cards") { remote.observeCards(groupId).collect { applyCards(uid, groupId, it) } } }
                launch { listening("activity") { remote.observeActivity(groupId, FEED_SIZE).collect { applyActivity(uid, groupId, it) } } }
            }
        }
    }

    /**
     * Sends my new sessions and my card, then says so when the challenge is reached. Does nothing (and reads nothing)
     * when nothing changed. Throws when it has to be tried again.
     */
    suspend fun publish(uid: String) {
        val row = dao.getGroup(uid) ?: return
        // Without my history (after a reinstall) the card would be all zeros and replace the real one. The next
        // [refresh] after the history is restored asks for a sync again.
        if (!workouts.hasPulled(uid)) return
        val card = myCard(uid, row.joinedWeek) ?: return
        val sessions = workouts.observeFinished(uid).first()
        val news = GroupStats.announcements(uid, sessions, library(), row.announcedUntil)
        val published = storedCard(uid, row.groupId)
        if (news.isEmpty() && card == published) return
        try {
            // One session at a time, so that a long backlog continues where it stopped.
            news.groupBy { it.createdAt }.toSortedMap().forEach { (finishedAt, events) ->
                events.forEach { remote.post(row.groupId, it) }
                db.withTransaction { dao.getGroup(uid)?.takeIf { it.groupId == row.groupId }?.let { dao.upsertGroup(it.copy(announcedUntil = finishedAt)) } }
            }
            // Signing out clears the group first, then the sessions: a card computed in between must not be sent.
            if (dao.getGroup(uid)?.groupId != row.groupId) return
            remote.writeCard(row.groupId, uid, card)
            val group = remote.get(row.groupId)
            applyGroup(uid, row.groupId, group)
            if (group == null) return
            val cards = remote.cards(row.groupId) + (uid to card)
            // Before storing my card: if this fails, the card still differs and all of it is tried again.
            announceIfReached(uid, group, cards)
            applyCards(uid, row.groupId, cards)
        } catch (e: GroupDeniedException) {
            // Refused: check whether I am still a member, and forget the group if not.
            Log.w(TAG, "Publishing was refused", e)
            current(uid)
        }
    }

    suspend fun clearLocal() = db.withTransaction {
        dao.deleteAllGroups()
        dao.deleteAllCards()
        dao.deleteAllActivity()
    }

    /** After an action that succeeded: the news must not turn it into a failure. */
    private suspend fun announceQuietly(uid: String, group: TrainingGroup, cards: Map<String, GroupCard>? = null) {
        try {
            withTimeoutOrNull(QUIET_TIMEOUT_MS) { announceIfReached(uid, group, cards ?: remote.cards(group.id)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not say that the challenge is reached", e)
        }
    }

    private suspend fun announceIfReached(uid: String, group: TrainingGroup, allCards: Map<String, GroupCard>) {
        if (group.members.size < 2) return
        val cards = allCards.filterKeys { it in group.members }.values
        if (!GroupStats.progress(group.challenge, cards, group.members.size, today()).reached) return
        val id = GroupStats.doneId(group.challenge, cards, today())
        if (dao.hasActivity(group.id, id)) return
        val event = GroupEvent(id, GroupEventType.CHALLENGE_DONE, uid, group.challenge.params(), clock.now())
        remote.post(group.id, event)
        showNow(uid, group.id, event)
    }

    /** Shown at once; the live feed replaces it with the same event. */
    private suspend fun showNow(uid: String, groupId: String, event: GroupEvent) = db.withTransaction {
        if (dao.getGroup(uid)?.groupId == groupId) dao.insertActivity(listOf(event.toEntity(groupId)))
    }

    private suspend fun storedCard(uid: String, groupId: String) = dao.getCards(groupId).firstOrNull { it.uid == uid }?.toDomain()

    /** My card needs my whole history. */
    private suspend fun restoreHistory(uid: String) = try {
        workouts.pullOnce(uid)
    } catch (e: FirebaseFirestoreException) {
        throw if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) IOException(e) else e
    }

    /** My group as the server knows it, stored in Room; null (and nothing stored) when I am in none. */
    private suspend fun current(uid: String): TrainingGroup? {
        val row = dao.getGroup(uid)
        if (row != null) {
            val group = try {
                remote.get(row.groupId)
            } catch (e: GroupDeniedException) {
                null
            }
            applyGroup(uid, row.groupId, group)
            if (group != null && uid in group.members) return group
        }
        val found = remote.findMine(uid) ?: return null
        val cards = remote.cards(found.id)
        store(uid, found, cards, cards[uid]?.joinedWeek ?: GroupStats.weekOf(today()))
        return found
    }

    private suspend fun store(uid: String, group: TrainingGroup, cards: Map<String, GroupCard>, joinedWeek: String) {
        db.withTransaction {
            dao.getGroup(uid)?.takeIf { it.groupId != group.id }?.let { clear(uid, it.groupId) }
            dao.upsertGroup(group.toRow(uid, joinedWeek, announcedUntil = clock.now()))
            dao.deleteCards(group.id)
            dao.upsertCards(cards.map { (id, card) -> card.toEntity(group.id, id) })
        }
        syncScheduler.syncNow()
    }

    private suspend fun applyGroup(uid: String, groupId: String, group: TrainingGroup?) = db.withTransaction {
        val row = dao.getGroup(uid)?.takeIf { it.groupId == groupId } ?: return@withTransaction
        if (group == null || uid !in group.members) clear(uid, groupId)
        else dao.upsertGroup(group.toRow(uid, row.joinedWeek, row.announcedUntil))
    }

    private suspend fun applyCards(uid: String, groupId: String, cards: Map<String, GroupCard>) = db.withTransaction {
        if (dao.getGroup(uid)?.groupId != groupId) return@withTransaction
        dao.deleteCards(groupId)
        dao.upsertCards(cards.map { (id, card) -> card.toEntity(groupId, id) })
    }

    private suspend fun applyActivity(uid: String, groupId: String, events: List<GroupEvent>) = db.withTransaction {
        if (dao.getGroup(uid)?.groupId != groupId) return@withTransaction
        dao.deleteActivity(groupId)
        dao.insertActivity(events.map { it.toEntity(groupId) })
    }

    private suspend fun clear(uid: String, groupId: String) = db.withTransaction {
        if (dao.getGroup(uid)?.groupId == groupId) dao.deleteGroup(uid)
        dao.deleteCards(groupId)
        dao.deleteActivity(groupId)
    }

    private suspend fun myCard(uid: String, joinedWeek: String): GroupCard? {
        val profile = profiles.getLocal(uid) ?: return null
        return GroupStats.card(
            profile.name, workouts.observeFinished(uid).first(), library(), profile.trainingDays.size, joinedWeek, today(), ZoneId.systemDefault(),
        )
    }

    private suspend fun library() = exercises.observeAll().first().associateBy { it.id }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun event(uid: String, type: GroupEventType, params: Map<String, Any>) = GroupEvent(ids.newId(), type, uid, params, clock.now())

    private fun joinedEvent(uid: String) = event(uid, GroupEventType.JOINED, emptyMap())

    private fun Challenge.params() = mapOf("challenge" to type.name, "target" to target)

    private fun TrainingGroup.toRow(uid: String, joinedWeek: String, announcedUntil: Long) = TrainingGroupEntity(
        uid, id, name, members.toCsv(), challenge.type.name, challenge.target, inviteCode, inviteExpiresAt, joinedWeek, announcedUntil,
    )

    /** Tries a few codes: one that is already taken is refused by the rules. */
    private suspend fun withNewCode(use: suspend (String) -> Unit): GroupResult {
        repeat(CODE_ATTEMPTS) { attempt ->
            val code = codes.next()
            if (remote.groupIdOf(code) != null) return@repeat
            try {
                use(code)
                return GroupResult.DONE
            } catch (e: GroupDeniedException) {
                if (attempt == CODE_ATTEMPTS - 1) throw e
            }
        }
        return GroupResult.FAILED
    }

    private suspend fun inGroup(what: String, uid: String, block: suspend (TrainingGroup) -> GroupResult): GroupResult =
        online(what) { current(uid)?.let { block(it) } ?: GroupResult.FAILED }

    private suspend fun online(what: String, block: suspend () -> GroupResult): GroupResult {
        if (!network.hasValidatedNetwork()) return GroupResult.OFFLINE
        return try {
            withTimeout(TIMEOUT_MS) { block() }
        } catch (e: TimeoutCancellationException) {
            GroupResult.OFFLINE
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            GroupResult.OFFLINE
        } catch (e: Exception) {
            Log.w(TAG, "Group $what failed", e)
            GroupResult.FAILED
        }
    }

    private suspend fun listening(what: String, onDenied: suspend () -> Unit = {}, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: GroupDeniedException) {
            onDenied()
        } catch (e: Exception) {
            Log.w(TAG, "Listening to $what stopped", e)
        }
    }

    private companion object {
        const val TAG = "GroupRepository"
        const val FEED_SIZE = 50
        const val CODE_ATTEMPTS = 3
        const val CHEERS_PER_DAY = 10
        const val TIMEOUT_MS = 20_000L
        const val QUIET_TIMEOUT_MS = 5_000L
        const val REFRESH_EVERY_MS = 15 * 60 * 1000L

        /** The rules allow 48 h of server time; the phone's clock may run a little ahead. */
        const val CODE_VALIDITY_MS = 47 * 60 * 60 * 1000L
    }
}
