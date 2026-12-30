package com.company.gymme.workout

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.exercise.ExerciseSetupSteps
import com.company.gymme.exercise.labelRes
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Measure
import com.company.gymme.plan.text
import com.company.gymme.programme.WeightTips
import com.company.gymme.ui.NumberStepper
import com.company.gymme.ui.VideoOnDemand
import com.company.gymme.ui.figure.FigureAnimation
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.QuietButton
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.ProgressionReason
import com.company.gymme.workout.model.WorkoutDefaults
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseLoggerScreen(
    state: LoggerUiState,
    onBack: () -> Unit,
    onWeight: (String) -> Unit,
    onReps: (String) -> Unit,
    onDuration: (String) -> Unit,
    onLogSet: () -> Unit,
    onEffort: (Effort) -> Unit,
    onCancelEffort: () -> Unit,
    onUndo: () -> Unit,
    onToggleShowHow: () -> Unit,
    onOpenWeightHelp: () -> Unit,
    onCloseWeightHelp: () -> Unit,
    onStartStopwatch: () -> Unit,
    onStopStopwatch: () -> Unit,
    onOpenSwap: () -> Unit,
    onPickSwap: (exerciseId: String) -> Unit,
    onCloseSwap: () -> Unit,
    onOpenBusy: () -> Unit,
    onCloseBusy: () -> Unit,
    onDoLater: () -> Unit,
    onReplaceForToday: () -> Unit,
    onBackToWorkout: () -> Unit,
    onExtendRest: () -> Unit,
    onSkipRest: () -> Unit,
    onOpenVideoExternally: (String) -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state.gone) { if (state.gone) onGone() }
    val exercise = state.exercise

    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(exercise?.name?.forLanguage(state.language).orEmpty()) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(52.dp, 52.dp)) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                    },
                )
                state.rest?.let { RestBanner(it, onExtend = onExtendRest, onSkip = onSkipRest) }
            }
        },
        bottomBar = {
            if (!state.loading && !state.stopped && exercise != null) {
                LogBar(state, onLogSet, onEffort, onCancelEffort)
            }
        },
    ) { padding ->
        if (state.notFound) {
            Text(
                stringResource(R.string.exercise_not_found),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding).padding(16.dp),
            )
        } else if (state.loading || exercise == null) {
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
                if (state.stopped) {
                    item { PainCard(state.painCard, state.canSwap, onOpenSwap, onBackToWorkout) }
                }
                state.target?.let { target -> item { TargetLine(target) } }
                item {
                    ShowHow(exercise, state, onToggleShowHow, onOpenVideoExternally)
                }
                if (state.canMarkBusy) {
                    item {
                        QuietButton(
                            text = stringResource(R.string.busy_button),
                            onClick = onOpenBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (state.weightHelp) {
                    item {
                        TextButton(onClick = onOpenWeightHelp, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                            Text(stringResource(R.string.logger_weight_help))
                        }
                    }
                }
                if (!state.stopped) {
                    item { SetInputs(exercise, state, onWeight, onReps, onDuration, onStartStopwatch, onStopStopwatch) }
                }
                items(state.sets, key = { it.id }) { set ->
                    Text(setLine(set, exercise), style = MaterialTheme.typography.bodyLarge)
                }
                if (state.canUndo) {
                    item {
                        TextButton(onClick = onUndo, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                            Text(stringResource(R.string.logger_undo))
                        }
                    }
                }
            }
        }
    }

    if (state.busySheet) BusySheet(onDoLater, onReplaceForToday, onCloseBusy)
    if (state.weightHelpOpen) WeightHelpDialog(onCloseWeightHelp)
    state.swapOptions?.let { options -> SwapDialog(options, state.language, onPickSwap, onCloseSwap, onBackToWorkout) }
}

