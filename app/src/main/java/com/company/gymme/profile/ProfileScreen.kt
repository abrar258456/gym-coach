package com.company.gymme.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.labelRes
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.formatWeightKg
import com.company.gymme.profile.model.labelRes
import com.company.gymme.profile.model.shortLabelRes
import com.company.gymme.ui.kit.AccentChoice
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.ui.theme.Accent
import com.company.gymme.ui.theme.ThemeMode
import java.time.DayOfWeek

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    onLanguageSelected: (AppLanguage) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    /** Null when the launcher cannot offer the widget. */
    onAddWidget: (() -> Unit)?,
    onEdit: (ProfileSection) -> Unit,
    onDefaultPlace: (Place) -> Unit,
    onOpenReminders: () -> Unit,
    /** The group in one line, or null when there is none yet. */
    groupLine: String?,
    onOpenGroup: () -> Unit,
    onSignOut: () -> Unit,
    onConfirmSignOut: () -> Unit,
    onDismissSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_profile),
            style = MaterialTheme.typography.headlineMedium,
        )
        state.profile?.let { profile ->
            ProfileHeader(profile)
            SectionHeader(stringResource(R.string.profile_training_title))
            GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Column {
                    SectionRow(R.string.step_about_you, aboutLine(profile, full = true)) { onEdit(ProfileSection.ABOUT_YOU) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SectionRow(
                        R.string.step_goals,
                        joined(profile.goals.sorted().map { it.labelRes() }) + "\n" +
                            joined(profile.focusAreas.sorted().map { it.labelRes() }),
                    ) { onEdit(ProfileSection.GOALS) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SectionRow(
                        R.string.step_injuries,
                        if (profile.injuries.isEmpty()) stringResource(R.string.injury_none)
                        else joined(profile.injuries.sorted().map { it.labelRes() }),
                    ) { onEdit(ProfileSection.INJURIES) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SectionRow(
                        R.string.step_training_days,
                        stringResource(
                            R.string.profile_days_and_length,
                            joined(profile.trainingDays.sortedBy(DayOfWeek::getValue).map { it.shortLabelRes() }),
                            stringResource(R.string.session_length_option, profile.sessionMinutes.toString()),
                        ),
                    ) { onEdit(ProfileSection.TRAINING_DAYS) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.place_usual),
                            style = MaterialTheme.typography.labelLarge,
                            color = GymTheme.colors.accentText,
                        )
                        SegmentedChoice(
                            options = Place.entries,
                            selected = profile.defaultPlace,
                            label = { stringResource(it.labelRes()) },
                            onSelect = onDefaultPlace,
                        )
                    }
                }
            }
        }
        GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            SectionRow(R.string.group_title, groupLine ?: stringResource(R.string.group_profile_empty), onOpenGroup)
        }
        GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
            SectionRow(R.string.reminders_title, stringResource(R.string.profile_reminders_body), onOpenReminders)
        }
        SectionHeader(stringResource(R.string.profile_appearance))
        GymCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.profile_theme),
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTheme.colors.accentText,
                )
                SegmentedChoice(
                    options = ThemeMode.entries,
                    selected = state.themeMode,
                    label = { stringResource(it.labelRes()) },
                    onSelect = onThemeMode,
                )
                Text(
                    stringResource(R.string.profile_accent),
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTheme.colors.accentText,
                    modifier = Modifier.padding(top = 8.dp),
                )
                AccentChoice(state.accent, onAccent)
                Text(
                    stringResource(R.string.profile_language),
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTheme.colors.accentText,
                    modifier = Modifier.padding(top = 8.dp),
                )
                SegmentedChoice(
                    options = state.options,
                    selected = state.language,
                    label = { stringResource(it.labelRes()) },
                    onSelect = onLanguageSelected,
                    perRow = 2,
                )
            }
        }
        if (onAddWidget != null) {
            GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                SectionRow(R.string.widget_add, stringResource(R.string.widget_description), onAddWidget)
            }
        }
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(R.string.action_sign_out)) }
    }

    if (state.confirmSignOut) {
        AlertDialog(
            onDismissRequest = onDismissSignOut,
            title = { Text(stringResource(R.string.sign_out_pending_title)) },
            text = { Text(stringResource(R.string.sign_out_pending_body)) },
            confirmButton = {
                TextButton(onClick = onConfirmSignOut, modifier = Modifier.heightIn(min = 52.dp)) {
                    Text(
                        stringResource(R.string.action_sign_out_anyway),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSignOut, modifier = Modifier.heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ProfileHeader(profile: Profile) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(GymTheme.colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                avatarLetter(profile.name),
                style = MaterialTheme.typography.headlineSmall,
                color = GymTheme.colors.onAccent,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(profile.name, style = MaterialTheme.typography.headlineSmall)
            Text(aboutLine(profile), style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
        }
    }
}

private fun avatarLetter(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    return String(Character.toChars(trimmed.codePointAt(0))).uppercase()
}

/** The header line is sex, age, height and weight; [full] adds the name first and the waist last. */
@Composable
private fun aboutLine(profile: Profile, full: Boolean = false): String {
    val notSet = stringResource(R.string.value_not_set)
    return listOfNotNull(
        profile.name.takeIf { full },
        stringResource(profile.sex.labelRes()),
        stringResource(R.string.summary_age, profile.age.toString()),
        stringResource(R.string.summary_height, profile.heightCm.toString()),
        profile.weightKg?.let { stringResource(R.string.summary_weight, formatWeightKg(it)) }
            ?: stringResource(R.string.summary_weight_unset, notSet),
        if (full) {
            profile.waistCm?.let { stringResource(R.string.summary_waist, it.toString()) }
                ?: stringResource(R.string.summary_waist_unset, notSet)
        } else null,
    ).joinToString(" · ")
}

@Composable
private fun joined(res: List<Int>): String =
    res.map { stringResource(it) }.joinToString(stringResource(R.string.list_separator))

@Composable
private fun SectionRow(titleRes: Int, value: String, onEdit: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.labelLarge,
                color = GymTheme.colors.accentText,
            )
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GymTheme.colors.textDim)
    }
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}
