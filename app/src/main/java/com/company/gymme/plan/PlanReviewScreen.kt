package com.company.gymme.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import com.company.gymme.ui.kit.GymCard
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.plan.ai.AiPlanFailure
import com.company.gymme.profile.model.fullLabelRes
import com.company.gymme.profile.model.shortLabelRes
import com.company.gymme.ui.ChoiceChips
import com.company.gymme.ui.kit.SegmentedChoice
import java.time.DayOfWeek
import java.util.Locale

/** The next-block review's choice between the offered days and the current ones. */
data class NextBlockActions(
    val onExtraDays: () -> Unit,
    val onKeepDays: () -> Unit,
    val onToggleDay: (DayOfWeek) -> Unit,
)

/** Title for the plan review screen; an AI failure keeps the AI title. */
internal fun planReviewTitleRes(state: PlanReviewUiState): Int = when {
    state.nextBlock != null -> R.string.plan_review_next_title
    state.update -> R.string.plan_review_update_title
    state.aiBuilding || state.aiPlan || state.aiFailure != null -> R.string.plan_review_title_ai
    else -> R.string.plan_review_title
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanReviewScreen(
    state: PlanReviewUiState,
    onAccept: () -> Unit,
    onNotNow: () -> Unit,
    onKeepCurrent: () -> Unit,
    onRetry: () -> Unit,
    onUseStarter: () -> Unit,
    onErrorShown: () -> Unit,
    onOpenExercise: (String) -> Unit,
    onBack: () -> Unit,
    nextBlockActions: NextBlockActions,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val errorText = stringResource(R.string.plan_error)
    LaunchedEffect(state.actionFailed) {
        if (state.actionFailed) {
            snackbar.showSnackbar(errorText)
            onErrorShown()
        }
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(planReviewTitleRes(state)))
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.phase) {
                PlanReviewPhase.LOADING -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    if (state.aiBuilding) {
                        Text(
                            stringResource(R.string.plan_review_ai_building),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            stringResource(R.string.plan_review_ai_wait),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                PlanReviewPhase.ERROR -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val message = when (state.aiFailure) {
                        AiPlanFailure.OFFLINE -> R.string.plan_review_ai_offline
                        AiPlanFailure.LIMIT_REACHED -> R.string.plan_review_ai_limit
                        AiPlanFailure.UNAVAILABLE -> R.string.plan_review_ai_unavailable
                        null -> R.string.plan_error
                    }
                    Text(stringResource(message), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Button(onClick = onRetry, modifier = Modifier.heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.action_retry))
                    }
                    if (state.aiFailure != null) {
                        OutlinedButton(onClick = onUseStarter, modifier = Modifier.heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.plan_review_use_starter))
                        }
                    }
                }
                PlanReviewPhase.READY -> Review(state, onAccept, onNotNow, onKeepCurrent, onOpenExercise, nextBlockActions)
            }
        }
    }
}

@Composable
private fun Review(
    state: PlanReviewUiState,
    onAccept: () -> Unit,
    onNotNow: () -> Unit,
    onKeepCurrent: () -> Unit,
    onOpenExercise: (String) -> Unit,
    nextBlockActions: NextBlockActions,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.nextBlock?.let { NextBlockCard(it, nextBlockActions) }
            val note = state.coachNote ?: state.coachNoteRes?.let { stringResource(it) }
            if (note != null) Text(note, style = MaterialTheme.typography.bodyLarge)
            if (state.update) Changes(state.changes)
            // After the changes, so a replacement's diff stays first.
            if (state.whyLines.isNotEmpty()) WhyThisPlanCard(state.whyLines)
            state.days.forEach { DayCard(it, onOpenExercise) }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onAccept,
                enabled = state.canAccept,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                val label = when {
                    state.nextBlock != null -> R.string.plan_start_next_block
                    state.update -> R.string.plan_use_updated
                    else -> R.string.plan_start
                }
                Text(stringResource(label))
            }
            // The finished block is not kept: "Not now" leaves it active until the next block is accepted.
            if (state.nextBlock != null) {
                OutlinedButton(
                    onClick = onNotNow,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Text(stringResource(R.string.plan_not_now))
                }
            } else if (!state.conflict) {
                // A plan with exercises to avoid is never kept; back still leaves without a change.
                OutlinedButton(
                    onClick = if (state.update) onKeepCurrent else onNotNow,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Text(stringResource(if (state.update) R.string.plan_keep_current else R.string.plan_not_now))
                }
            }
        }
    }
}

