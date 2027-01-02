package com.company.gymme.group

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.company.gymme.R
import com.company.gymme.data.group.GroupResult
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.ChallengeType
import com.company.gymme.group.model.CheerKind
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.GroupEventType
import com.company.gymme.group.model.TrainingGroup
import com.company.gymme.ui.isolated
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.Pill
import com.company.gymme.ui.kit.PillTone
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.kit.QuietButton
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.WorkoutFormat
import java.time.ZoneId
import java.util.Locale

/** What the screen can ask for. */
data class GroupActions(
    val onCreate: (String) -> Unit,
    val onJoin: (String) -> Unit,
    val onNewCode: () -> Unit,
    val onLeave: () -> Unit,
    val onRemove: (String) -> Unit,
    val onChallenge: (Challenge) -> Unit,
    val onCheer: (String, CheerKind) -> Unit,
    val onProblemShown: () -> Unit,
    val onBack: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(state: GroupUiState, actions: GroupActions, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val problem = state.problem?.let { stringResource(it.messageRes()) }
    LaunchedEffect(problem) {
        if (problem != null) {
            snackbar.showSnackbar(problem)
            actions.onProblemShown()
        }
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(state.group?.name ?: stringResource(R.string.group_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> Unit
            state.group == null -> NoGroup(state.busy, actions, Modifier.padding(padding))
            else -> GroupContent(state.group, state.busy, actions, Modifier.padding(padding))
        }
    }
}

@Composable
private fun NoGroup(busy: Boolean, actions: GroupActions, modifier: Modifier) {
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    // The keyboard goes away first: it would hide the message at the bottom of the screen.
    val focus = LocalFocusManager.current
    val join = { focus.clearFocus(); actions.onJoin(code) }
    val create = { focus.clearFocus(); actions.onCreate(name) }
    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.group_intro), style = MaterialTheme.typography.bodyLarge)
        GymCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.group_join_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(CODE_INPUT_MAX).uppercase(Locale.ROOT) },
                label = { Text(stringResource(R.string.group_code_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (!busy && code.isNotBlank()) join() else focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            PrimaryButton(
                stringResource(R.string.group_join_action), join,
                Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !busy && code.isNotBlank(),
            )
        }
        GymCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.group_create_title), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(TrainingGroup.NAME_MAX) },
                label = { Text(stringResource(R.string.group_name_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (!busy && name.isNotBlank()) create() else focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            QuietButton(
                stringResource(R.string.group_create_action), create,
                Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !busy && name.isNotBlank(),
            )
        }
        if (busy) CircularProgressIndicator(Modifier.size(28.dp).align(Alignment.CenterHorizontally))
        Privacy()
    }
}

@Composable
private fun GroupContent(group: GroupView, busy: Boolean, actions: GroupActions, modifier: Modifier) {
    var cheering by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val unknown = stringResource(R.string.group_unknown_member)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "challenge") { ChallengeCard(group, busy) { choosing = true } }
        item(key = "members_title") { SectionHeader(stringResource(R.string.group_members_title), Modifier.padding(top = 4.dp)) }
        items(group.members, key = { "member_${it.uid}" }) { member ->
            MemberCard(
                member, member.name ?: unknown, busy,
                onCheer = { cheering = member.uid }.takeIf { !member.me },
                onRemove = { removing = member.uid }.takeIf { group.iAmLeader && !member.me },
            )
        }
        item(key = "invite") { InviteCard(group, busy, actions.onNewCode) }
        item(key = "activity_title") { SectionHeader(stringResource(R.string.group_activity_title), Modifier.padding(top = 4.dp)) }
        if (group.activity.isEmpty()) {
            item(key = "activity_empty") {
                Text(stringResource(R.string.group_activity_empty), style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
            }
        }
        items(group.activity, key = { "event_${it.id}" }) { EventRow(it, group, unknown) }
        item(key = "privacy") { Privacy() }
        item(key = "leave") {
            TextButton(onClick = { leaving = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.group_leave), color = MaterialTheme.colorScheme.error)
            }
        }
    }

    cheering?.let { uid ->
        CheerDialog(group.nameOf(uid) ?: unknown, onDismiss = { cheering = null }) {
            cheering = null
            actions.onCheer(uid, it)
        }
    }
    removing?.let { uid ->
        ConfirmDialog(
            stringResource(R.string.group_remove_title, isolated(group.nameOf(uid) ?: unknown)), R.string.group_remove_body, R.string.group_remove,
            onDismiss = { removing = null },
        ) {
            removing = null
            actions.onRemove(uid)
        }
    }
    if (leaving) {
        ConfirmDialog(
            stringResource(R.string.group_leave_title),
            if (group.members.size == 1) R.string.group_leave_last_body else R.string.group_leave_body, R.string.group_leave,
            onDismiss = { leaving = false },
        ) {
            leaving = false
            actions.onLeave()
        }
    }
    if (choosing) {
        ChallengeDialog(group.challenge, onDismiss = { choosing = false }) {
            choosing = false
            actions.onChallenge(it)
        }
    }
}

