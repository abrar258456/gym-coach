package com.company.gymme.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.labelRes
import com.company.gymme.progress.model.MonthRecap
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.Pill
import com.company.gymme.ui.kit.StatTile
import com.company.gymme.ui.theme.GymTheme
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

/** "December 2026", capitalised where the language does it at the start of a line. */
internal fun monthName(month: YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern("LLLL yyyy", locale).withDecimalStyle(DecimalStyle.STANDARD)
        .format(month.atDay(1)).replaceFirstChar { it.titlecase(locale) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthRecapScreen(
    state: MonthRecapUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recap_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        val recap = state.recap
        if (recap == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.loading) CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MonthRow(recap.month, state, onPrevious, onNext)
            Text(message(recap, state.current), style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                StatTile(number(recap.sessions), stringResource(R.string.recap_sessions), tile)
                StatTile(number(recap.minutes), stringResource(R.string.recap_minutes), tile)
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                StatTile(number(recap.sets), stringResource(R.string.recap_sets), tile)
                StatTile(number(recap.records), stringResource(R.string.home_stat_records), tile)
            }
            if (recap.topAreas.isNotEmpty()) AreasCard(recap)
            BodyChangesCard(recap)
        }
    }
}

@Composable
private fun MonthRow(month: YearMonth, state: MonthRecapUiState, onPrevious: () -> Unit, onNext: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, enabled = state.hasPrevious, modifier = Modifier.size(52.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.recap_previous))
        }
        Text(
            monthName(month, locale),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNext, enabled = state.hasNext, modifier = Modifier.size(52.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.recap_next))
        }
    }
}

/** Never points out a month with fewer sessions than the one before. */
@Composable
private fun message(recap: MonthRecap, current: Boolean): String {
    val more = recap.sessions - recap.previousSessions
    return when {
        recap.sessions == 0 -> stringResource(if (current) R.string.recap_none_yet else R.string.recap_none)
        recap.previousSessions > 0 && more > 0 -> pluralStringResource(R.plurals.recap_more, more, number(more))
        else -> stringResource(R.string.recap_keep_going)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AreasCard(recap: MonthRecap) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.recap_areas), style = MaterialTheme.typography.titleMedium)
        FlowRow(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { recap.topAreas.forEach { Pill(stringResource(it.labelRes())) } }
    }
}

@Composable
private fun BodyChangesCard(recap: MonthRecap) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.progress_body_title), style = MaterialTheme.typography.titleMedium)
        if (recap.bodyChanges.isEmpty()) {
            Text(
                stringResource(R.string.recap_no_body),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        recap.bodyChanges.forEach { (measure, change) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(measure.labelRes()), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(measureChange(measure, change), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
