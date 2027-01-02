package com.company.gymme.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.group.GroupGlance
import com.company.gymme.group.GroupGlanceCard
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.model.WeekDose
import com.company.gymme.plan.text
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Sex
import com.company.gymme.profile.model.labelRes
import com.company.gymme.progress.NewBadgeCard
import com.company.gymme.today.SessionSummary
import com.company.gymme.today.TodayMode
import com.company.gymme.today.TodayPlan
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
import com.company.gymme.ui.kit.QuietButton
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.ui.theme.NightBody
import com.company.gymme.workout.WorkoutFormat
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

/** At most this many recent sessions are listed. */
private const val RECENT_SHOWN = 3

/**
 * The Home page: greeting, today's session card ([today]), this week, regularity, body trend, latest record,
 * tip of the day and the recent sessions ([home]).
 */
@Composable
fun HomeScreen(
    today: TodayUiState,
    home: HomeUiState,
    onStartPlanned: () -> Unit,
    onExpress: () -> Unit,
    onPlace: (Place) -> Unit,
    onResume: (String) -> Unit,
    onGetPlan: () -> Unit,
    onReviewPlan: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenLift: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onCheckIn: () -> Unit,
    onHideCheckIn: () -> Unit,
    onOpenRecap: (YearMonth) -> Unit,
    /** Null when I am in no group. */
    group: GroupGlance?,
    onOpenGroup: () -> Unit,
    onOpenBadges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val zone = ZoneId.systemDefault()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Each part waits for its own state, so no placeholder date or zero flashes.
        if (!home.loading) item(key = "header") { Header(home, locale, onOpenProfile) }
        if (!today.loading) {
            item(key = "session") {
                SessionCard(today, home.sex, locale, zone, onStartPlanned, onExpress, onPlace, onResume, onGetPlan, onReviewPlan)
            }
            // The conflict card already asks for a review; the next block is built from the current profile, so
            // its card also stands for a changed profile.
            if (today.blockOver && !today.planConflict) {
                item(key = "block_over") { BlockOverCard(onReviewPlan) }
            } else if (today.profileChanged && !today.planConflict) {
                item(key = "review") {
                    GymCard(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(if (today.machinesReady) R.string.today_machines_ready else R.string.today_profile_changed),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        QuietButton(
                            stringResource(R.string.today_review_plan),
                            onReviewPlan,
                            Modifier.fillMaxWidth().padding(top = 12.dp),
                        )
                    }
                }
            }
            if (today.learningPhase) {
                item(key = "learning") {
                    GymCard(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.today_learning_phase),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GymTheme.colors.warn,
                        )
                    }
                }
            }
        }
        if (!home.loading) {
            if (home.checkInDue) {
                item(key = "check_in") { CheckInBanner(home.lastCheckIn == null, onCheckIn, onHideCheckIn) }
            }
            home.recap?.let { recap -> item(key = "recap") { RecapCard(recap, locale, onOpenRecap) } }
            item(key = "week_title") { SectionHeader(stringResource(R.string.home_week_title), Modifier.padding(top = 4.dp)) }
            item(key = "week") { WeekCard(home) }
            item(key = "stats") { StatRow(home) }
            home.newBadge?.let { badge -> item(key = "badge") { NewBadgeCard(badge, onOpenBadges) } }
            group?.let { item(key = "group") { GroupGlanceCard(it, onOpenGroup) } }
            item(key = "body") { BodyCard(home, onOpenProgress) }
            item(key = "recovery") { RecoveryCard(home.recovery, home.sex) }
            home.record?.let { record ->
                item(key = "record") { RecordCardView(record, locale, zone, onOpenLift) }
            }
            item(key = "tip") { TipCard(home.tipIndex) }
        }
        if (!today.loading) {
            item(key = "recent_title") {
                SectionHeader(
                    stringResource(R.string.today_recent_title),
                    Modifier.padding(top = 4.dp),
                    actionLabel = stringResource(R.string.home_see_all),
                    onAction = onOpenHistory,
                )
            }
            item(key = "recent") { RecentCard(today.recent.take(RECENT_SHOWN), locale, zone, onOpenSession) }
        }
    }
}