@Composable
private fun ChallengeCard(group: GroupView, busy: Boolean, onChange: () -> Unit) {
    val progress = group.progress
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.group_challenge_title), style = MaterialTheme.typography.labelLarge, color = GymTheme.colors.accentText)
        Text(challengeText(group.challenge.type, group.challenge.target), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
        LinearProgressIndicator(
            progress = { progress.fraction },
            color = GymTheme.colors.accent,
            trackColor = GymTheme.colors.raised,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 8.dp),
        )
        Text(
            if (progress.reached) stringResource(R.string.group_challenge_reached) else progressText(group),
            style = MaterialTheme.typography.bodyMedium,
            color = if (progress.reached) GymTheme.colors.accentText else GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 8.dp),
        )
        QuietButton(stringResource(R.string.group_challenge_change), onChange, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !busy)
    }
}

@Composable
private fun progressText(group: GroupView): String = stringResource(
    when (group.challenge.type) {
        ChallengeType.TOGETHER -> R.string.group_progress_together
        ChallengeType.PERFECT_WEEK -> R.string.group_progress_perfect
        ChallengeType.STREAK -> R.string.group_progress_streak
    },
    number(group.progress.done), number(group.progress.target),
)

@Composable
private fun challengeText(type: ChallengeType, target: Int): String = when (type) {
    ChallengeType.TOGETHER ->
        stringResource(R.string.group_challenge_together, pluralStringResource(R.plurals.plural_sessions, target, number(target)))
    ChallengeType.PERFECT_WEEK -> stringResource(R.string.group_challenge_perfect)
    ChallengeType.STREAK ->
        stringResource(R.string.group_challenge_streak, pluralStringResource(R.plurals.home_streak_pill, target, number(target)))
}

@Composable
private fun MemberCard(member: MemberRow, name: String, busy: Boolean, onCheer: (() -> Unit)?, onRemove: (() -> Unit)?) {
    GymCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (member.me) stringResource(R.string.group_me, isolated(name)) else name,
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (member.streakWeeks > 0) {
                Pill(pluralStringResource(R.plurals.home_streak_pill, member.streakWeeks, number(member.streakWeeks)), tone = PillTone.ACCENT)
            }
        }
        Text(
            stringResource(
                R.string.group_member_stats,
                stringResource(R.string.group_member_week, number(member.weekDone), number(member.weekPlanned)),
                stringResource(R.string.group_member_month, number(member.monthWorkouts)),
            ),
            style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim, modifier = Modifier.padding(top = 4.dp),
        )
        if (onCheer != null) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(stringResource(R.string.group_cheer), onCheer, Modifier.weight(1f), enabled = !busy)
                if (onRemove != null) {
                    TextButton(onClick = onRemove, enabled = !busy, modifier = Modifier.heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.group_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun InviteCard(group: GroupView, busy: Boolean, onNewCode: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.group_invite_title), style = MaterialTheme.typography.titleMedium)
        val dim = GymTheme.colors.textDim
        when {
            group.full -> Text(stringResource(R.string.group_full), style = MaterialTheme.typography.bodyMedium, color = dim, modifier = Modifier.padding(top = 4.dp))
            group.code == null -> {
                Text(stringResource(R.string.group_code_none), style = MaterialTheme.typography.bodyMedium, color = dim, modifier = Modifier.padding(top = 4.dp))
                PrimaryButton(stringResource(R.string.group_code_new), onNewCode, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !busy)
            }
            else -> {
                val code = group.code
                val label = stringResource(R.string.group_code_label)
                val message = stringResource(R.string.group_share_text, isolated(group.name), code)
                Text(
                    code,
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 6.sp),
                    // Spelled out, so a screen reader does not read it as a word.
                    modifier = Modifier.padding(top = 8.dp).semantics { contentDescription = code.toCharArray().joinToString(" ") },
                )
                group.codeExpiresAt?.let {
                    Text(
                        stringResource(R.string.group_code_until, WorkoutFormat.date(it, ZoneId.systemDefault(), locale)),
                        style = MaterialTheme.typography.bodyMedium, color = dim,
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietButton(stringResource(R.string.group_code_copy), { context.copy(label, code) }, Modifier.weight(1f))
                    PrimaryButton(stringResource(R.string.group_code_share), { context.share(message) }, Modifier.weight(1f))
                }
                TextButton(onClick = onNewCode, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.group_code_new))
                }
            }
        }
    }
}

