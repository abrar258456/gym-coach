package com.company.gymme.workout

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

/** Text formatting shared by the workout screens; digits are always Latin (0-9). */
object WorkoutFormat {
    /** Whole minutes between the two times, at least 1. */
    fun minutes(startedAt: Long, endedAt: Long): Int = ((endedAt - startedAt) / 60_000).toInt().coerceAtLeast(1)

    fun date(epochMs: Long, zone: ZoneId, locale: Locale): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            .withDecimalStyle(DecimalStyle.STANDARD)
            .format(Instant.ofEpochMilli(epochMs).atZone(zone))

    /** The time of day when [startedAt] is on the same day as [now], otherwise the date. */
    fun startLabel(startedAt: Long, now: Long, zone: ZoneId, locale: Locale): String {
        val start = Instant.ofEpochMilli(startedAt).atZone(zone)
        if (start.toLocalDate() != Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) {
            return date(startedAt, zone, locale)
        }
        return time(start.toLocalTime(), locale)
    }

    fun time(time: LocalTime, locale: Locale): String =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
            .withDecimalStyle(DecimalStyle.STANDARD)
            .format(time)

    /** "20" or "22.5": no trailing ".0" for whole kilograms. */
    fun weightText(kg: Double): String = BigDecimal.valueOf(kg).stripTrailingZeros().toPlainString()

    /** "12:05" or "1:02:05". */
    fun elapsed(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%d:%02d", m, s)
    }
}
