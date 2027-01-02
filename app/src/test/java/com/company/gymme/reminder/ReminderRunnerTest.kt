package com.company.gymme.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.navigation.LaunchTarget
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeReminderNotifier
import com.company.gymme.testing.FakeReminderQueue
import com.company.gymme.testing.FakeReminderStore
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.seed
import com.company.gymme.testing.testReminders
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ReminderRunnerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val monday = LocalDate.of(2027, 1, 4) // a training day of the sample profile
    private var now: LocalDateTime = monday.atTime(17, 0)
    private val clock = Clock { millis(now) }
    private val queue = FakeReminderQueue()
    private val notifier = FakeReminderNotifier()
    private val store = FakeReminderStore(ReminderSettings(checkInNotify = true, sessionNotify = true))
    private lateinit var scope: ViewModelTestScope
    private lateinit var body: BodyMetricRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var workouts: WorkoutRepository

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        scope = ViewModelTestScope(context)
        val db = scope.db
        val sync = SyncScheduler(WorkManager.getInstance(context))
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        workouts = WorkoutRepository(db.workoutDao(), db, FakeSessionRemote(), sync, clock, IdGenerator { "id" })
        body = BodyMetricRepository(db.bodyMetricDao(), db, FakeBodyMetricRemote(), profiles, sync, clock)
    }

    @After fun tearDown() = scope.close()

    private fun millis(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun runner(uid: String? = "u1") =
        ReminderRunner(FakeUidAuth(uid), profiles, workouts, body, testReminders(store, queue, notifier, clock), notifier, clock)

    private suspend fun seedProfile() = scope.db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED))

    private suspend fun seedSession(at: LocalDateTime, finished: Boolean) = scope.db.seed(
        WorkoutSession("s", "u1", null, millis(at), if (finished) millis(at.plusHours(1)) else null, millis(at), emptyList(), emptyList()),
    )

    @Test fun trainingDayWithoutASessionNotifiesAndPlansTomorrow() = runTest {
        seedProfile()
        seedSession(now.minusDays(3), finished = false) // an old open session does not count as today's
        runner().run(ReminderKind.SESSION, now)
        assertThat(notifier.shown).containsExactly(ReminderKind.SESSION)
        assertThat(queue.planned).containsExactly(Triple(ReminderKind.SESSION, now.plusDays(1), ReminderQueue.Mode.AFTER_CURRENT))
    }

    @Test fun silentOnceTrainedOrOnARestDayOrSignedOut() = runTest {
        seedProfile()
        runner(uid = null).run(ReminderKind.SESSION, now)
        seedSession(now.minusHours(5), finished = true)
        runner().run(ReminderKind.SESSION, now)
        now = now.plusDays(1) // Tuesday
        runner().run(ReminderKind.SESSION, now)
        assertThat(notifier.shown).isEmpty()
        assertThat(queue.planned).hasSize(3)
    }

    @Test fun silentWhileTodaysSessionIsOpen() = runTest {
        seedProfile()
        seedSession(now.minusMinutes(20), finished = false)
        runner().run(ReminderKind.SESSION, now)
        assertThat(notifier.shown).isEmpty()
    }

    @Test fun checkInOnlyWhenDueAndOnItsDay() = runTest {
        now = LocalDate.of(2027, 1, 3).atTime(9, 0) // Sunday
        body.save("u1", BodyMetric(now.toLocalDate().minusDays(1), 70.0, null))
        runner().run(ReminderKind.CHECK_IN, now)
        assertThat(notifier.shown).isEmpty()
        now = now.plusWeeks(1)
        runner().run(ReminderKind.CHECK_IN, now.minusDays(1)) // the phone was off yesterday
        assertThat(notifier.shown).isEmpty()
        assertThat(queue.planned.last().third).isEqualTo(ReminderQueue.Mode.REPLACE) // late: the chain starts afresh
        runner().run(ReminderKind.CHECK_IN, now)
        assertThat(notifier.shown).containsExactly(ReminderKind.CHECK_IN)
        assertThat(queue.planned.last().third).isEqualTo(ReminderQueue.Mode.AFTER_CURRENT)
    }

    @Test fun workQueueKeepsOrReplacesOneJobPerKind() {
        val manager = WorkManager.getInstance(context)
        val work = WorkReminderQueue(manager, clock)
        fun waiting() = manager.getWorkInfosForUniqueWork(WorkReminderQueue.workName(ReminderKind.SESSION)).get()
            .filter { it.state == WorkInfo.State.ENQUEUED }
        work.plan(ReminderKind.SESSION, now.plusHours(2), ReminderQueue.Mode.KEEP)
        val first = waiting().single()
        assertThat(first.initialDelayMillis).isEqualTo(2 * 3_600_000L)
        work.plan(ReminderKind.SESSION, now.plusHours(3), ReminderQueue.Mode.KEEP)
        assertThat(waiting().single().id).isEqualTo(first.id)
        work.plan(ReminderKind.SESSION, now.plusHours(3), ReminderQueue.Mode.REPLACE)
        assertThat(waiting().single().initialDelayMillis).isEqualTo(3 * 3_600_000L)
        work.cancel(ReminderKind.SESSION)
        assertThat(waiting()).isEmpty()
    }

    /** The real worker and the real queue: a finished job leaves exactly one waiting successor. */
    private suspend fun runRealJob(target: LocalDateTime): WorkInfo {
        lateinit var manager: WorkManager
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                if (workerClassName != ReminderWorker::class.java.name) null else {
                    val reminders = testReminders(store, WorkReminderQueue(manager, clock), notifier, clock)
                    ReminderWorker(
                        appContext, workerParameters,
                        ReminderRunner(FakeUidAuth("u1"), profiles, workouts, body, reminders, notifier, clock),
                    )
                }
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(factory).build(),
        )
        manager = WorkManager.getInstance(context)
        val name = WorkReminderQueue.workName(ReminderKind.SESSION)
        WorkReminderQueue(manager, clock).plan(ReminderKind.SESSION, target, ReminderQueue.Mode.KEEP)
        // A job due now may already have run and left its successor, which waits longer.
        val job = manager.getWorkInfosForUniqueWork(name).get().minBy { it.initialDelayMillis }.id
        WorkManagerTestInitHelper.getTestDriver(context)!!.setInitialDelayMet(job)
        return withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                var next: WorkInfo? = null
                while (next == null) {
                    delay(20)
                    val open = manager.getWorkInfosForUniqueWork(name).get().filterNot { it.state.isFinished }
                    next = open.singleOrNull()?.takeIf { it.id != job && it.state == WorkInfo.State.ENQUEUED }
                }
                next
            }
        }
    }

    @Test fun aFinishedJobLeavesOneWaitingSuccessor() = runTest {
        seedProfile()
        val next = runRealJob(now)
        assertThat(notifier.shown).containsExactly(ReminderKind.SESSION)
        assertThat(next.initialDelayMillis).isEqualTo(24 * 3_600_000L)
    }

    @Test fun aLateJobAlsoLeavesOneWaitingSuccessor() = runTest {
        seedProfile()
        val next = runRealJob(now.minusDays(1))
        assertThat(notifier.shown).isEmpty()
        assertThat(next.initialDelayMillis).isEqualTo(24 * 3_600_000L)
    }

    @Test fun aBlockedChannelCountsAsNotAllowed() {
        val manager = context.getSystemService(NotificationManager::class.java)
        assertThat(AndroidReminderNotifier(context).isAllowed()).isTrue()
        manager.createNotificationChannel(NotificationChannel("reminders", "x", NotificationManager.IMPORTANCE_NONE))
        assertThat(AndroidReminderNotifier(context).isAllowed()).isFalse()
    }

    @Test fun notificationOpensTheCheckInAndNeedsThePermission() {
        val android = AndroidReminderNotifier(context)
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        android.show(ReminderKind.CHECK_IN)
        assertThat(manager.allNotifications).isEmpty()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        android.show(ReminderKind.CHECK_IN)
        val intent = shadowOf(manager.allNotifications.single().contentIntent).savedIntent
        assertThat(LaunchTarget.from(intent)).isEqualTo(LaunchTarget.CHECK_IN)
        // Same action and category as the app icon; reopened from the recent apps it asks for nothing.
        assertThat(intent.action).isEqualTo(Intent.ACTION_MAIN)
        assertThat(intent.categories).containsExactly(Intent.CATEGORY_LAUNCHER)
        assertThat(LaunchTarget.from(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))).isNull()
        android.clear(ReminderKind.CHECK_IN)
        assertThat(manager.allNotifications).isEmpty()
    }

    @Test fun storeRemembersEverySetting() {
        val settings = ReminderSettings(
            CheckInFrequency.MONTHLY, java.time.DayOfWeek.TUESDAY, java.time.LocalTime.of(7, 30), true, true,
            java.time.LocalTime.of(18, 15), monday,
        )
        PrefsReminderStore(context).save(settings)
        assertThat(PrefsReminderStore(context).settings.value).isEqualTo(settings)
        PrefsReminderStore(context).clear()
        assertThat(PrefsReminderStore(context).settings.value).isEqualTo(ReminderSettings())
    }
}