private fun Context.copy(label: String, text: String) {
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun Context.share(text: String) {
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

@Composable
private fun EventRow(event: GroupEvent, group: GroupView, unknown: String) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val who = isolated(group.nameOf(event.uid) ?: unknown)
    fun int(key: String) = event.params[key] as? Int ?: 0
    fun text(key: String) = event.params[key] as? String ?: ""
    val challenge = ChallengeType.entries.firstOrNull { it.name == text("challenge") }?.let { challengeText(it, int("target")) }.orEmpty()
    val line = when (event.type) {
        GroupEventType.JOINED -> stringResource(R.string.group_event_joined, who)
        GroupEventType.WORKOUT_DONE -> stringResource(
            R.string.group_event_workout, who,
            pluralStringResource(R.plurals.plural_exercises, int("exercises"), number(int("exercises"))), number(int("minutes")),
        )
        GroupEventType.RECORD -> stringResource(R.string.group_event_record, who, text("exerciseId").let { group.exerciseNames[it] ?: it })
        GroupEventType.CHALLENGE_SET -> stringResource(R.string.group_event_challenge_set, who, challenge)
        GroupEventType.CHALLENGE_DONE -> stringResource(R.string.group_event_challenge_done, challenge)
        GroupEventType.CHEER -> {
            val emoji = CheerKind.entries.firstOrNull { it.name == text("kind") }?.emoji.orEmpty()
            val to = text("toUid")
            if (group.isMe(to)) stringResource(R.string.group_event_cheer_me, who, emoji)
            else stringResource(R.string.group_event_cheer, who, isolated(group.nameOf(to) ?: unknown), emoji)
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(line, style = MaterialTheme.typography.bodyLarge)
        Text(
            WorkoutFormat.startLabel(event.createdAt, System.currentTimeMillis(), ZoneId.systemDefault(), locale),
            style = MaterialTheme.typography.bodySmall, color = GymTheme.colors.textDim,
        )
    }
}

@Composable
private fun Privacy() {
    Text(stringResource(R.string.group_privacy), style = MaterialTheme.typography.bodySmall, color = GymTheme.colors.textDim)
}

@Composable
private fun CheerDialog(name: String, onDismiss: () -> Unit, onPick: (CheerKind) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_cheer_title, isolated(name))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CheerKind.entries.forEach { kind ->
                    QuietButton("${kind.emoji}  ${stringResource(kind.labelRes())}", { onPick(kind) }, Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {},
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun ChallengeDialog(current: Challenge, onDismiss: () -> Unit, onSave: (Challenge) -> Unit) {
    var type by rememberSaveable { mutableStateOf(current.type) }
    var target by rememberSaveable { mutableIntStateOf(current.target) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_challenge_change)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SegmentedChoice(
                    options = ChallengeType.entries, selected = type, label = { stringResource(it.labelRes()) },
                    onSelect = {
                        type = it
                        target = Challenge.presets(it).let { p -> if (current.type == it) current.target else p[p.size / 3] }
                    },
                    perRow = 1,
                )
                Text(stringResource(type.bodyRes()), style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
                val presets = Challenge.presets(type)
                if (presets.size > 1) {
                    SegmentedChoice(options = presets, selected = target, label = { number(it) }, onSelect = { target = it }, perRow = 3)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(Challenge(type, target)) }, modifier = Modifier.heightIn(min = 52.dp).widthIn(min = 64.dp)) {
                Text(stringResource(R.string.group_challenge_save))
            }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun ConfirmDialog(title: String, @StringRes body: Int, @StringRes action: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(stringResource(body)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(stringResource(action), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun CancelButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.action_cancel)) }
}

@StringRes
private fun ChallengeType.labelRes() = when (this) {
    ChallengeType.TOGETHER -> R.string.group_type_together
    ChallengeType.PERFECT_WEEK -> R.string.group_type_perfect
    ChallengeType.STREAK -> R.string.group_type_streak
}

@StringRes
private fun ChallengeType.bodyRes() = when (this) {
    ChallengeType.TOGETHER -> R.string.group_type_together_body
    ChallengeType.PERFECT_WEEK -> R.string.group_type_perfect_body
    ChallengeType.STREAK -> R.string.group_type_streak_body
}

@StringRes
private fun CheerKind.labelRes() = when (this) {
    CheerKind.CLAP -> R.string.group_cheer_clap
    CheerKind.FIRE -> R.string.group_cheer_fire
    CheerKind.MUSCLE -> R.string.group_cheer_muscle
    CheerKind.HEART -> R.string.group_cheer_heart
}

@StringRes
private fun GroupResult.messageRes() = when (this) {
    GroupResult.OFFLINE -> R.string.group_problem_offline
    GroupResult.UNKNOWN_CODE -> R.string.group_problem_unknown_code
    GroupResult.CODE_NOT_VALID -> R.string.group_problem_code_not_valid
    GroupResult.ALREADY_IN_GROUP -> R.string.group_problem_already
    GroupResult.CHEER_LIMIT -> R.string.group_problem_cheer_limit
    GroupResult.DONE, GroupResult.FAILED -> R.string.group_problem_failed
}

/** "2 of 4 trained this week" with the group's name, for Home. */
@Composable
fun GroupGlanceCard(glance: GroupGlance, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    GymCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Text(glance.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            glanceText(glance), style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun glanceText(glance: GroupGlance): String = stringResource(R.string.group_glance, number(glance.trained), number(glance.members))

private fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)

private const val CODE_INPUT_MAX = 12
