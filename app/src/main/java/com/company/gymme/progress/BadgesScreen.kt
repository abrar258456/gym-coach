package com.company.gymme.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.progress.model.Badge
import com.company.gymme.progress.model.BadgeFamily
import com.company.gymme.progress.model.BadgeRow
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.theme.GymTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

/** Every badge by family, with its date once earned and the way to the next one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BadgesScreen(loading: Boolean, rows: List<BadgeRow>, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.badges_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { inner ->
        if (loading) {
            Box(Modifier.padding(inner).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.padding(inner).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Text(stringResource(R.string.badges_intro), style = MaterialTheme.typography.bodyLarge, color = GymTheme.colors.textDim)
            }
            items(rows, key = { it.family.name }) { FamilyCard(it) }
        }
    }
}

/** "3 of 17 earned", for the card that opens the screen. */
@Composable
internal fun badgesSummary(rows: List<BadgeRow>): String {
    val all = rows.flatMap { it.badges }
    return stringResource(R.string.badges_count, number(all.count { it.earnedOn != null }), number(all.size))
}

/** A badge earned in the last days, on Home. */
@Composable
fun NewBadgeCard(badge: Badge, onOpen: () -> Unit) {
    GymCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Medal(badge)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_badge_title), style = MaterialTheme.typography.titleMedium)
                Text(badgeName(badge), style = MaterialTheme.typography.bodyLarge)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GymTheme.colors.textDim)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FamilyCard(row: BadgeRow) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(row.family.titleRes()), style = MaterialTheme.typography.titleMedium)
        FlowRow(
            Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            row.badges.forEach { BadgeItem(it) }
        }
        val next = row.next
        if (next != null && row.family != BadgeFamily.FIRST_STEPS) {
            LinearProgressIndicator(
                progress = { (row.value.toFloat() / next.level).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).clearAndSetSemantics {},
                color = GymTheme.colors.bodyMain,
                trackColor = GymTheme.colors.raised,
            )
        }
        Text(
            when {
                next == null -> stringResource(R.string.badges_all_done)
                row.family == BadgeFamily.FIRST_STEPS -> stringResource(R.string.badge_first_steps_hint)
                row.family == BadgeFamily.WEEKS -> stringResource(R.string.badge_next_weeks, number(row.value), number(next.level))
                else -> stringResource(R.string.badge_next, number(row.value), number(next.level))
            },
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun BadgeItem(badge: Badge) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val date = badge.earnedOn?.let { shortDate(it, locale) }
    val name = badgeName(badge)
    val description = if (date == null) stringResource(R.string.badge_locked_cd, name) else stringResource(R.string.badge_earned_cd, name, date)
    Column(
        Modifier.width(88.dp).clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Medal(badge)
        Text(
            date ?: stringResource(R.string.badge_locked),
            style = MaterialTheme.typography.bodySmall,
            color = GymTheme.colors.textDim,
            textAlign = TextAlign.Center,
        )
    }
}

/** A round medal with its number: in the accent once earned, outlined before. */
@Composable
private fun Medal(badge: Badge) {
    val earned = badge.earnedOn != null
    Surface(
        shape = CircleShape,
        color = if (earned) GymTheme.colors.accent else GymTheme.colors.raised,
        contentColor = if (earned) GymTheme.colors.onAccent else GymTheme.colors.textDim,
        border = if (earned) null else BorderStroke(1.dp, GymTheme.colors.cardBorder),
        modifier = Modifier.size(64.dp).clearAndSetSemantics {},
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (badge.family == BadgeFamily.FIRST_STEPS) {
                Icon(Icons.Filled.Check, contentDescription = null)
            } else {
                Text(number(badge.level), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun badgeName(badge: Badge): String = when (badge.family) {
    BadgeFamily.FIRST_STEPS -> stringResource(R.string.badge_first_steps_name)
    BadgeFamily.SESSIONS -> pluralStringResource(R.plurals.plural_sessions, badge.level, number(badge.level))
    BadgeFamily.WEEKS -> pluralStringResource(R.plurals.badge_weeks_name, badge.level, number(badge.level))
    BadgeFamily.CHECK_INS -> pluralStringResource(R.plurals.badge_check_ins_name, badge.level, number(badge.level))
}

private fun BadgeFamily.titleRes(): Int = when (this) {
    BadgeFamily.FIRST_STEPS -> R.string.badge_family_first_steps
    BadgeFamily.SESSIONS -> R.string.badge_family_sessions
    BadgeFamily.WEEKS -> R.string.badge_family_weeks
    BadgeFamily.CHECK_INS -> R.string.badge_family_check_ins
}

private fun shortDate(date: LocalDate, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.STANDARD).format(date)
