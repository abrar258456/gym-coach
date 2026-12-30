package com.company.gymme.workout

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.R
import com.company.gymme.data.profile.Clock
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AndroidRestShadeTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val shown = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
    private val visibility = AppVisibility()
    private fun shade() = AndroidRestShade(context, Clock { 1_000 }, visibility)

    @Before fun allowNotifications() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun title() = shown.allNotifications.single().extras.getString(Notification.EXTRA_TITLE)

    @Test fun aRunningRestCountsDownWithItsButtonsAndOneAlarm() {
        shade().running(61_000)
        shade().running(91_000)
        val notification = shown.allNotifications.single()
        assertThat(notification.`when`).isEqualTo(91_000)
        assertThat(notification.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)).isTrue()
        assertThat(notification.actions.map { it.title.toString() })
            .containsExactly(context.getString(R.string.rest_extend), context.getString(R.string.rest_skip)).inOrder()
        val actions = notification.actions.map { shadowOf(it.actionIntent).savedIntent.action }
        assertThat(actions).containsExactly(RestReceiver.ACTION_EXTEND, RestReceiver.ACTION_SKIP).inOrder()
        val alarm = alarms.scheduledAlarms.single()
        assertThat(alarm.triggerAtMs).isEqualTo(91_000)
        val intent = shadowOf(alarm.operation).savedIntent
        assertThat(intent.action).isEqualTo(RestReceiver.ACTION_END)
        assertThat(intent.getLongExtra(RestReceiver.EXTRA_ENDS_AT, 0)).isEqualTo(91_000)
        // Read again after the app was closed.
        assertThat(shade().saved()).isEqualTo(91_000)
    }

    @Test fun stoppedLeavesNothing() {
        shade().running(61_000)
        shade().stopped()
        assertThat(shown.allNotifications).isEmpty()
        assertThat(alarms.scheduledAlarms).isEmpty()
        assertThat(shade().saved()).isNull()
    }

    @Test fun theEndIsAnnouncedOnlyWithTheAppAway() {
        shade().running(61_000)
        shade().over()
        assertThat(title()).isEqualTo(context.getString(R.string.rest_over_title))
        assertThat(alarms.scheduledAlarms).isEmpty()
        visibility.visible = true
        shade().running(61_000)
        shade().over()
        assertThat(shown.allNotifications).isEmpty()
    }

    @Test fun withoutThePermissionTheAlarmStillRuns() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shade().running(61_000)
        assertThat(shown.allNotifications).isEmpty()
        assertThat(alarms.scheduledAlarms).hasSize(1)
    }
}
