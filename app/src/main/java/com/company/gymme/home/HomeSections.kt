package com.company.gymme.home

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.home.model.DayState
import com.company.gymme.home.model.WeekDay
import com.company.gymme.profile.model.fullLabelRes
import com.company.gymme.profile.model.shortLabelRes
import com.company.gymme.progress.ProgressFormat
import com.company.gymme.progress.bestText
import com.company.gymme.progress.model.MonthRecap
import com.company.gymme.progress.monthName
import com.company.gymme.today.SessionSummary
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.kit.QuietButton
import com.company.gymme.ui.kit.StatTile
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.WorkoutFormat
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

// The Home page's sections below the session card: week strip, stat tiles, body, record, tip, recent sessions.

@Composable
internal fun WeekCard(home: HomeUiState) {
    GymCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            home.week.forEach { day -> DayColumn(day, Modifier.weight(1f)) }
        }
        val text = if (home.weekTarget == 0) {
            pluralStringResource(R.plurals.home_week_count, home.weekDone, number(home.weekDone))
        } else {
            pluralStringResource(R.plurals.home_week_progress, home.weekDone, number(home.weekDone), number(home.weekTarget))
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun DayColumn(day: WeekDay, modifier: Modifier) {
    val fullName = stringResource(day.date.dayOfWeek.fullLabelRes())
    val description = stringResource(
        when (day.state) {
            DayState.DONE -> R.string.home_day_done
            DayState.PLANNED -> R.string.home_day_planned
            DayState.MISSED -> R.string.home_day_missed
            DayState.REST -> R.string.home_day_rest
        },
        fullName,
    )
    val g = GymTheme.colors
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(day.date.dayOfWeek.shortLabelRes()),
            style = MaterialTheme.typography.labelSmall,
            color = if (day.isToday) MaterialTheme.colorScheme.onSurface else g.textDim,
            fontWeight = if (day.isToday) FontWeight.Bold else null,
            maxLines = 1,
        )
        val circle = Modifier.size(36.dp).let {
            when (day.state) {
                DayState.DONE -> it.background(g.accent, CircleShape)
                DayState.PLANNED -> it.border(2.dp, g.accentText, CircleShape)
                DayState.MISSED, DayState.REST -> it.background(g.raised, CircleShape)
            }
        }
        Box(circle, contentAlignment = Alignment.Center) {
            when (day.state) {
                DayState.DONE -> Icon(Icons.Filled.Check, contentDescription = null, tint = g.onAccent, modifier = Modifier.size(20.dp))
                DayState.MISSED -> Box(Modifier.size(6.dp).background(g.textDim, CircleShape))
                DayState.PLANNED, DayState.REST -> Unit
            }
        }
    }
}

@Composable
internal fun StatRow(home: HomeUiState) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        StatTile(number(home.workoutsThisMonth), stringResource(R.string.home_stat_month), tile)
        StatTile(number(home.streakWeeks), stringResource(R.string.home_stat_streak), tile)
        StatTile(number(home.prCount), stringResource(R.string.home_stat_records), tile)
    }
}

/** A card title with a chevron: the whole card opens another screen. */
@Composable
private fun LinkTitle(@StringRes title: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** Asks for the body check-in; [first] when there has never been one. */
@Composable
internal fun CheckInBanner(first: Boolean, onCheckIn: () -> Unit, onLater: () -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(if (first) R.string.home_check_in_first_title else R.string.home_check_in_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.home_check_in_body),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(stringResource(R.string.action_later), onLater, Modifier.weight(1f).heightIn(min = 56.dp))
            PrimaryButton(stringResource(R.string.checkin_do_short), onCheckIn, Modifier.weight(1f))
        }
    }
}

/** Last month in one line; the whole card opens its recap. */
@Composable
internal fun RecapCard(recap: MonthRecap, locale: Locale, onOpen: (YearMonth) -> Unit) {
    GymCard(Modifier.fillMaxWidth(), onClick = { onOpen(recap.month) }) {
        LinkTitle(R.string.recap_title)
        Text(
            listOf(
                monthName(recap.month, locale),
                pluralStringResource(R.plurals.plural_sessions, recap.sessions, number(recap.sessions)),
                pluralStringResource(R.plurals.progress_records, recap.records, number(recap.records)),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
internal fun BodyCard(home: HomeUiState, onOpenProgress: () -> Unit) {
    val body = home.body
    GymCard(Modifier.fillMaxWidth(), onClick = onOpenProgress) {
        LinkTitle(R.string.home_body_title)
        if (body.latestWeight == null && body.latestWaist == null) {
            Text(
                stringResource(if (home.lastCheckIn == null) R.string.home_body_empty else R.string.home_body_other),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
                modifier = Modifier.padding(top = 4.dp),
            )
            return@GymCard
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            body.latestWeight?.let { latest ->
                BodyValue(
                    label = stringResource(R.string.progress_weight_title),
                    value = stringResource(R.string.progress_value_kg, WorkoutFormat.weightText(latest)),
                    change = body.weightChange?.let { change ->
                        if (change == 0.0) {
                            stringResource(R.string.progress_no_change)
                        } else {
                            stringResource(R.string.progress_change_kg, ProgressFormat.signed(change, WorkoutFormat.weightText(abs(change))))
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            body.latestWaist?.let { latest ->
                BodyValue(
                    label = stringResource(R.string.progress_waist_title),
                    value = stringResource(R.string.progress_value_cm, number(latest)),
                    change = body.waistChange?.let { change ->
                        if (change == 0) {
                            stringResource(R.string.progress_no_change)
                        } else {
                            stringResource(R.string.progress_change_cm, ProgressFormat.signed(change.toDouble(), number(abs(change))))
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BodyValue(label: String, value: String, change: String?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = GymTheme.colors.textDim)
        Text(value, style = MaterialTheme.typography.headlineSmall)
        change?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = GymTheme.colors.textDim) }
    }
}

@Composable
internal fun RecordCardView(record: RecordCard, locale: Locale, zone: ZoneId, onOpenLift: (String) -> Unit) {
    GymCard(Modifier.fillMaxWidth(), onClick = { onOpenLift(record.exerciseId) }) {
        LinkTitle(R.string.home_record_title)
        Text(record.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
        Text(bestText(record.measure, record.point), style = MaterialTheme.typography.headlineSmall)
        Text(
            WorkoutFormat.date(record.point.startedAt, zone, locale),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
        )
    }
}

@Composable
internal fun TipCard(tipIndex: Int) {
    val tips = stringArrayResource(R.array.home_tips)
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.home_tip_title), style = MaterialTheme.typography.titleMedium)
        Text(
            tips[tipIndex.coerceIn(0, tips.lastIndex)],
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
internal fun RecentCard(recent: List<SessionSummary>, locale: Locale, zone: ZoneId, onOpenSession: (String) -> Unit) {
    if (recent.isEmpty()) {
        GymCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.today_recent_empty), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        recent.forEachIndexed { index, s ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            // Each row opens the session's detail.
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button) { onOpenSession(s.id) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(
                        R.string.today_recent_item,
                        WorkoutFormat.date(s.startedAt, zone, locale),
                        pluralStringResource(R.plurals.plural_minutes, s.minutes, number(s.minutes)),
                        pluralStringResource(R.plurals.plural_exercises, s.exercises, number(s.exercises)),
                        pluralStringResource(R.plurals.plural_sets, s.sets, number(s.sets)),
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GymTheme.colors.textDim)
            }
        }
    }
}

// Latin digits in every language.
internal fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
