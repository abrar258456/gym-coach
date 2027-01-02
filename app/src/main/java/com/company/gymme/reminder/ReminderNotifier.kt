package com.company.gymme.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.company.gymme.R
import com.company.gymme.navigation.LaunchTarget
import com.company.gymme.navigation.launchIntent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

interface ReminderNotifier {
    /** False without the permission or when the user blocked the app's notifications or its reminders. */
    fun isAllowed(): Boolean
    fun show(kind: ReminderKind)
    fun clear(kind: ReminderKind)
}

/** The texts say nothing about the body: a lock screen is public. */
class AndroidReminderNotifier @Inject constructor(@param:ApplicationContext private val context: Context) : ReminderNotifier {
    private val manager get() = NotificationManagerCompat.from(context)

    override fun isAllowed(): Boolean = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    override fun show(kind: ReminderKind) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        if (granted != PackageManager.PERMISSION_GRANTED || !isAllowed()) return
        // Creating it again only updates its name, which follows the app language.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminders_title), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val (title, text) = when (kind) {
            ReminderKind.CHECK_IN -> R.string.reminder_check_in_title to R.string.reminder_check_in_text
            ReminderKind.SESSION -> R.string.reminder_session_title to R.string.reminder_session_text
        }
        val open = launchIntent(context, LaunchTarget.CHECK_IN.takeIf { kind == ReminderKind.CHECK_IN })
        val body = context.getString(text)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            // "Your session is ready" means nothing tomorrow; 0 keeps the check-in until it is done.
            .setTimeoutAfter(if (kind == ReminderKind.SESSION) SESSION_SHOWN_MS else 0L)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, kind.ordinal, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        manager.notify(idOf(kind), notification)
    }

    override fun clear(kind: ReminderKind) = manager.cancel(idOf(kind))

    private fun idOf(kind: ReminderKind) = FIRST_ID + kind.ordinal

    private companion object {
        const val CHANNEL = "reminders"
        const val FIRST_ID = 100
        const val SESSION_SHOWN_MS = 4 * 3_600_000L
    }
}
