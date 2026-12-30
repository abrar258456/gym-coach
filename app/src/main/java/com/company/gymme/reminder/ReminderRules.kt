package com.company.gymme.reminder

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** How often the body check-in comes back. [minGapDays]: a chosen weekday closer than this to the last one is skipped. */
enum class CheckInFrequency(val minGapDays: Long?) {
    WEEKLY(4),
    EVERY_TWO_WEEKS(11),
    MONTHLY(27),
    NEVER(null),
}

/** The user's reminder choices, kept on this phone. Without any choice nothing is ever posted as a notification. */
data class ReminderSettings(
    val frequency: CheckInFrequency = CheckInFrequency.WEEKLY,
    val checkInDay: DayOfWeek = DayOfWeek.SUNDAY,
    val checkInTime: LocalTime = LocalTime.of(9, 0),
    val checkInNotify: Boolean = false,
    val sessionNotify: Boolean = false,
    val sessionTime: LocalTime = LocalTime.of(17, 0),
    /** The day the Home banner was put off with "Later". */
    val bannerHiddenOn: LocalDate? = null,
)

enum class ReminderKind { CHECK_IN, SESSION }

/** When the reminders are due; pure. */
object ReminderRules {
    /** A session reminder later than this is pointless; a check-in one is fine until the end of its day. */
    private const val SESSION_MAX_LATE_HOURS = 3L

    /** The first day the next check-in is asked for; null when never. Without a check-in yet, [today]. */
    fun checkInDueDate(last: LocalDate?, settings: ReminderSettings, today: LocalDate): LocalDate? {
        val gap = settings.frequency.minGapDays ?: return null
        if (last == null) return today
        return last.plusDays(gap).with(TemporalAdjusters.nextOrSame(settings.checkInDay))
    }

    fun isCheckInDue(last: LocalDate?, settings: ReminderSettings, today: LocalDate): Boolean =
        checkInDueDate(last, settings, today)?.let { it <= today } == true

    /** [isCheckInDue], unless the banner was put off today. */
    fun showsBanner(last: LocalDate?, settings: ReminderSettings, today: LocalDate): Boolean =
        settings.bannerHiddenOn != today && isCheckInDue(last, settings, today)

    /** The next moment to look at [kind], strictly after [now]; null when its notification is off. */
    fun nextLook(kind: ReminderKind, settings: ReminderSettings, now: LocalDateTime): LocalDateTime? = when (kind) {
        ReminderKind.CHECK_IN -> if (!settings.checkInNotify || settings.frequency == CheckInFrequency.NEVER) {
            null
        } else {
            val day = now.toLocalDate().with(TemporalAdjusters.nextOrSame(settings.checkInDay))
            day.atTime(settings.checkInTime).let { if (it > now) it else it.plusWeeks(1) }
        }
        ReminderKind.SESSION -> if (!settings.sessionNotify) {
            null
        } else {
            now.toLocalDate().atTime(settings.sessionTime).let { if (it > now) it else it.plusDays(1) }
        }
    }

    /** Whether a look meant for [target] still makes sense at [now]: the same day, and not too late for a session. */
    fun isOnTime(kind: ReminderKind, target: LocalDateTime, now: LocalDateTime): Boolean =
        now >= target && now.toLocalDate() == target.toLocalDate() &&
            (kind == ReminderKind.CHECK_IN || now <= target.plusHours(SESSION_MAX_LATE_HOURS))
}
