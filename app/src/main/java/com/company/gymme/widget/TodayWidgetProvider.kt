package com.company.gymme.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Android's side of the "today's session" widget; [TodayWidget] does the work. */
@AndroidEntryPoint
class TodayWidgetProvider : AppWidgetProvider() {
    @Inject lateinit var widget: TodayWidget

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_NEW_DAY) refresh()
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = refresh()

    override fun onDisabled(context: Context) = widget.removed()

    private fun refresh() {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(LIMIT_MS) { widget.refresh() }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_NEW_DAY = "com.company.gymme.widget.NEW_DAY"

        /** Android stops a broadcast after about ten seconds. */
        private const val LIMIT_MS = 8_000L
    }
}