@Composable
private fun Header(home: HomeUiState, locale: Locale, onOpenProfile: () -> Unit) {
    val date = DateTimeFormatter.ofPattern("EEEE d MMMM", locale)
        .withDecimalStyle(DecimalStyle.STANDARD)
        .format(home.today)
        .replaceFirstChar { it.titlecase(locale) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(date, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
            Text(
                stringResource(R.string.home_greeting, home.name),
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (home.streakWeeks >= 1) {
                Pill(
                    pluralStringResource(R.plurals.home_streak_pill, home.streakWeeks, number(home.streakWeeks)),
                    Modifier.padding(top = 8.dp),
                    tone = PillTone.ACCENT,
                )
            }
        }
        val avatarCd = stringResource(R.string.home_avatar_cd)
        Surface(
            onClick = onOpenProfile,
            shape = CircleShape,
            color = GymTheme.colors.raised,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, GymTheme.colors.cardBorder),
            modifier = Modifier.size(48.dp).semantics { contentDescription = avatarCd },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    home.name.trim().firstOrNull()?.uppercase(locale) ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun SessionCard(
    today: TodayUiState,
    sex: Sex?,
    locale: Locale,
    zone: ZoneId,
    onStartPlanned: () -> Unit,
    onExpress: () -> Unit,
    onPlace: (Place) -> Unit,
    onResume: (String) -> Unit,
    onGetPlan: () -> Unit,
    onReviewPlan: () -> Unit,
) {
    val active = today.active
    val plan = today.plan
    when {
        // A session in progress wins: starting anything else would only resume it.
        active != null -> ActiveCard(active, WorkoutFormat.startLabel(active.startedAt, today.now, zone, locale)) {
            onResume(active.id)
        }
        // Never a planned session with exercises to avoid: only the way to an updated plan.
        plan != null && today.planConflict -> GymCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.today_plan_conflict), style = MaterialTheme.typography.bodyLarge)
            PrimaryButton(stringResource(R.string.today_review_plan), onReviewPlan, Modifier.fillMaxWidth().padding(top = 12.dp))
        }
        plan != null -> when (plan.mode) {
            TodayMode.TRAIN -> TrainHero(plan, sex, today.weekGuide?.dose, today.place, onPlace, onStartPlanned, onExpress)
            TodayMode.REST, TodayMode.DONE -> RestOrDoneCard(plan, onStartPlanned)
        }
        today.needsStarterPlan -> GetPlanHero(today.checkingPlan, onGetPlan)
    }
}

/** "Your block is over" with "See next block", which opens the review of the next block. */
@Composable
internal fun BlockOverCard(onSeeNextBlock: () -> Unit, modifier: Modifier = Modifier) {
    GymCard(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.block_over_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.block_over_body),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        PrimaryButton(stringResource(R.string.block_over_action), onSeeNextBlock, Modifier.fillMaxWidth().padding(top = 12.dp))
    }
}

