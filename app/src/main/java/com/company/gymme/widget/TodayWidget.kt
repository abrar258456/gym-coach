package com.company.gymme.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.company.gymme.data.profile.Clock
import com.company.gymme.ui.theme.Accent
import com.company.gymme.ui.theme.AccentStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps the placed widgets up to date: with the data while the app runs, and at each new day. Costs nothing without one. */
@Singleton
class TodayWidget @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val source: TodayWidgetSource,
    private val accents: AccentStore,
    private val clock: Clock,
) {
    private val manager: AppWidgetManager? get() = AppWidgetManager.getInstance(context)
    private val component = ComponentName(context, TodayWidgetProvider::class.java)
    private val placed = MutableStateFlow(false)
    private val refreshes = MutableStateFlow(0)

    /** Whether the launcher lets an app offer its widget. */
    val canAdd: Boolean get() = manager?.isRequestPinAppWidgetSupported == true

    /** Opens the launcher's own "add widget" window; the user decides there. */
    fun add() {
        manager?.requestPinAppWidget(component, null, null)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun follow(scope: CoroutineScope) {
        scope.launch {
            placed.value = ids().isNotEmpty()
            // A force stop also drops the alarm.
            if (placed.value) planNextDay()
            // Each refresh reads the data again, so yesterday's state cannot come back with a colour change.
            combine(placed, refreshes, ::Pair).flatMapLatest { (shown, _) ->
                if (!shown) {
                    emptyFlow()
                } else {
                    combine(source.state, accents.accent, ::Pair)
                        .onEach { (state, accent) -> show(state, accent) }
                        .retryWhen { e, _ ->
                            Log.w(TAG, "Widget not updated: " + e.javaClass.simpleName)
                            delay(RETRY_MS)
                            true
                        }
                }
            }.collect()
        }
    }

    /** Draws the widget again: placed, a new day, another language or a restart. */
    suspend fun refresh() {
        placed.value = ids().isNotEmpty()
        if (!placed.value) return
        // First, so that a slow or failed drawing does not cost the next day's.
        planNextDay()
        refreshes.update { it + 1 }
        try {
            show(source.state.first(), accents.accent.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Widget not updated: " + e.javaClass.simpleName)
        }
    }

    /** The last widget was removed. */
    fun removed() {
        placed.value = false
        context.getSystemService(AlarmManager::class.java).cancel(nextDayIntent())
    }

    private fun show(state: TodayWidgetState, accent: Accent) {
        manager?.updateAppWidget(ids(), todayWidget(context, state, accent))
    }

    // Not exact and never waking the phone: it only has to be right when somebody looks at it.
    private fun planNextDay() {
        val zone = ZoneId.systemDefault()
        val midnight = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone)
        context.getSystemService(AlarmManager::class.java)
            .setWindow(AlarmManager.RTC, midnight.toInstant().toEpochMilli(), WINDOW_MS, nextDayIntent())
    }

    private fun nextDayIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, TodayWidgetProvider::class.java).setAction(TodayWidgetProvider.ACTION_NEW_DAY),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ids(): IntArray = manager?.getAppWidgetIds(component) ?: IntArray(0)

    private companion object {
        const val TAG = "TodayWidget"
        const val RETRY_MS = 60_000L
        const val WINDOW_MS = 10 * 60_000L
    }
}
