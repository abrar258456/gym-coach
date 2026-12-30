package com.company.gymme.workout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.company.gymme.workout.model.WorkoutDefaults
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** The end-of-rest alarm and the buttons of the rest notification. */
@AndroidEntryPoint
class RestReceiver : BroadcastReceiver() {
    @Inject lateinit var restTimer: RestTimer

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_END -> restTimer.endReached(intent.getLongExtra(EXTRA_ENDS_AT, 0L))
            ACTION_EXTEND -> restTimer.extend(WorkoutDefaults.REST_EXTEND_SEC)
            ACTION_SKIP -> restTimer.skip()
        }
    }

    companion object {
        const val ACTION_END = "com.company.gymme.rest.END"
        const val ACTION_EXTEND = "com.company.gymme.rest.EXTEND"
        const val ACTION_SKIP = "com.company.gymme.rest.SKIP"
        const val EXTRA_ENDS_AT = "ends_at"
    }
}
