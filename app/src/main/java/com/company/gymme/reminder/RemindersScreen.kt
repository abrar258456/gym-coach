package com.company.gymme.reminder

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.shortLabelRes
import com.company.gymme.ui.PickTimeDialog
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.QuietButton
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.workout.WorkoutFormat
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    state: RemindersUiState,
    onFrequency: (CheckInFrequency) -> Unit,
    onDay: (DayOfWeek) -> Unit,
    onTime: (ReminderKind, LocalTime) -> Unit,
    onNotify: (ReminderKind, Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = state.settings
    val on = settings.frequency != CheckInFrequency.NEVER
    var picking by rememberSaveable { mutableStateOf<ReminderKind?>(null) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reminders_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.showsBlocked) {
                GymCard(Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.reminders_blocked),
                        style = MaterialTheme.typography.bodyLarge,
                        color = GymTheme.colors.warn,
                    )
                    QuietButton(
                        stringResource(R.string.reminders_open_settings),
                        onOpenSettings,
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            }
            GymCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardTitle(R.string.checkin_title, R.string.reminders_check_in_body)
                    SegmentedChoice(
                        options = CheckInFrequency.entries,
                        selected = settings.frequency,
                        label = { stringResource(it.labelRes()) },
                        onSelect = onFrequency,
                        perRow = 2,
                    )
                    if (on) {
                        Text(
                            stringResource(R.string.reminders_day),
                            style = MaterialTheme.typography.labelLarge,
                            color = GymTheme.colors.accentText,
                        )
                        SegmentedChoice(
                            options = DayOfWeek.entries,
                            selected = settings.checkInDay,
                            label = { stringResource(it.shortLabelRes()) },
                            onSelect = onDay,
                            perRow = 4,
                        )
                        NotifyRow(settings.checkInNotify) { onNotify(ReminderKind.CHECK_IN, it) }
                        if (settings.checkInNotify) TimeRow(settings.checkInTime) { picking = ReminderKind.CHECK_IN }
                    }
                }
            }
            GymCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardTitle(R.string.reminders_session_title, R.string.reminders_session_body)
                    NotifyRow(settings.sessionNotify) { onNotify(ReminderKind.SESSION, it) }
                    if (settings.sessionNotify) TimeRow(settings.sessionTime) { picking = ReminderKind.SESSION }
                }
            }
            Text(
                stringResource(R.string.reminders_footnote),
                style = MaterialTheme.typography.bodySmall,
                color = GymTheme.colors.textDim,
            )
        }
    }
    picking?.let { kind ->
        PickTimeDialog(
            time = if (kind == ReminderKind.CHECK_IN) settings.checkInTime else settings.sessionTime,
            onPick = { onTime(kind, it) },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun CardTitle(@StringRes title: Int, @StringRes body: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
    }
}

/** The whole row is the switch, so the target is wide. */
@Composable
private fun NotifyRow(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.reminders_notify), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun TimeRow(time: LocalTime, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.reminders_time), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(WorkoutFormat.time(time, locale), style = MaterialTheme.typography.titleMedium, color = GymTheme.colors.accentText)
    }
}

@StringRes
private fun CheckInFrequency.labelRes(): Int = when (this) {
    CheckInFrequency.WEEKLY -> R.string.frequency_weekly
    CheckInFrequency.EVERY_TWO_WEEKS -> R.string.frequency_two_weeks
    CheckInFrequency.MONTHLY -> R.string.frequency_monthly
    CheckInFrequency.NEVER -> R.string.frequency_never
}