/** The stage line and, when offered, "Ready for N sessions a week?" with its weekday picker and "Keep D days". */
@Composable
private fun NextBlockCard(next: NextBlockUi, actions: NextBlockActions) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(
            if (next.stageRaised) {
                stringResource(R.string.next_block_stage_up, stringResource(PlanLabels.phase(next.nextPhase)))
            } else {
                stringResource(
                    R.string.next_block_stage_same,
                    count(next.done),
                    pluralStringResource(R.plurals.plural_sessions, next.planned, count(next.planned)),
                )
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        next.offer?.let { offer ->
            Text(
                pluralStringResource(R.plurals.next_block_days_title, offer.count, count(offer.count)),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 16.dp),
            )
            SegmentedChoice(
                options = listOf(true, false),
                selected = offer.extra,
                label = { extra ->
                    if (extra) {
                        pluralStringResource(R.plurals.next_block_days_option, offer.count, count(offer.count))
                    } else {
                        pluralStringResource(R.plurals.next_block_keep_days, offer.currentCount, count(offer.currentCount))
                    }
                },
                onSelect = { extra -> if (extra) actions.onExtraDays() else actions.onKeepDays() },
                modifier = Modifier.padding(top = 12.dp),
            )
            if (offer.extra) {
                ChoiceChips(
                    options = DayOfWeek.entries,
                    selected = offer.picked,
                    label = { stringResource(it.shortLabelRes()) },
                    onToggle = actions.onToggleDay,
                    modifier = Modifier.padding(top = 12.dp),
                    description = { stringResource(it.fullLabelRes()) },
                )
                Text(
                    stringResource(daysRuleRes(offer.count)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (offer.pickedValid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

private fun daysRuleRes(count: Int): Int = when (count) {
    4 -> R.string.next_block_days_rule_4
    5 -> R.string.next_block_days_rule_5
    else -> R.string.next_block_days_rule_3
}

@Composable
private fun Changes(changes: List<DayChangesUi>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.plan_changes_title), style = MaterialTheme.typography.titleMedium)
        if (changes.isEmpty()) {
            Text(stringResource(R.string.plan_changes_none), style = MaterialTheme.typography.bodyMedium)
        }
        changes.forEach { day ->
            Text(dayName(day.dayIndex, day.dayName), style = MaterialTheme.typography.titleSmall)
            ChangeLines(day)
            day.home?.let { home ->
                Text(
                    stringResource(R.string.plan_review_at_home),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChangeLines(home)
            }
        }
    }
}

/** The added / removed / modified lines of one day, at the gym or at home. */
@Composable
private fun ChangeLines(day: DayChangesUi) {
    day.added.forEach {
        Text(stringResource(R.string.plan_change_added, itemText(it)), color = GymTheme.colors.accentText)
    }
    day.removed.forEach {
        Text(stringResource(R.string.plan_change_removed, it.name), color = MaterialTheme.colorScheme.error)
    }
    day.modified.forEach { (old, new) ->
        if (PlanLabels.isRestOnly(old, new)) {
            Text(
                stringResource(
                    R.string.plan_change_rest, new.name,
                    PlanLabels.seconds(old.restSec).text(), PlanLabels.seconds(new.restSec).text(),
                ),
            )
        } else {
            Text(stringResource(R.string.plan_change_modified, new.name, setsReps(old), setsReps(new)))
        }
    }
    if (day.warmupAdded.isNotEmpty()) {
        Text(
            stringResource(R.string.plan_change_warmup_added, joined(day.warmupAdded)),
            color = GymTheme.colors.accentText,
        )
    }
    if (day.warmupRemoved.isNotEmpty()) {
        Text(
            stringResource(R.string.plan_change_warmup_removed, joined(day.warmupRemoved)),
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (day.walkChanged) {
        PlanLabels.walkChange(day.walkBefore, day.walkAfter)?.let { line ->
            val color = when {
                day.walkBefore == null -> GymTheme.colors.accentText
                day.walkAfter == null -> MaterialTheme.colorScheme.error
                else -> Color.Unspecified
            }
            Text(line.text(), color = color)
        }
    }
}

@Composable
private fun DayCard(day: PlanDayUi, onOpenExercise: (String) -> Unit) {
    GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp)) {
        Column {
            Text(
                dayName(day.index, day.name),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            DayItems(day, onOpenExercise)
            day.walkMinutes?.let { minutes ->
                Text(
                    PlanLabels.walk(minutes).text(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            day.home?.let { home ->
                Text(
                    stringResource(R.string.plan_review_at_home),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
                DayItems(home, onOpenExercise)
            }
        }
    }
}

/** A day's warm-up line and exercise rows, at the gym or at home. */
@Composable
private fun DayItems(day: PlanDayUi, onOpenExercise: (String) -> Unit) {
    if (day.warmup.isNotEmpty()) {
        Text(
            stringResource(R.string.plan_warmup, joined(day.warmup)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    day.items.forEachIndexed { i, item ->
        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable { onOpenExercise(item.exerciseId) }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) { Text(itemText(item), style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun dayName(index: Int, name: String) = PlanLabels.dayName(index, name).text()

@Composable
private fun setsReps(item: PlanItemUi) =
    stringResource(R.string.plan_sets_reps, count(item.sets), PlanLabels.reps(item.reps).text())

@Composable
private fun itemText(item: PlanItemUi) =
    stringResource(R.string.plan_item, item.name, count(item.sets), PlanLabels.reps(item.reps).text())

@Composable
private fun joined(names: List<String>) = names.joinToString(stringResource(R.string.list_separator))

// Latin digits in every language.
private fun count(n: Int) = String.format(Locale.ROOT, "%d", n)
