package com.company.gymme.programme

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.home.BlockOverCard
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.WhyThisPlanCard
import com.company.gymme.plan.model.WeekNote
import com.company.gymme.plan.text
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Sex
import com.company.gymme.profile.model.labelRes
import com.company.gymme.today.TodayUiState
import com.company.gymme.ui.body.BesideBodyMap
import com.company.gymme.ui.body.BodyMap
import com.company.gymme.ui.body.bodyMapDescription
import com.company.gymme.ui.body.bodyMapWidth
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.HeroButton
import com.company.gymme.ui.kit.HeroCard
import com.company.gymme.ui.kit.Pill
import com.company.gymme.ui.kit.PillTone
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme
import java.util.Locale

/**
 * The Programme tab: a Gym / Home switch and the plan's days at that place with their exercises, the same review /
 * conflict / get-plan cards as Home ([today]), the "How to pick the weight" and "Food and sleep" cards, then the gym: the exercise library and the [equipmentCard],
 * [machinesCard] and [homeCard] slots.
 */
@Composable
fun ProgrammeScreen(
    programme: ProgrammeUiState,
    today: TodayUiState,
    equipmentCard: @Composable () -> Unit,
    machinesCard: @Composable () -> Unit,
    homeCard: @Composable () -> Unit,
    onPlace: (Place) -> Unit,
    onOpenHomeEquipment: () -> Unit,
    onOpenExercise: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onGetPlan: () -> Unit,
    onReviewPlan: () -> Unit,
    onToggleWhy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.nav_programme), style = MaterialTheme.typography.headlineMedium)
        }
        if (programme.week != null && programme.weeks != null) {
            item {
                Text(
                    stringResource(R.string.programme_week, number(programme.week), number(programme.weeks)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = GymTheme.colors.textDim,
                )
            }
        }
        programme.weekNote?.let { note -> item(key = "week_note") { WeekNoteCard(note) } }
        if (!today.loading) {
            when {
                // Never a planned session with exercises to avoid: only the way to an updated plan.
                today.planConflict -> item { ReviewCard(R.string.today_plan_conflict, onReviewPlan) }
                // Built from the current profile, the next block also covers a changed profile.
                today.blockOver -> item { BlockOverCard(onReviewPlan) }
                today.profileChanged -> item {
                    ReviewCard(
                        if (today.machinesReady) R.string.today_machines_ready else R.string.today_profile_changed,
                        onReviewPlan,
                    )
                }
            }
            if (today.needsStarterPlan) item { GetPlanCard(today.checkingPlan, onGetPlan) }
        }
        if (programme.hasPlan) {
            item(key = "place") {
                SegmentedChoice(
                    options = Place.entries,
                    selected = programme.place,
                    label = { stringResource(it.labelRes()) },
                    onSelect = onPlace,
                )
            }
            // Home days without the home equipment use the floor only: invite the user to answer.
            if (programme.place == Place.HOME && programme.profileLoaded && programme.homeEquipment == null) {
                item(key = "home_note") {
                    GymCard(
                        onClick = onOpenHomeEquipment,
                        containerColor = GymTheme.colors.raised,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.programme_home_note),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
            val noteRes = PlanLabels.coachNote(programme.coachNoteKey)
            if (programme.coachNote != null || noteRes != null) {
                item {
                    GymCard(Modifier.fillMaxWidth()) {
                        val note = programme.coachNote ?: noteRes?.let { stringResource(it) }.orEmpty()
                        Text(note, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (programme.whyLines.isNotEmpty()) {
                item {
                    WhyThisPlanCard(
                        lines = programme.whyLines,
                        collapsedCount = WHY_COLLAPSED_LINES,
                        expanded = programme.whyExpanded,
                        onToggle = onToggleWhy,
                    )
                }
            }
            items(programme.days, key = { it.index }) { day -> DayCard(day, programme.sex, onOpenExercise) }
            item(key = "pick_weight") { PickWeightCard() }
            if (programme.foodTips.isNotEmpty()) item(key = "food_sleep") { FoodSleepCard(programme.foodTips) }
        }
        item {
            SectionHeader(stringResource(R.string.programme_gym_title), Modifier.padding(top = 12.dp))
        }
        item {
            GymCard(
                onClick = onOpenLibrary,
                containerColor = GymTheme.colors.raised,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.programme_library), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.programme_library_sub),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymTheme.colors.textDim,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
        item { equipmentCard() }
        item { machinesCard() }
        item { homeCard() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayCard(day: ProgrammeDay, sex: Sex?, onOpenExercise: (String) -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                PlanLabels.dayName(day.index, day.name).text(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (day.isNext) Pill(stringResource(R.string.programme_next_badge), tone = PillTone.ACCENT)
        }
        Text(
            stringResource(
                R.string.programme_day_meta,
                pluralStringResource(R.plurals.plural_exercises, day.exerciseCount, number(day.exerciseCount)),
                pluralStringResource(R.plurals.plural_sets, day.setCount, number(day.setCount)),
                number(day.minutes),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        day.walkMinutes?.let { minutes ->
            Text(
                PlanLabels.walk(minutes).text(),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
            )
        }
        if (day.focusAreas.isNotEmpty() || day.muscles.isNotEmpty()) {
            val main = GymTheme.colors.bodyMain
            BesideBodyMap(
                mapWidth = bodyMapWidth(88.dp),
                map = {
                    if (day.muscles.isNotEmpty()) {
                        BodyMap(
                            sex = sex,
                            colorOf = { if (it in day.muscles) main else null },
                            description = bodyMapDescription(day.muscles),
                            modifier = Modifier.height(88.dp),
                        )
                    }
                },
                modifier = Modifier.padding(top = 8.dp),
                mapFirst = false,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    day.focusAreas.forEach { Pill(stringResource(it.labelRes())) }
                }
            }
        }
        if (day.warmupNames.isNotEmpty()) {
            Text(
                stringResource(R.string.programme_warmup, day.warmupNames.joinToString(stringResource(R.string.list_separator))),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        day.exercises.forEach { exercise ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { onOpenExercise(exercise.id) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(exercise.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.plan_sets_reps, number(exercise.sets), PlanLabels.reps(exercise.reps).text()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymTheme.colors.textDim,
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }
    }
}

/** This week's advice; the lighter week's in the warning tone. */
@Composable
private fun WeekNoteCard(note: WeekNote) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(note.textRes()),
            style = MaterialTheme.typography.bodyMedium,
            color = if (note == WeekNote.LIGHTER) GymTheme.colors.warn else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@StringRes
private fun WeekNote.textRes(): Int = when (this) {
    WeekNote.FIRST_1 -> R.string.week_note_first_1
    WeekNote.FIRST_2 -> R.string.week_note_first_2
    WeekNote.FIRST_3 -> R.string.week_note_first_3
    WeekNote.FIRST_4 -> R.string.week_note_first_4
    WeekNote.LATER_1 -> R.string.week_note_later_1
    WeekNote.LATER_2 -> R.string.week_note_later_2
    WeekNote.LATER_3 -> R.string.week_note_later_3
    WeekNote.LATER_4 -> R.string.week_note_later_4
    WeekNote.LIGHTER -> R.string.week_note_lighter
}

@Composable
private fun ReviewCard(@StringRes text: Int, onReview: () -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
        PrimaryButton(
            stringResource(R.string.today_review_plan),
            onReview,
            Modifier.fillMaxWidth().padding(top = 12.dp),
        )
    }
}

/** While [checking], a plan may still arrive from the cloud (reinstall), so the button waits. */
@Composable
private fun GetPlanCard(checking: Boolean, onGetPlan: () -> Unit) {
    HeroCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.today_get_plan_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(if (checking) R.string.today_checking_plan else R.string.today_get_plan_body),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 4.dp),
        )
        HeroButton(
            stringResource(R.string.today_get_plan_action),
            onGetPlan,
            Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = !checking,
        )
    }
}

private const val WHY_COLLAPSED_LINES = 3

// Latin digits in every language.
private fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
