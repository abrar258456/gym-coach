package com.company.gymme.workout

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.company.gymme.MainActivity
import com.company.gymme.R
import com.company.gymme.data.profile.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The running rest outside the app: the notification, the alarm at its end, and its saved end time. */
interface RestShade {
    /** The end of the rest that was running when the app was closed, if any. */
    fun saved(): Long?
    fun running(endsAt: Long)
    /** The rest was skipped. */
    fun stopped()
    /** The rest ended: announced only when the app is not on screen. */
    fun over()

    object None : RestShade {
        override fun saved(): Long? = null
        override fun running(endsAt: Long) = Unit
        override fun stopped() = Unit
        override fun over() = Unit
    }
}

/**
 * The end is an exact alarm: nothing runs meanwhile, and it reaches the app even when Android froze or closed it.
 * The texts say nothing about the workout: a lock screen is public.
 */
class AndroidRestShade @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: Clock,
    private val visibility: AppVisibility,
) : RestShade {
    private val prefs = context.getSharedPreferences("rest_prefs", Context.MODE_PRIVATE)
    private val manager get() = NotificationManagerCompat.from(context)
    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    override fun saved(): Long? = prefs.getLong(ENDS_AT, NONE).takeIf { it != NONE }

    override fun running(endsAt: Long) {
        prefs.edit { putLong(ENDS_AT, endsAt) }
        val atEnd = broadcast(RestReceiver.ACTION_END, endsAt)
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, atEnd)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, atEnd)
        }
        notify(R.string.rest_title) {
            setOngoing(true)
            setWhen(endsAt)
            setShowWhen(true)
            setUsesChronometer(true)
            setChronometerCountDown(true)
            addAction(0, context.getString(R.string.rest_extend), broadcast(RestReceiver.ACTION_EXTEND))
            addAction(0, context.getString(R.string.rest_skip), broadcast(RestReceiver.ACTION_SKIP))
            // Only if the end never came: a countdown must not go on below zero.
            setTimeoutAfter((endsAt - clock.now()).coerceAtLeast(0) + OVER_SHOWN_MS)
        }
    }

    override fun stopped() {
        forget()
        manager.cancel(ID)
    }

    override fun over() {
        if (visibility.visible) return stopped()
        forget()
        notify(R.string.rest_over_title) {
            setContentText(context.getString(R.string.rest_over_text))
            setAutoCancel(true)
            setTimeoutAfter(OVER_SHOWN_MS)
        }
    }

    private fun forget() {
        prefs.edit { remove(ENDS_AT) }
        alarms.cancel(broadcast(RestReceiver.ACTION_END))
    }

    private fun notify(@StringRes title: Int, build: NotificationCompat.Builder.() -> Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        if (granted != PackageManager.PERMISSION_GRANTED) return
        // Creating it again only updates its name, which follows the app language. No sound and no vibration of its
        // own: RestAlert vibrates once, with or without the notification.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.rest_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
        // The launcher's own intent, so the workout already open comes back instead of a second copy.
        val open = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(title))
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(context, ID, open, FLAGS))
            .apply(build)
            .build()
        manager.notify(ID, notification)
    }

    private fun broadcast(action: String, endsAt: Long? = null): PendingIntent {
        val intent = Intent(context, RestReceiver::class.java).setAction(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        if (endsAt != null) intent.putExtra(RestReceiver.EXTRA_ENDS_AT, endsAt)
        return PendingIntent.getBroadcast(context, ID, intent, FLAGS)
    }

    private companion object {
        const val CHANNEL = "rest"
        const val ID = 200
        const val ENDS_AT = "ends_at"
        const val NONE = -1L
        const val OVER_SHOWN_MS = 60_000L
        const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
