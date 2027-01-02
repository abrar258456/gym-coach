package com.company.gymme.data.group

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.ChallengeType
import com.company.gymme.group.model.CheerKind
import com.company.gymme.group.model.GroupEventType
import com.company.gymme.group.toView
import com.company.gymme.testing.FakeGroupRemote
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.testing.testGroups
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

/** Two phones ("a" and "b") on one fake server. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class GroupRepositoryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private var now = LocalDate.of(2026, 12, 30).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val server = FakeGroupRemote { now }
    private var online = true
    private var nextCode = 2
    private lateinit var dbA: GymDatabase
    private lateinit var dbB: GymDatabase
    private lateinit var a: GroupRepository
    private lateinit var b: GroupRepository

    private fun db() = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).allowMainThreadQueries().build()
    private fun phone(db: GymDatabase) = testGroups(db, context, server, { now }, { online }) { "ABCDE${nextCode++}" }

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        dbA = db(); dbB = db(); a = phone(dbA); b = phone(dbB)
        runBlocking {
            dbA.profileDao().upsert(sampleProfile("a").copy(name = "Ana").toEntity(SyncState.SYNCED))
            dbB.profileDao().upsert(sampleProfile("b").copy(name = "Ben").toEntity(SyncState.SYNCED))
        }
    }

    @After fun tearDown() { dbA.close(); dbB.close() }

    private suspend fun GroupRepository.mine(uid: String) = observe(uid).first()
    private suspend fun together(): String {
        assertThat(a.create("a", " Team ")).isEqualTo(GroupResult.DONE)
        assertThat(b.join("b", a.mine("a")!!.group.inviteCode!!.lowercase())).isEqualTo(GroupResult.DONE)
        return a.mine("a")!!.group.id
    }
    private suspend fun train(db: GymDatabase, uid: String, id: String) = db.seed(
        sampleSession(id, uid, finishedAt = now).let { it.copy(startedAt = now - 1_800_000) },
    )

    @Test fun createThenJoinShowsBothMembers() = runBlocking<Unit> {
        together()
        val seen = b.mine("b")!!
        assertThat(seen.group.name).isEqualTo("Team")
        assertThat(seen.group.members).containsExactly("a", "b").inOrder()
        assertThat(seen.cards.mapValues { it.value.name }).containsExactly("a", "Ana", "b", "Ben")
        val view = seen.toView("b", emptyMap(), now)
        assertThat(view.iAmLeader).isFalse()
        assertThat(view.members.single { it.me }.name).isEqualTo("Ben")
    }

    @Test fun badCodesAreExplained() = runBlocking<Unit> {
        a.create("a", "Team")
        val code = a.mine("a")!!.group.inviteCode!!
        assertThat(b.join("b", "12")).isEqualTo(GroupResult.UNKNOWN_CODE)
        assertThat(b.join("b", "ZZZZZZ")).isEqualTo(GroupResult.UNKNOWN_CODE)
        now += 48 * 60 * 60 * 1000L
        assertThat(b.join("b", code)).isEqualTo(GroupResult.CODE_NOT_VALID)
        assertThat(a.renewCode("a")).isEqualTo(GroupResult.DONE)
        assertThat(b.join("b", code)).isEqualTo(GroupResult.UNKNOWN_CODE)
        assertThat(b.join("b", a.mine("a")!!.group.inviteCode!!)).isEqualTo(GroupResult.DONE)
        assertThat(b.create("b", "Other")).isEqualTo(GroupResult.ALREADY_IN_GROUP)
    }

    @Test fun aCodeAlreadyTakenIsReplaced() = runBlocking<Unit> {
        a.create("a", "Team")
        nextCode = 2
        assertThat(b.create("b", "Other")).isEqualTo(GroupResult.DONE)
        assertThat(b.mine("b")!!.group.inviteCode).isEqualTo("ABCDE3")
    }

    @Test fun offlineChangesNothing() = runBlocking<Unit> {
        online = false
        assertThat(a.create("a", "Team")).isEqualTo(GroupResult.OFFLINE)
        assertThat(a.mine("a")).isNull()
        assertThat(server.reads).isEqualTo(0)
    }

    @Test fun publishAnnouncesASessionOnceAndUpdatesTheCard() = runBlocking<Unit> {
        val g = together()
        now += 60_000
        train(dbB, "b", "s1")
        b.publish("b")
        b.publish("b")
        assertThat(server.events(g).filter { it.type == GroupEventType.WORKOUT_DONE }.map { it.id }).containsExactly("workout-s1")
        assertThat(server.server.value.cards[g]!!["b"]!!.weekDone).isEqualTo(1)
        val reads = server.reads
        b.publish("b")
        assertThat(server.reads).isEqualTo(reads) // nothing new: no traffic
    }

    @Test fun sessionsFromBeforeJoiningStayPrivate() = runBlocking<Unit> {
        train(dbB, "b", "old")
        now += 1
        val g = together()
        b.publish("b")
        assertThat(server.events(g).map { it.type }).doesNotContain(GroupEventType.WORKOUT_DONE)
    }

    @Test fun aFailedPublishIsTriedAgain() = runBlocking<Unit> {
        val g = together()
        now += 60_000
        train(dbB, "b", "s1")
        server.error = IOException("offline")
        assertThrows(IOException::class.java) { runBlocking { b.publish("b") } }
        server.error = null
        b.publish("b")
        assertThat(server.events(g).map { it.id }).contains("workout-s1")
    }

    @Test fun reachingTheChallengeIsSaidOnceForEverybody() = runBlocking<Unit> {
        val g = together()
        assertThat(a.setChallenge("a", Challenge(ChallengeType.TOGETHER, 11))).isEqualTo(GroupResult.FAILED)
        server.server.value = server.server.value.let { s -> s.copy(groups = s.groups.mapValues { it.value.copy(challenge = Challenge(ChallengeType.TOGETHER, 2)) }) }
        now += 60_000
        train(dbA, "a", "s1"); a.publish("a")
        assertThat(server.events(g).map { it.type }).doesNotContain(GroupEventType.CHALLENGE_DONE)
        train(dbB, "b", "s2"); b.publish("b")
        now += 60_000
        train(dbA, "a", "s3"); a.publish("a")
        assertThat(server.events(g).count { it.type == GroupEventType.CHALLENGE_DONE }).isEqualTo(1)
    }

    @Test fun aLostReachedMessageIsSentNextTime() = runBlocking<Unit> {
        val g = together()
        server.server.value = server.server.value.let { s -> s.copy(groups = s.groups.mapValues { it.value.copy(challenge = Challenge(ChallengeType.TOGETHER, 1)) }) }
        now += 60_000
        train(dbB, "b", "s1")
        server.failPost = { it.type == GroupEventType.CHALLENGE_DONE }
        assertThrows(IOException::class.java) { runBlocking { b.publish("b") } }
        server.failPost = { false }
        b.publish("b")
        assertThat(server.events(g).count { it.type == GroupEventType.CHALLENGE_DONE }).isEqualTo(1)
    }

    @Test fun aChallengeAlreadyMetIsAnnouncedAtOnce() = runBlocking<Unit> {
        val g = together()
        now += 60_000
        repeat(10) { train(dbB, "b", "s$it") }
        b.publish("b")
        assertThat(a.setChallenge("a", Challenge(ChallengeType.TOGETHER, 10))).isEqualTo(GroupResult.DONE)
        assertThat(server.events(g).last().type).isEqualTo(GroupEventType.CHALLENGE_DONE)
    }

    @Test fun aLongBacklogContinuesWhereItStopped() = runBlocking<Unit> {
        together()
        listOf("s1", "s2").forEach { now += 60_000; train(dbB, "b", it) }
        assertThat(b.hasUnsent("b")).isTrue()
        server.failPost = { it.id == "workout-s2" }
        assertThrows(IOException::class.java) { runBlocking { b.publish("b") } }
        val sent = mutableListOf<String>()
        server.failPost = { sent += it.id; false }
        b.publish("b")
        assertThat(sent).contains("workout-s2")
        assertThat(sent).doesNotContain("workout-s1")
        assertThat(b.hasUnsent("b")).isFalse()
    }

    @Test fun anEmptyPhoneNeverReplacesMyCard() = runBlocking<Unit> {
        val g = together()
        now += 60_000
        train(dbB, "b", "s1")
        b.publish("b")
        val real = server.server.value.cards[g]!!["b"]
        // Reinstalled: the group is found again before the sessions are restored.
        dbB.workoutDao().deleteAll()
        dbB.workoutDao().deletePullMarkers()
        b.publish("b")
        assertThat(server.server.value.cards[g]!!["b"]).isEqualTo(real)
    }

    @Test fun aLostAnswerNeverMakesTwoGroupsNorABadCode() = runBlocking<Unit> {
        server.loseAnswer = true
        assertThat(a.create("a", "Team")).isEqualTo(GroupResult.DONE)
        assertThat(server.server.value.groups).hasSize(1)
        server.loseAnswer = true
        assertThat(b.join("b", a.mine("a")!!.group.inviteCode!!)).isEqualTo(GroupResult.DONE)
        assertThat(b.mine("b")!!.group.members).containsExactly("a", "b")
    }

    @Test fun aRefreshSaysWhatAnInterruptedPublishDidNot() = runBlocking<Unit> {
        val g = together()
        server.server.value = server.server.value.let { s -> s.copy(groups = s.groups.mapValues { it.value.copy(challenge = Challenge(ChallengeType.TOGETHER, 1)) }) }
        now += 60_000
        train(dbB, "b", "s1")
        server.failPost = { it.type == GroupEventType.CHALLENGE_DONE }
        assertThrows(IOException::class.java) { runBlocking { b.publish("b") } }
        assertThat(b.hasUnsent("b")).isTrue()
        b.refresh("b") // stores my card as the server has it
        assertThat(b.hasUnsent("b")).isFalse()
        server.failPost = { false }
        b.refresh("b")
        b.refresh("b")
        assertThat(server.events(g).count { it.type == GroupEventType.CHALLENGE_DONE }).isEqualTo(1)
    }

    @Test fun signingOutWhilePublishingSendsNoCard() = runBlocking<Unit> {
        val g = together()
        val before = server.server.value.cards[g]!!["b"]
        now += 60_000
        train(dbB, "b", "s1")
        server.beforePost = { b.clearLocal() }
        b.publish("b")
        assertThat(server.server.value.cards[g]!!["b"]).isEqualTo(before)
        assertThat(b.mine("b")).isNull()
    }

    @Test fun homeRefreshesAtMostEveryFifteenMinutes() = runBlocking<Unit> {
        b.refreshIfOld("b")
        assertThat(server.reads).isEqualTo(0) // in no group: no traffic
        together()
        a.refreshIfOld("a")
        assertThat(a.mine("a")!!.cards).hasSize(2)
        val reads = server.reads
        now += 14 * 60_000
        a.refreshIfOld("a")
        assertThat(server.reads).isEqualTo(reads)
        now += 60_000
        a.refreshIfOld("a")
        assertThat(server.reads).isGreaterThan(reads)
    }

    @Test fun aLostConnectionIsSaidAsSuch() = runBlocking<Unit> {
        together()
        server.failPost = { true }
        assertThat(a.cheer("a", "b", CheerKind.CLAP)).isEqualTo(GroupResult.OFFLINE)
        assertThat(a.mine("a")!!.activity).isEmpty()
    }

    @Test fun changingTheChallengeTellsTheGroup() = runBlocking<Unit> {
        val g = together()
        val next = Challenge(ChallengeType.STREAK, 4)
        assertThat(b.setChallenge("b", next)).isEqualTo(GroupResult.DONE)
        assertThat(b.mine("b")!!.group.challenge).isEqualTo(next)
        assertThat(server.events(g).last().params).containsExactly("challenge", "STREAK", "target", 4)
    }

    @Test fun cheersStopAtTenADay() = runBlocking<Unit> {
        val g = together()
        repeat(10) { assertThat(a.cheer("a", "b", CheerKind.FIRE)).isEqualTo(GroupResult.DONE) }
        assertThat(a.cheer("a", "b", CheerKind.FIRE)).isEqualTo(GroupResult.CHEER_LIMIT)
        assertThat(server.events(g).count { it.type == GroupEventType.CHEER }).isEqualTo(10)
        now += 24 * 60 * 60 * 1000L
        assertThat(a.cheer("a", "b", CheerKind.HEART)).isEqualTo(GroupResult.DONE)
    }

    @Test fun aRemovedMemberForgetsTheGroup() = runBlocking<Unit> {
        val g = together()
        assertThat(b.remove("b", "a")).isEqualTo(GroupResult.FAILED)
        assertThat(a.remove("a", "b")).isEqualTo(GroupResult.DONE)
        assertThat(a.mine("a")!!.group.liveCode(now)).isNull()
        assertThat(server.server.value.cards[g]!!.keys).containsExactly("a")
        now += 60_000
        train(dbB, "b", "s1")
        b.publish("b")
        assertThat(b.mine("b")).isNull()
    }

    @Test fun leavingThenLastOneDeletesTheGroup() = runBlocking<Unit> {
        val g = together()
        assertThat(a.leave("a")).isEqualTo(GroupResult.DONE)
        assertThat(a.mine("a")).isNull()
        b.refresh("b")
        assertThat(b.mine("b")!!.group.leader).isEqualTo("b")
        assertThat(b.leave("b")).isEqualTo(GroupResult.DONE)
        assertThat(server.server.value.groups).doesNotContainKey(g)
        assertThat(server.server.value.invites).isEmpty()
    }

    @Test fun aReinstalledPhoneFindsItsGroupAgain() = runBlocking<Unit> {
        together()
        b.clearLocal()
        assertThat(b.mine("b")).isNull()
        assertThat(b.refresh("b")).isEqualTo(GroupResult.DONE)
        assertThat(b.mine("b")!!.cards).hasSize(2)
    }

    @Test fun followShowsWhatOthersDoLive() = runBlocking<Unit> {
        together()
        val job = launch(Dispatchers.Default) { a.follow("a") }
        b.cheer("b", "a", CheerKind.MUSCLE)
        withTimeout(5_000) { a.observe("a").first { s -> s!!.activity.any { it.type == GroupEventType.CHEER } && s.cards.size == 2 } }
        a.leave("a")
        withTimeout(5_000) { a.observe("a").first { it == null } }
        job.cancel()
    }
}
