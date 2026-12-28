package com.company.gymme.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiftDetailScreen(
    state: LiftDetailUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(state.name) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> Column(Modifier.padding(padding).fillMaxSize()) {}
            state.points.isEmpty() -> Text(
                stringResource(R.string.progress_lift_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Summary(state) }
                item { LiftChart(state) }
                items(state.points, key = { it.sessionId }) { point ->
                    PointRow(state.measure, point, locale)
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun Summary(state: LiftDetailUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.progress_lift_latest, bestText(state.measure, state.points.first())),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            pluralStringResource(R.plurals.progress_records, state.records, number(state.records)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LiftChart(state: LiftDetailUiState) {
    val chart = state.chartPoints
    val zone = ZoneId.systemDefault()
    val points = maxPerDay(chart, zone)
    if (points.size < 2) {
        Text(
            stringResource(R.string.progress_lift_chart_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val records = maxPerDay(chart.filter { it.isRecord }, zone)
    val whole = state.measure != LiftMeasure.WEIGHT
    ProgressChart(
        points = points,
        formatValue = if (whole) ProgressFormat::wholeAxis else ProgressFormat::weightAxis,
        wholeNumbers = whole,
        highlighted = records,
        description = stringResource(
            R.string.progress_lift_chart_cd,
            bestText(state.measure, chart.first()),
            bestText(state.measure, chart.last()),
        ),
    )
}

@Composable
private fun PointRow(measure: LiftMeasure, point: LiftPoint, locale: Locale) {
    val day = Instant.ofEpochMilli(point.startedAt).atZone(ZoneId.systemDefault()).toLocalDate()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(date(day, locale), style = MaterialTheme.typography.bodyLarge)
            Text(
                bestText(measure, point),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (point.isRecord) {
            Text(
                stringResource(R.string.progress_lift_record),
                style = MaterialTheme.typography.labelLarge,
                color = GymTheme.colors.accentText,
            )
        }
    }
}
