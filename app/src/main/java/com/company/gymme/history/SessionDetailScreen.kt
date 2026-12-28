package com.company.gymme.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.text
import com.company.gymme.progress.model.SessionRecap
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.profile.model.Place
import com.company.gymme.ui.kit.Pill
import com.company.gymme.ui.kit.PillTone
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.StatTile
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.WorkoutFormat
import com.company.gymme.workout.model.Effort
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

/** Everything logged in one finished session; a hand-added session can be deleted here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    state: SessionDetailUiState,
    onOpenExercise: (String) -> Unit,
    onAskDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val zone = ZoneId.systemDefault()
    val recap = state.recap
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { if (recap != null) Text(sessionName(recap), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        if (recap == null) {
            if (state.loading) {
                Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            return@Scaffold
        }
        val warmup = state.exercises.filter { it.warmup }
        val working = state.exercises.filterNot { it.warmup }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "when") {
                Text(
                    stringResource(R.string.session_detail_when, WorkoutFormat.date(recap.startedAt, zone, locale), startTime(recap, zone, locale)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = GymTheme.colors.textDim,
                )
            }
            if (recap.manual || recap.place == Place.HOME) {
                item(key = "pills") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (recap.manual) Pill(stringResource(R.string.history_manual_pill), tone = PillTone.INFO)
                        if (recap.place == Place.HOME) Pill(stringResource(R.string.place_at_home_pill), tone = PillTone.INFO)
                    }
                }
            }
            item(key = "stats") { StatRow(recap) }
            if (warmup.isNotEmpty()) {
                item(key = "warmup_title") { SectionHeader(stringResource(R.string.session_detail_warmup), Modifier.padding(top = 4.dp)) }
                items(warmup, key = { "slot_${it.slot}" }) { ExerciseCard(it, onOpenExercise) }
            }
            if (working.isNotEmpty()) {
                item(key = "exercises_title") {
                    SectionHeader(stringResource(R.string.session_detail_exercises), Modifier.padding(top = 4.dp))
                }
                items(working, key = { "slot_${it.slot}" }) { ExerciseCard(it, onOpenExercise) }
            }
            if (recap.manual) {
                item(key = "delete") {
                    Column {
                        OutlinedButton(
                            onClick = onAskDelete,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp),
                        ) {
                            Text(stringResource(R.string.session_delete), color = MaterialTheme.colorScheme.error)
                        }
                        if (state.deleteFailed) {
                            Text(
                                stringResource(R.string.error_unknown),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.confirmDelete) {
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text(stringResource(R.string.session_delete_title)) },
            text = { Text(stringResource(R.string.session_delete_body)) },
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
private fun StatRow(recap: SessionRecap) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        StatTile(number(recap.minutes), stringResource(R.string.session_detail_stat_minutes), tile)
        StatTile(number(recap.exercises), stringResource(R.string.session_detail_exercises), tile)
        StatTile(number(recap.sets), stringResource(R.string.session_detail_stat_sets), tile)
        StatTile(number(recap.records), stringResource(R.string.home_stat_records), tile)
    }
}

@Composable
private fun ExerciseCard(exercise: DetailExercise, onOpenExercise: (String) -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (exercise.known) Modifier.clickable(role = Role.Button) { onOpenExercise(exercise.exerciseId) } else Modifier,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(exercise.name, style = MaterialTheme.typography.titleMedium)
        }
        val sets = exercise.targetSets
        val reps = exercise.targetReps
        if (sets != null && reps != null) {
            Text(
                stringResource(
                    R.string.session_detail_target,
                    stringResource(R.string.plan_sets_reps, number(sets), PlanLabels.reps(reps).text()),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
            )
        }
        if (exercise.sets.isEmpty()) {
            Text(
                stringResource(R.string.session_detail_no_sets),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            exercise.sets.forEach { SetRow(it, Modifier.padding(top = 8.dp)) }
        }
        if (exercise.stopped) {
            Text(
                stringResource(R.string.session_detail_stopped),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun SetRow(set: DetailSet, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GymTheme.colors.raised)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(setText(set), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (set.record) Pill(stringResource(R.string.session_detail_record), tone = PillTone.ACCENT)
        Text(stringResource(effortLabel(set.effort)), style = MaterialTheme.typography.labelLarge, color = effortColor(set.effort))
    }
}

/** "Set 2 · 25 kg × 8", "Set 1 · 15 reps per side" or "Set 1 · 30 s": the logger's set lines. */
@Composable
private fun setText(set: DetailSet): String {
    val n = number(set.number)
    val duration = set.durationSec
    val weight = set.weightKg
    val reps = set.reps ?: 0
    return when {
        duration != null -> stringResource(
            if (set.perSide) R.string.set_line_duration_side else R.string.set_line_duration, n, number(duration),
        )
        weight != null -> stringResource(
            if (set.perSide) R.string.set_line_weight_reps_side else R.string.set_line_weight_reps,
            n, WorkoutFormat.weightText(weight), number(reps),
        )
        else -> pluralStringResource(
            if (set.perSide) R.plurals.set_line_reps_side else R.plurals.set_line_reps, reps, n, number(reps),
        )
    }
}

private fun effortLabel(effort: Effort): Int = when (effort) {
    Effort.EASY -> R.string.effort_easy
    Effort.GOOD -> R.string.effort_good
    Effort.HARD -> R.string.effort_hard
    Effort.PAIN -> R.string.effort_pain
}

@Composable
private fun effortColor(effort: Effort): Color = when (effort) {
    Effort.EASY -> GymTheme.colors.info
    Effort.GOOD -> GymTheme.colors.accentText
    Effort.HARD -> GymTheme.colors.warn
    Effort.PAIN -> MaterialTheme.colorScheme.error
}

private fun startTime(recap: SessionRecap, zone: ZoneId, locale: Locale): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        .withDecimalStyle(DecimalStyle.STANDARD)
        .format(Instant.ofEpochMilli(recap.startedAt).atZone(zone))
