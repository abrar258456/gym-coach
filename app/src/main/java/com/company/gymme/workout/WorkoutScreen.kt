package com.company.gymme.workout

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.QuietButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.exercise.labelRes
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    state: WorkoutUiState,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onRequestDiscard: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onDismissDialogs: () -> Unit,
    onExtendRest: () -> Unit,
    onSkipRest: () -> Unit,
    onAddExercise: () -> Unit,
    onOpenExercise: (slot: Int) -> Unit,
    onDoLater: (slot: Int) -> Unit,
    onReplace: (slot: Int) -> Unit,
    onPickSwap: (exerciseId: String) -> Unit,
    onCloseSwap: () -> Unit,
    onAllowRestNotice: () -> Unit,
    onRefuseRestNotice: () -> Unit,
    onDone: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state.gone) { if (state.gone) onGone() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    val manualAt = state.manualStartedAt
                    if (manualAt != null) {
                        val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
                        Text(stringResource(R.string.past_workout_title, WorkoutFormat.date(manualAt, ZoneId.systemDefault(), locale)))
                    } else {
                        Text(state.elapsed.ifEmpty { stringResource(R.string.workout_title) })
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(52.dp, 52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    TextButton(onClick = onFinish, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                        Text(stringResource(R.string.workout_finish))
                    }
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.defaultMinSize(52.dp, 52.dp)) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.workout_discard)) },
                                onClick = { menuOpen = false; onRequestDiscard() },
                                modifier = Modifier.defaultMinSize(minHeight = 52.dp),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            state.rest?.let { RestBanner(it, onExtend = onExtendRest, onSkip = onSkipRest) }
        },
    ) { padding ->
        if (state.loading) {
            val loading = stringResource(R.string.status_loading)
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = loading })
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.askRestNotice) item(key = "rest_notice") { RestNoticeCard(onAllowRestNotice, onRefuseRestNotice) }
                if (state.rows.isEmpty()) {
                    item { Text(stringResource(R.string.workout_empty), style = MaterialTheme.typography.bodyLarge) }
                }
                items(state.rows, key = { it.slot }) { row ->
                    ExerciseCard(
                        row,
                        onClick = { onOpenExercise(row.slot) },
                        onDoLater = { onDoLater(row.slot) },
                        onReplace = { onReplace(row.slot) },
                    )
                }
                item {
                    Button(
                        onClick = onAddExercise,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                    ) { Text(stringResource(R.string.workout_add_exercise)) }
                }
            }
        }
    }

    state.swapOptions?.let { SwapDialog(it, state.language, onPickSwap, onCloseSwap, onBackToWorkout = onCloseSwap) }
    if (state.confirmDiscard) {
        ConfirmDialog(
            title = R.string.workout_discard_title,
            body = R.string.workout_discard_body,
            confirm = R.string.action_discard,
            dismiss = R.string.action_cancel,
            onConfirm = onConfirmDiscard,
            onDismiss = onDismissDialogs,
        )
    }
    if (state.confirmEmptyFinish) {
        ConfirmDialog(
            title = R.string.workout_empty_finish_title,
            body = R.string.workout_empty_finish_body,
            confirm = R.string.action_discard,
            dismiss = R.string.action_keep_going,
            onConfirm = onConfirmDiscard,
            onDismiss = onDismissDialogs,
        )
    }
    state.summary?.let { summary ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.workout_summary_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.workout_summary_body,
                        pluralStringResource(R.plurals.plural_minutes, summary.minutes, number(summary.minutes)),
                        pluralStringResource(R.plurals.plural_exercises, summary.exercises, number(summary.exercises)),
                        pluralStringResource(R.plurals.plural_sets, summary.sets, number(summary.sets)),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = onDone, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.action_done))
                }
            },
        )
    }
}

@Composable
private fun ExerciseCard(row: WorkoutExerciseRow, onClick: () -> Unit, onDoLater: () -> Unit, onReplace: () -> Unit) {
    GymCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            ExerciseCardText(row, Modifier.weight(1f))
            if (row.canDoLater || row.canReplace) RowMenu(row, onDoLater, onReplace)
        }
    }
}

/** The row's "⋯" menu: move the exercise to the end of the session, or replace it for today. */
@Composable
private fun RowMenu(row: WorkoutExerciseRow, onDoLater: () -> Unit, onReplace: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.defaultMinSize(52.dp, 52.dp)) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (row.canDoLater) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.busy_later)) },
                    onClick = { open = false; onDoLater() },
                    modifier = Modifier.defaultMinSize(minHeight = 52.dp),
                )
            }
            if (row.canReplace) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.busy_replace)) },
                    onClick = { open = false; onReplace() },
                    modifier = Modifier.defaultMinSize(minHeight = 52.dp),
                )
            }
        }
    }
}

/** Offers the rest timer as a notification, once; the vibration at the end works without it. */
@Composable
private fun RestNoticeCard(onAllow: () -> Unit, onRefuse: () -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.rest_notice_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.rest_notice_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(stringResource(R.string.plan_not_now), onRefuse, Modifier.weight(1f))
            QuietButton(stringResource(R.string.rest_notice_allow), onAllow, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ExerciseCardText(row: WorkoutExerciseRow, modifier: Modifier) {
    Column(
        modifier.defaultMinSize(minHeight = 52.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(row.name, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(row.equipment.labelRes()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            if (row.targetSets != null) {
                pluralStringResource(
                    R.plurals.workout_sets_of_target, row.targetSets, number(row.sets), number(row.targetSets),
                )
            } else {
                pluralStringResource(R.plurals.plural_sets, row.sets, number(row.sets))
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        if (row.stopped) {
            Text(
                stringResource(R.string.workout_stopped_pain),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun ConfirmDialog(
    @StringRes title: Int,
    @StringRes body: Int,
    @StringRes confirm: Int,
    @StringRes dismiss: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                Text(stringResource(confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                Text(stringResource(dismiss))
            }
        },
    )
}

// Latin digits in every language.
private fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