/** The machine is taken: wait for it at the end of the session, or replace it for today only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BusySheet(onDoLater: () -> Unit, onReplace: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.busy_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            BusyRow(stringResource(R.string.busy_later), stringResource(R.string.busy_later_body), onDoLater)
            BusyRow(stringResource(R.string.busy_replace), stringResource(R.string.busy_replace_body), onReplace)
        }
    }
}

@Composable
private fun BusyRow(title: String, body: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
    }
}

@Composable
private fun ShowHow(
    exercise: Exercise,
    state: LoggerUiState,
    onToggle: () -> Unit,
    onOpenVideoExternally: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onToggle, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
            Text(stringResource(if (state.showHowExpanded) R.string.logger_hide_how else R.string.logger_show_how))
        }
        if (state.showHowExpanded) {
            FigureAnimation(exercise.id, exercise.name.forLanguage(state.language), Modifier.fillMaxWidth())
            ExerciseSetupSteps(exercise, state.language)
            state.videoId?.let { VideoOnDemand(it, onOpenVideoExternally) }
        }
    }
}

/** "Target: 3 × 8–12", shown right under the exercise name. */
@Composable
private fun TargetLine(target: LoggerTarget) {
    Text(
        stringResource(R.string.logger_target, number(target.sets), target.reps.text()),
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun SetInputs(
    exercise: Exercise,
    state: LoggerUiState,
    onWeight: (String) -> Unit,
    onReps: (String) -> Unit,
    onDuration: (String) -> Unit,
    onStartStopwatch: () -> Unit,
    onStopStopwatch: () -> Unit,
) {
    val perSide = exercise.measure == Measure.REPS_PER_SIDE || exercise.measure == Measure.DURATION_PER_SIDE_SEC
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.nextSet?.let { n ->
            state.target?.let { target ->
                Text(
                    stringResource(R.string.logger_set_of, number(n), number(target.sets)),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        if (WorkoutDefaults.hasWeight(exercise)) {
            val step = WorkoutDefaults.weightStep(exercise)
            NumberStepper(
                value = state.weightText,
                onValueChange = onWeight,
                step = step,
                range = WorkoutDefaults.WEIGHT_RANGE,
                label = stringResource(R.string.logger_weight),
                unit = stringResource(R.string.unit_kg),
                initial = step,
            )
            when {
                state.bodyweightOk -> Hint(R.string.logger_bodyweight_ok)
                exercise.equipment == Equipment.DUMBBELL -> Hint(R.string.logger_weight_dumbbell_hint)
            }
            if (state.hint?.reason == ProgressionReason.STARTING_LOAD) {
                Hint(R.string.logger_starting_load)
                Hint(R.string.logger_start_light)
            } else if (state.weightText.isBlank()) {
                Hint(R.string.logger_start_light)
            }
        }
        if (WorkoutDefaults.isDuration(exercise)) {
            val range = WorkoutDefaults.DURATION_RANGE
            NumberStepper(
                value = state.durationText,
                onValueChange = onDuration,
                step = WorkoutDefaults.durationStep(exercise).toDouble(),
                range = range.first.toDouble()..range.last.toDouble(),
                label = stringResource(if (perSide) R.string.logger_duration_per_side else R.string.logger_duration),
                unit = null,
            )
            val running = state.stopwatchSec
            if (running == null) {
                OutlinedButton(
                    onClick = onStartStopwatch,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                ) { Text(stringResource(R.string.logger_start_timer)) }
            } else {
                FilledTonalButton(
                    onClick = onStopStopwatch,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                ) { Text(stringResource(R.string.logger_stop_timer, WorkoutFormat.elapsed(running * 1000L))) }
            }
        } else {
            val range = WorkoutDefaults.REPS_RANGE
            NumberStepper(
                value = state.repsText,
                onValueChange = onReps,
                step = 1.0,
                range = range.first.toDouble()..range.last.toDouble(),
                label = stringResource(if (perSide) R.string.logger_reps_per_side else R.string.logger_reps),
                unit = null,
            )
        }
        // The starting load is explained next to the weight field.
        state.hint?.takeIf { it.reason != ProgressionReason.STARTING_LOAD }?.let { ProgressionHintText(it, perSide) }
    }
}

/** Why the numbers above changed, in small text under the inputs. */
@Composable
private fun ProgressionHintText(hint: ProgressionHint, perSide: Boolean) {
    val amount = when {
        hint.weightKg != null -> stringResource(R.string.summary_weight, WorkoutFormat.weightText(hint.weightKg))
        hint.reps != null -> pluralStringResource(
            if (perSide) R.plurals.progression_reps_side else R.plurals.progression_reps, hint.reps, number(hint.reps),
        )
        hint.seconds != null -> stringResource(
            if (perSide) R.string.seconds_single_side else R.string.seconds_single, number(hint.seconds),
        )
        else -> ""
    }
    val text = when (hint.reason) {
        ProgressionReason.EASY_STEP -> stringResource(R.string.progression_easy, amount)
        ProgressionReason.START_HEAVIER -> stringResource(R.string.progression_start_heavier, amount)
        ProgressionReason.LEARNING_CAP -> stringResource(R.string.progression_learning_cap)
        ProgressionReason.STARTING_LOAD -> stringResource(R.string.logger_starting_load)
        ProgressionReason.LIGHTER_WEEK -> stringResource(R.string.progression_lighter_week)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Hint(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** "Log set", then the four efforts as a 2×2 grid; kept at the bottom, within thumb reach. */
@Composable
private fun LogBar(
    state: LoggerUiState,
    onLogSet: () -> Unit,
    onEffort: (Effort) -> Unit,
    onCancelEffort: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.choosingEffort) {
                Text(stringResource(R.string.logger_effort_question), style = MaterialTheme.typography.titleMedium)
                listOf(listOf(Effort.EASY, Effort.GOOD), listOf(Effort.HARD, Effort.PAIN)).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { effort -> EffortButton(effort, onEffort, Modifier.weight(1f)) }
                    }
                }
                TextButton(
                    onClick = onCancelEffort,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            } else {
                Button(
                    onClick = onLogSet,
                    enabled = state.canLog,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                ) { Text(stringResource(R.string.logger_log_set)) }
            }
        }
    }
}

@Composable
private fun EffortButton(effort: Effort, onEffort: (Effort) -> Unit, modifier: Modifier) {
    val colors = if (effort == Effort.PAIN) {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        )
    } else {
        ButtonDefaults.filledTonalButtonColors()
    }
    Button(
        onClick = { onEffort(effort) },
        colors = colors,
        modifier = modifier.defaultMinSize(minHeight = 52.dp),
    ) { Text(stringResource(effort.labelRes())) }
}

/** Shown while the exercise is stopped, so swapping (when [canSwap]: never after cardio) and leaving stay reachable. */
@Composable
private fun PainCard(showAdvice: Boolean, canSwap: Boolean, onSwap: () -> Unit, onBackToWorkout: () -> Unit) {
    GymCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.logger_stopped), style = MaterialTheme.typography.labelLarge)
            if (showAdvice) {
                Text(stringResource(R.string.pain_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.pain_body), style = MaterialTheme.typography.bodyLarge)
            }
            if (canSwap) {
                Button(onClick = onSwap, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.pain_swap))
                }
            }
            OutlinedButton(
                onClick = onBackToWorkout,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
            ) { Text(stringResource(R.string.pain_back)) }
        }
    }
}

