package com.company.gymme.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.text
import com.company.gymme.progress.model.SessionRecap
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.profile.model.Place
import com.company.gymme.ui.kit.Pill
import com.company.gymme.ui.kit.PillTone
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.WorkoutFormat
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

/** Every finished session, grouped by month, and the way to add one done without the app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onOpen: (String) -> Unit,
    onAddPast: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val zone = ZoneId.systemDefault()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.count == 0) {
                item(key = "empty") {
                    Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyLarge, color = GymTheme.colors.textDim)
                }
            } else {
                item(key = "summary") {
                    Text(
                        stringResource(
                            R.string.history_summary,
                            pluralStringResource(R.plurals.plural_sessions, state.count, number(state.count)),
                            durationText(state.totalMinutes),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = GymTheme.colors.textDim,
                    )
                }
            }
            state.months.forEach { month ->
                item(key = "month_${month.month}") {
                    SectionHeader(monthTitle(month.month, locale), Modifier.padding(top = 4.dp))
                }
                items(month.sessions, key = { it.id }) { recap -> SessionRow(recap, locale, zone, onOpen) }
            }
            item(key = "add") { AddPastCard(state.sessionInProgress, onAddPast) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionRow(recap: SessionRecap, locale: Locale, zone: ZoneId, onOpen: (String) -> Unit) {
    GymCard(Modifier.fillMaxWidth(), onClick = { onOpen(recap.id) }) {
        Text(sessionName(recap), style = MaterialTheme.typography.titleMedium)
        Text(
            recapLine(recap, locale, zone),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 2.dp),
        )
        val atHome = recap.place == Place.HOME
        if (recap.records > 0 || recap.manual || atHome) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                if (recap.records > 0) {
                    Pill(
                        pluralStringResource(R.plurals.history_records_pill, recap.records, number(recap.records)),
                        tone = PillTone.ACCENT,
                    )
                }
                if (recap.manual) Pill(stringResource(R.string.history_manual_pill), tone = PillTone.INFO)
                if (atHome) Pill(stringResource(R.string.place_at_home_pill), tone = PillTone.INFO)
            }
        }
    }
}

@Composable
private fun AddPastCard(sessionInProgress: Boolean, onAddPast: () -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.history_add_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.history_add_body),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        PrimaryButton(
            stringResource(R.string.history_add_action),
            onAddPast,
            Modifier.fillMaxWidth().padding(top = 12.dp),
            enabled = !sessionInProgress,
        )
        if (sessionInProgress) {
            Text(
                stringResource(R.string.history_add_busy),
                style = MaterialTheme.typography.bodySmall,
                color = GymTheme.colors.warn,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** The plan day's label ("Upper A", "Full body B"…), or "Free session" for a session outside the plan. */
@Composable
internal fun sessionName(recap: SessionRecap): String =
    recap.planDayIndex?.let { PlanLabels.dayName(it, recap.planDayName).text() } ?: stringResource(R.string.history_free_session)

/** "12 Nov 2026 · 45 min · 5 exercises · 14 sets", like the recent sessions on Home. */
@Composable
private fun recapLine(recap: SessionRecap, locale: Locale, zone: ZoneId): String = stringResource(
    R.string.today_recent_item,
    WorkoutFormat.date(recap.startedAt, zone, locale),
    pluralStringResource(R.plurals.plural_minutes, recap.minutes, number(recap.minutes)),
    pluralStringResource(R.plurals.plural_exercises, recap.exercises, number(recap.exercises)),
    pluralStringResource(R.plurals.plural_sets, recap.sets, number(recap.sets)),
)

/** "2 h 05" from 60 minutes on, else "45 min". */
@Composable
private fun durationText(minutes: Int): String =
    if (minutes >= 60) {
        stringResource(R.string.history_duration_hm, number(minutes / 60), String.format(Locale.ROOT, "%02d", minutes % 60))
    } else {
        pluralStringResource(R.plurals.plural_minutes, minutes, number(minutes))
    }

/** "November 2026" in the app language, first letter capitalised, Latin digits. */
private fun monthTitle(month: YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        .withDecimalStyle(DecimalStyle.STANDARD)
        .format(month)
        .replaceFirstChar { it.titlecase(locale) }

// Latin digits in every language.
internal fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
