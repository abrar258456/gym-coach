package com.company.gymme.reminder

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

interface ReminderStore {
    val settings: StateFlow<ReminderSettings>
    fun save(settings: ReminderSettings)
    fun clear()
}

class PrefsReminderStore @Inject constructor(@ApplicationContext context: Context) : ReminderStore {
    private val prefs = context.getSharedPreferences("reminder_prefs", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read(prefs))
    override val settings: StateFlow<ReminderSettings> = state

    override fun save(settings: ReminderSettings) {
        prefs.edit {
            putString(FREQUENCY, settings.frequency.name)
            putInt(CHECK_IN_DAY, settings.checkInDay.value)
            putInt(CHECK_IN_TIME, settings.checkInTime.toSecondOfDay())
            putBoolean(CHECK_IN_NOTIFY, settings.checkInNotify)
            putBoolean(SESSION_NOTIFY, settings.sessionNotify)
            putInt(SESSION_TIME, settings.sessionTime.toSecondOfDay())
            putLong(BANNER_HIDDEN, settings.bannerHiddenOn?.toEpochDay() ?: NO_DAY)
        }
        state.value = settings
    }

    override fun clear() {
        prefs.edit { clear() }
        state.value = ReminderSettings()
    }

    private companion object {
        const val FREQUENCY = "frequency"
        const val CHECK_IN_DAY = "check_in_day"
        const val CHECK_IN_TIME = "check_in_time"
        const val CHECK_IN_NOTIFY = "check_in_notify"
        const val SESSION_NOTIFY = "session_notify"
        const val SESSION_TIME = "session_time"
        const val BANNER_HIDDEN = "banner_hidden_on"
        const val NO_DAY = Long.MIN_VALUE

        fun read(prefs: SharedPreferences): ReminderSettings {
            val default = ReminderSettings()
            return ReminderSettings(
                frequency = CheckInFrequency.entries.firstOrNull { it.name == prefs.getString(FREQUENCY, null) }
                    ?: default.frequency,
                checkInDay = DayOfWeek.of(prefs.getInt(CHECK_IN_DAY, default.checkInDay.value)),
                checkInTime = time(prefs, CHECK_IN_TIME, default.checkInTime),
                checkInNotify = prefs.getBoolean(CHECK_IN_NOTIFY, false),
                sessionNotify = prefs.getBoolean(SESSION_NOTIFY, false),
                sessionTime = time(prefs, SESSION_TIME, default.sessionTime),
                bannerHiddenOn = prefs.getLong(BANNER_HIDDEN, NO_DAY).takeIf { it != NO_DAY }?.let(LocalDate::ofEpochDay),
            )
        }

        fun time(prefs: SharedPreferences, key: String, default: LocalTime): LocalTime =
            LocalTime.ofSecondOfDay(prefs.getInt(key, default.toSecondOfDay()).toLong())
    }
}