/** "How to pick the weight", the same advice as the Programme card. */
@Composable
private fun WeightHelpDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.weight_card_title)) },
        text = { WeightTips(Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = onClose, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                Text(stringResource(R.string.action_ok))
            }
        },
    )
}

/** The alternatives of an exercise, also used by the workout overview. */
@Composable
internal fun SwapDialog(
    options: List<Exercise>,
    language: String,
    onPick: (String) -> Unit,
    onClose: () -> Unit,
    onBackToWorkout: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.swap_title)) },
        text = {
            if (options.isEmpty()) {
                Text(stringResource(R.string.swap_none))
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { option ->
                        TextButton(
                            onClick = { onPick(option.id) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(option.name.forLanguage(language), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    stringResource(option.equipment.labelRes()),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (options.isEmpty()) {
                TextButton(onClick = onBackToWorkout, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.pain_back))
                }
            } else {
                TextButton(onClick = onClose, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

/** "Set 1 · 20 kg × 10 · Good", with the per-side and duration variants; digits are Latin. */
@Composable
private fun setLine(set: LoggedSet, exercise: Exercise): String {
    val n = number(set.setNumber)
    val perSide = exercise.measure == Measure.REPS_PER_SIDE || exercise.measure == Measure.DURATION_PER_SIDE_SEC
    val duration = set.durationSec
    val reps = set.reps ?: 0
    val weight = set.weightKg
    val line = when {
        duration != null -> stringResource(
            if (perSide) R.string.set_line_duration_side else R.string.set_line_duration,
            n, number(duration),
        )
        weight != null && WorkoutDefaults.hasWeight(exercise) -> stringResource(
            if (perSide) R.string.set_line_weight_reps_side else R.string.set_line_weight_reps,
            n, WorkoutFormat.weightText(weight), number(reps),
        )
        else -> pluralStringResource(
            if (perSide) R.plurals.set_line_reps_side else R.plurals.set_line_reps,
            reps, n, number(reps),
        )
    }
    return stringResource(R.string.set_line_effort, line, stringResource(set.effort.labelRes()))
}

@StringRes
private fun Effort.labelRes(): Int = when (this) {
    Effort.EASY -> R.string.effort_easy
    Effort.GOOD -> R.string.effort_good
    Effort.HARD -> R.string.effort_hard
    Effort.PAIN -> R.string.effort_pain
}

// Latin digits in every language.
private fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
