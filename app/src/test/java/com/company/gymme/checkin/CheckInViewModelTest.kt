package com.company.gymme.checkin

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.reminder.ReminderKind
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeReminderNotifier
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.testReminders
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class CheckInViewModelTest {
    private val today = LocalDate.of(2027, 1, 3)
    private val clock = Clock { today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    private val notifier = FakeReminderNotifier()
    private lateinit var scope: ViewModelTestScope
    private lateinit var body: BodyMetricRepository
    private lateinit var profiles: ProfileRepository

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        scope = ViewModelTestScope(context)
        val db = scope.db
        val sync = SyncScheduler(WorkManager.getInstance(context))
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        body = BodyMetricRepository(db.bodyMetricDao(), db, FakeBodyMetricRemote(), profiles, sync, clock)
    }

    @After fun tearDown() {
        scope.close()
        Dispatchers.resetMain()
    }

    private suspend fun opened(): CheckInViewModel {
        val vm = scope.create { CheckInViewModel(FakeUidAuth("u1"), body, profiles, testReminders(notifier = notifier), clock) }
        vm.open()
        vm.await { it != null }
        return vm
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun CheckInViewModel.await(condition: (CheckInDraft?) -> Boolean): CheckInDraft? =
        withContext(Dispatchers.Default) { withTimeout(5_000) { draft.first(condition) } }

    private suspend fun entries() = body.observe("u1").first()

    @Test fun startsEmptyWithHintsFromTheEntriesThenTheProfile() = runTest {
        scope.db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED)) // 60.5 kg, 70 cm
        body.save("u1", BodyMetric(today.minusDays(9), null, 75, thighCm = 55))
        val draft = opened().draft.value!!
        assertThat(draft.date).isEqualTo(today)
        assertThat(draft.texts).isEmpty()
        assertThat(draft.showMore).isFalse()
        assertThat(draft.hints).containsExactly(BodyMeasure.WEIGHT, 60.5, BodyMeasure.WAIST, 75.0, BodyMeasure.THIGH, 55.0)
    }

    @Test fun savesOnlyWhatWasTypedAndClearsTheNotification() = runTest {
        body.save("u1", BodyMetric(today.minusDays(9), 64.0, 75))
        val vm = opened()
        vm.onValue(BodyMeasure.WEIGHT, "63,5")
        vm.onValue(BodyMeasure.THIGH, "54.5")
        vm.save()
        vm.await { it == null }
        assertThat(entries().last()).isEqualTo(BodyMetric(today, 63.5, null, thighCm = 55))
        assertThat(notifier.cleared).containsExactly(ReminderKind.CHECK_IN)
    }

    @Test fun aSecondCheckInTheSameDayCompletesTheFirst() = runTest {
        body.save("u1", BodyMetric(today, 64.0, 75, calfCm = 36))
        val vm = opened()
        assertThat(vm.draft.value!!.showMore).isTrue()
        assertThat(vm.draft.value!!.texts).containsEntry(BodyMeasure.WEIGHT, "64")
        vm.onValue(BodyMeasure.WAIST, "")
        vm.onValue(BodyMeasure.THIGH, "55")
        vm.save()
        vm.await { it == null }
        assertThat(entries()).containsExactly(BodyMetric(today, 64.0, null, thighCm = 55, calfCm = 36))
    }

    @Test fun changingTheDateKeepsWhatWasTyped() = runTest {
        body.save("u1", BodyMetric(today.minusDays(1), 64.0, 75))
        body.save("u1", BodyMetric(today, 65.0, null))
        val vm = opened()
        vm.onValue(BodyMeasure.WAIST, "80")
        vm.onDate(today.minusDays(1))
        assertThat(vm.draft.value!!.texts).containsExactly(BodyMeasure.WEIGHT, "64", BodyMeasure.WAIST, "80")
        vm.onDate(today.minusDays(5))
        assertThat(vm.draft.value!!.texts).containsExactly(BodyMeasure.WAIST, "80")
    }

    @Test fun aClearedFieldDoesNotEraseTheDayPickedAfterwards() = runTest {
        body.save("u1", BodyMetric(today.minusDays(1), 64.0, 75))
        val vm = opened()
        vm.onValue(BodyMeasure.WEIGHT, "64")
        vm.onValue(BodyMeasure.WEIGHT, "")
        vm.onDate(today.minusDays(1))
        vm.onValue(BodyMeasure.THIGH, "55")
        vm.save()
        vm.await { it == null }
        assertThat(entries()).containsExactly(BodyMetric(today.minusDays(1), 64.0, 75, thighCm = 55))
    }

    @Test fun anOldDayFilledInLaterKeepsTheNotification() = runTest {
        val vm = opened()
        vm.onDate(today.minusDays(21))
        vm.onValue(BodyMeasure.WEIGHT, "64")
        vm.save()
        vm.await { it == null }
        assertThat(notifier.cleared).isEmpty()
    }

    @Test fun refusesNothingAndOutOfRange() = runTest {
        val vm = opened()
        vm.save()
        assertThat(vm.draft.value!!.error).isEqualTo(CheckInError.EMPTY)
        vm.onValue(BodyMeasure.WEIGHT, "500")
        vm.onValue(BodyMeasure.WAIST, "80")
        assertThat(vm.draft.value!!.error).isNull()
        vm.save()
        assertThat(vm.draft.value!!.error).isEqualTo(CheckInError.OUT_OF_RANGE)
        assertThat(vm.draft.value!!.invalid).containsExactly(BodyMeasure.WEIGHT)
        assertThat(entries()).isEmpty()
        vm.onValue(BodyMeasure.WEIGHT, "50")
        vm.onDate(today.plusDays(1)) // refused by the repository
        vm.save()
        assertThat(vm.await { it?.error != null }!!.error).isEqualTo(CheckInError.FAILED)
        vm.dismiss()
        assertThat(vm.draft.value).isNull()
    }
}
