package com.company.gymme.workout

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the workout may still ask to show the rest timer as a notification: once, whatever the answer. */
interface RestPermission {
    val ask: StateFlow<Boolean>

    /** Looks again: notifications may have been allowed elsewhere meanwhile. */
    fun refresh()
    fun answered()
}

@Singleton
class AndroidRestPermission @Inject constructor(@param:ApplicationContext private val context: Context) : RestPermission {
    private val prefs = context.getSharedPreferences("rest_permission_prefs", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(shouldAsk())
    override val ask: StateFlow<Boolean> = state

    override fun refresh() {
        state.value = shouldAsk()
    }

    private fun shouldAsk() =
        !prefs.getBoolean(ANSWERED, false) && !NotificationManagerCompat.from(context).areNotificationsEnabled()

    override fun answered() {
        prefs.edit { putBoolean(ANSWERED, true) }
        state.value = false
    }

    private companion object {
        const val ANSWERED = "answered"
    }
}
