package com.company.gymme.navigation

import android.content.Intent
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What a notification or the widget asks the app to open. */
enum class LaunchTarget {
    CHECK_IN,

    /** The same as the bar's start button. */
    START,
    ;

    companion object {
        const val EXTRA = "open"

        /** Null for an app reopened from the recent apps: Android hands it the old, already answered intent. */
        fun from(intent: Intent?): LaunchTarget? {
            if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            val name = intent.getStringExtra(EXTRA)
            return entries.firstOrNull { it.name == name }
        }
    }
}

/** What [LaunchTarget.START] does next on the screen being shown. */
enum class StartStep {
    WAIT, STAY, GO_HOME, START;

    companion object {
        /** [busy]: in a workout, or something is being filled in that leaving would lose. */
        fun of(busy: Boolean, onTab: Boolean, ready: Boolean): StartStep = when {
            busy -> STAY
            !onTab -> GO_HOME
            ready -> START
            else -> WAIT
        }
    }
}

/** Hands the target of a tapped notification or widget from the activity to the main screen, once. */
@Singleton
class LaunchRequests @Inject constructor() {
    private val state = MutableStateFlow<LaunchTarget?>(null)
    val pending: StateFlow<LaunchTarget?> = state

    fun open(target: LaunchTarget?) {
        if (target != null) state.value = target
    }

    fun consumed() {
        state.value = null
    }
}

/** The main screen's view of [LaunchRequests]. */
@HiltViewModel
class LaunchViewModel @Inject constructor(private val requests: LaunchRequests) : ViewModel() {
    val pending: StateFlow<LaunchTarget?> = requests.pending
    fun consumed() = requests.consumed()
}