@Composable
private fun ActiveCard(active: SessionSummary, startLabel: String, onResume: () -> Unit) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.today_resume_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                R.string.today_resume_body,
                startLabel,
                pluralStringResource(R.plurals.plural_sets, active.sets, number(active.sets)),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        PrimaryButton(stringResource(R.string.today_resume), onResume, Modifier.fillMaxWidth().padding(top = 12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainHero(
    plan: TodayPlan,
    sex: Sex?,
    dose: WeekDose?,
    place: Place,
    onPlace: (Place) -> Unit,
    onStart: () -> Unit,
    onExpress: () -> Unit,
) {
    HeroCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.home_session_label), style = MaterialTheme.typography.labelLarge)
        // This week lowers the sets below: say why.
        when (dose) {
            WeekDose.LEARNING -> R.string.week_pill_learning
            WeekDose.LIGHTER -> R.string.week_pill_lighter
            WeekDose.NORMAL, null -> null
        }?.let { Pill(stringResource(it), Modifier.padding(top = 8.dp), tone = PillTone.ON_HERO) }
        Text(PlanLabels.dayName(plan.dayIndex, plan.dayName).text(), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(
                R.string.programme_day_meta,
                pluralStringResource(R.plurals.plural_exercises, plan.exerciseCount, number(plan.exerciseCount)),
                pluralStringResource(R.plurals.plural_sets, plan.setCount, number(plan.setCount)),
                number(plan.estimatedMinutes),
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
        plan.walkMinutes?.let { minutes -> Text(PlanLabels.walk(minutes).text(), style = MaterialTheme.typography.bodyMedium) }
        if (plan.focusAreas.isNotEmpty() || plan.muscles.isNotEmpty()) {
            BesideBodyMap(
                mapWidth = bodyMapWidth(88.dp) + 20.dp,
                map = { if (plan.muscles.isNotEmpty()) HeroMuscles(plan.muscles, sex) },
                modifier = Modifier.padding(top = 12.dp),
                mapFirst = false,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    plan.focusAreas.forEach { Pill(stringResource(it.labelRes()), tone = PillTone.ON_HERO) }
                }
            }
        }
        // Where today's session happens; the counts above follow it.
        SegmentedChoice(
            options = Place.entries,
            selected = place,
            label = { stringResource(it.labelRes()) },
            onSelect = onPlace,
            modifier = Modifier.padding(top = 16.dp),
            onHero = true,
        )
        HeroButton(stringResource(R.string.home_start), onStart, Modifier.fillMaxWidth().padding(top = 12.dp))
        if (plan.express != null) {
            TextButton(
                onClick = onExpress,
                colors = ButtonDefaults.textButtonColors(contentColor = GymTheme.colors.onAccent),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.express_hero), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** Today's main muscles on a dark panel: the hero has the same colours in both themes, so the map does too. */
@Composable
private fun HeroMuscles(muscles: Set<Muscle>, sex: Sex?) {
    val accent = GymTheme.colors.accent
    Box(
        Modifier.background(GymTheme.colors.onAccent, RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        BodyMap(
            sex = sex,
            colorOf = { if (it in muscles) accent else null },
            description = bodyMapDescription(muscles),
            modifier = Modifier.height(88.dp),
            base = NightBody,
        )
    }
}

@Composable
private fun RestOrDoneCard(plan: TodayPlan, onTrainAnyway: () -> Unit) {
    val rest = plan.mode == TodayMode.REST
    GymCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(if (rest) R.string.today_rest_title else R.string.today_done_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.today_next, PlanLabels.dayName(plan.dayIndex, plan.dayName).text()),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (plan.walkTip) {
            Text(
                stringResource(R.string.today_walk_tip),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // Never two planned sessions in one day: hidden once today's is done.
        if (rest) {
            QuietButton(stringResource(R.string.today_train_anyway), onTrainAnyway, Modifier.fillMaxWidth().padding(top = 12.dp))
        }
    }
}

/** While [checking], a plan may still arrive from the cloud (reinstall), so the button waits. */
@Composable
private fun GetPlanHero(checking: Boolean, onGetPlan: () -> Unit) {
    HeroCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.today_get_plan_title), style = MaterialTheme.typography.titleLarge)
        if (checking) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), color = GymTheme.colors.onAccent, strokeWidth = 2.dp)
                Text(stringResource(R.string.today_checking_plan), style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Text(
                stringResource(R.string.today_get_plan_body),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        HeroButton(
            stringResource(R.string.today_get_plan_action),
            onGetPlan,
            Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = !checking,
        )
    }
}
