package com.company.gymme.reminder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalTime
import javax.inject.Inject

data class RemindersUiState(
    val settings: ReminderSettings = ReminderSettings(),
    /** The phone lets the app post notifications. */
    val allowed: Boolean = false,
    /** The user just refused the permission: show the way to the phone's settings. */
    val refused: Boolean = false,
) {
    /** Reminders that are on but cannot appear, or that could not be turned on. */
    val showsBlocked: Boolean get() = !allowed && (refused || settings.checkInNotify || settings.sessionNotify)
}

@HiltViewModel
class RemindersViewModel @Inject constructor(
    private val reminders: Reminders,
    private val notifier: ReminderNotifier,
) : ViewModel() {
    private val allowed = MutableStateFlow(notifier.isAllowed())
    private val refused = MutableStateFlow(false)
    private var waiting: ReminderKind? = null

    val uiState: StateFlow<RemindersUiState> = combine(reminders.settings, allowed, refused, ::RemindersUiState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, RemindersUiState(reminders.settings.value, allowed.value))

    /** Back on screen: the permission may have changed in the phone's settings. */
    fun refresh() {
        allowed.value = notifier.isAllowed()
        if (allowed.value) refused.value = false
    }

    /** Turning one on without the permission calls [askPermission] first; [onPermission] finishes the job. */
    fun onNotify(kind: ReminderKind, on: Boolean, askPermission: () -> Unit) {
        refresh()
        if (on && !allowed.value) {
            waiting = kind
            askPermission()
        } else {
            set(kind, on)
        }
    }

    fun onPermission() {
        refresh()
        refused.value = !allowed.value
        waiting?.let { if (allowed.value) set(it, true) }
        waiting = null
    }

    fun onFrequency(frequency: CheckInFrequency) = reminders.update { it.copy(frequency = frequency) }
    fun onDay(day: DayOfWeek) = reminders.update { it.copy(checkInDay = day) }
    fun onTime(kind: ReminderKind, time: LocalTime) = reminders.update {
        when (kind) {
            ReminderKind.CHECK_IN -> it.copy(checkInTime = time)
            ReminderKind.SESSION -> it.copy(sessionTime = time)
        }
    }

    private fun set(kind: ReminderKind, on: Boolean) = reminders.update {
        when (kind) {
            ReminderKind.CHECK_IN -> it.copy(checkInNotify = on)
            ReminderKind.SESSION -> it.copy(sessionNotify = on)
        }
    }
}
