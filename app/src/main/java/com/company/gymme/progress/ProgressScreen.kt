package com.company.gymme.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.progress.model.GroupPeriod
import com.company.gymme.progress.model.MeasureTrend
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.StatTile
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.WorkoutFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@Composable
fun ProgressScreen(
    state: ProgressUiState,
    groups: MuscleGroupsUiState,
    onGroupPeriod: (GroupPeriod) -> Unit,
    onOpenGroups: () -> Unit,
    onCheckIn: () -> Unit,
    onOpenRecap: () -> Unit,
    onAskDelete: (LocalDate) -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onOpenLift: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBadges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    if (state.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                Text(stringResource(R.string.nav_progress), style = MaterialTheme.typography.headlineMedium)
            }
            item(key = "summary") { SummaryRow(state) }
            item(key = "sessions") {
                LinkCard(
                    stringResource(R.string.progress_history_card),
                    pluralStringResource(R.plurals.plural_sessions, state.sessionCount, number(state.sessionCount)),
                    onOpenHistory,
                )
            }
            item(key = "badges") { LinkCard(stringResource(R.string.badges_title), badgesSummary(state.badges), onOpenBadges) }
            item(key = "recap") { LinkCard(stringResource(R.string.recap_title), stringResource(R.string.recap_body), onOpenRecap) }
            if (!groups.loading) {
                item(key = "groups") { MuscleGroupsCard(groups, onGroupPeriod, onOpenDetail = onOpenGroups) }
            }

            item(key = "body_title") { SectionHeader(stringResource(R.string.progress_body_title)) }
            item(key = "body") { BodyCards(state) }
            item(key = "add") {
                PrimaryButton(
                    text = stringResource(R.string.checkin_do),
                    onClick = onCheckIn,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.metrics.isNotEmpty()) {
                item(key = "history_title") { SectionHeader(stringResource(R.string.progress_history_title)) }
                item(key = "history") {
                    GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        Column {
                            val rows = state.metrics.asReversed()
                            rows.forEachIndexed { index, metric ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                HistoryRow(metric, date(metric.date, locale), onAskDelete)
                            }
                        }
                    }
                }
            }

            item(key = "lifts_title") { SectionHeader(stringResource(R.string.progress_lifts_title)) }
            if (state.lifts.isEmpty()) {
                item(key = "lifts_empty") { EmptyLine(R.string.progress_lifts_empty) }
            } else {
                item(key = "lifts") {
                    GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        Column {
                            state.lifts.forEachIndexed { index, row ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                LiftListRow(row, onOpenLift)
                            }
                        }
                    }
                }
            }
        }
    }

    state.deleteCandidate?.let { day ->
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text(stringResource(R.string.progress_delete_title)) },
            text = { Text(stringResource(R.string.progress_delete_body, date(day, locale))) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete, modifier = Modifier.heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.progress_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete, modifier = Modifier.heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SummaryRow(state: ProgressUiState) {
    val summary = state.summary
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        StatTile(number(summary?.workoutsThisMonth ?: 0), stringResource(R.string.home_stat_month), tile)
        StatTile(number(summary?.streakWeeks ?: 0), stringResource(R.string.home_stat_streak), tile)
        StatTile(number(summary?.prCount ?: 0), stringResource(R.string.home_stat_records), tile)
    }
}

/** A way to another screen: a title, one line and a chevron. */
@Composable
private fun LinkCard(title: String, body: String, onClick: () -> Unit) {
    GymCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GymTheme.colors.textDim)
        }
    }
}

@Composable
private fun EmptyLine(res: Int) {
    Text(
        stringResource(res),
        style = MaterialTheme.typography.bodyLarge,
        color = GymTheme.colors.textDim,
    )
}

@Composable
private fun BodyCards(state: ProgressUiState) {
    if (state.metrics.isEmpty()) {
        EmptyLine(R.string.progress_body_empty)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        state.trends.filter { it.measure in CHARTED }.forEach { trend ->
            val weight = trend.measure == BodyMeasure.WEIGHT
            BodyCard(
                title = stringResource(trend.measure.labelRes()),
                value = measureValue(trend.measure, trend.latest),
                change = trend.change?.let { measureChangeSinceStart(trend.measure, it) },
                points = state.metrics.mapNotNull { m -> m.value(trend.measure)?.let { m.date to it } },
                formatValue = if (weight) ProgressFormat::weightAxis else ProgressFormat::wholeAxis,
                wholeNumbers = !weight,
                description = { first, last ->
                    stringResource(if (weight) R.string.progress_chart_weight_cd else R.string.progress_chart_waist_cd, first, last)
                },
            )
        }
        val others = state.trends.filter { it.measure !in CHARTED }
        if (others.isNotEmpty()) OtherMeasuresCard(others)
    }
}

/** The measures drawn as a chart; the others are lines, or the page would be seven charts long. */
private val CHARTED = setOf(BodyMeasure.WEIGHT, BodyMeasure.WAIST)

@Composable
private fun OtherMeasuresCard(trends: List<MeasureTrend>) {
    GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Column {
            trends.forEachIndexed { index, trend ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(trend.measure.labelRes()), style = MaterialTheme.typography.titleMedium)
                        trend.change?.let {
                            Text(
                                measureChangeSinceStart(trend.measure, it),
                                style = MaterialTheme.typography.bodyMedium,
                                color = GymTheme.colors.textDim,
                            )
                        }
                    }
                    Text(measureValue(trend.measure, trend.latest), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun BodyCard(
    title: String,
    value: String,
    change: String?,
    points: List<Pair<LocalDate, Double>>,
    formatValue: (Double) -> String,
    description: @Composable (first: String, last: String) -> String,
    wholeNumbers: Boolean = false,
) {
    GymCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(value, style = MaterialTheme.typography.headlineSmall)
            change?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
            }
            if (points.size >= 2) {
                ProgressChart(
                    points = points,
                    formatValue = formatValue,
                    wholeNumbers = wholeNumbers,
                    description = description(formatValue(points.first().second), formatValue(points.last().second)),
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                Text(
                    stringResource(R.string.progress_chart_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = GymTheme.colors.textDim,
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(metric: BodyMetric, dateText: String, onAskDelete: (LocalDate) -> Unit) {
    // A weight speaks for itself; a length needs its name.
    val values = BodyMeasure.entries.mapNotNull { measure ->
        metric.value(measure)?.let {
            val value = measureValue(measure, it)
            if (measure == BodyMeasure.WEIGHT) value
            else stringResource(R.string.measure_named, stringResource(measure.labelRes()), value)
        }
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(dateText, style = MaterialTheme.typography.bodyLarge)
            Text(values, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
        }
        IconButton(onClick = { onAskDelete(metric.date) }, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.progress_delete_cd, dateText))
        }
    }
}

@Composable
private fun LiftListRow(row: LiftRow, onOpenLift: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpenLift(row.exerciseId) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.name, style = MaterialTheme.typography.titleMedium)
            Text(
                bestText(row.series.measure, row.series.latest),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
            )
        }
        val records = row.series.records
        if (records > 0) {
            Text(
                pluralStringResource(R.plurals.progress_records, records, number(records)),
                style = MaterialTheme.typography.labelLarge,
                color = GymTheme.colors.accentText,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GymTheme.colors.textDim)
    }
}

internal fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)

internal fun date(day: LocalDate, locale: Locale): String {
    val zone = ZoneId.systemDefault()
    return WorkoutFormat.date(day.atStartOfDay(zone).toInstant().toEpochMilli(), zone, locale)
}
