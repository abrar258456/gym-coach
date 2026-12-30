package com.company.gymme.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.labelRes
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme

/**
 * The start button's choices ([StartOption.RESUME] never reaches it). [dayName] is the planned day's name;
 * the "get plan" row waits while [checkingPlan], as a plan may still arrive from the cloud. [place] is where the
 * planned or free session happens; [onPlace] changes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartSheet(
    options: List<StartOption>,
    dayName: String?,
    checkingPlan: Boolean,
    place: Place,
    onPlace: (Place) -> Unit,
    onPick: (StartOption) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.start_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            Column(
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.start_place_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTheme.colors.textDim,
                )
                SegmentedChoice(
                    options = Place.entries,
                    selected = place,
                    label = { stringResource(it.labelRes()) },
                    onSelect = onPlace,
                )
            }
            options.forEach { option ->
                when (option) {
                    StartOption.PLANNED_TODAY -> SheetRow(stringResource(R.string.start_planned_today), dayName) {
                        onPick(option)
                    }
                    StartOption.PLANNED_NEXT -> SheetRow(
                        stringResource(R.string.start_planned_next),
                        dayName?.let { stringResource(R.string.start_planned_next_sub, it) },
                    ) { onPick(option) }
                    StartOption.EXPRESS -> SheetRow(
                        stringResource(R.string.express_title),
                        stringResource(R.string.express_sub),
                    ) { onPick(option) }
                    StartOption.FREE -> SheetRow(stringResource(R.string.start_free), stringResource(R.string.start_free_sub)) {
                        onPick(option)
                    }
                    StartOption.GET_PLAN -> SheetRow(
                        stringResource(R.string.today_get_plan_action),
                        stringResource(R.string.today_get_plan_body),
                        enabled = !checkingPlan,
                    ) { onPick(option) }
                    StartOption.RESUME -> Unit
                }
            }
        }
    }
}

@Composable
private fun SheetRow(title: String, subtitle: String?, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
        }
    }
}

private const val DISABLED_ALPHA = 0.38f
