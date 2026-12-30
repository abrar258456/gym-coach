package com.company.gymme.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.text
import com.company.gymme.today.ExpressItem
import com.company.gymme.today.ExpressPreview
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.theme.GymTheme

/** The 20-minute session before it starts: what it keeps (old → new sets) and what it leaves out, today only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressSheet(preview: ExpressPreview, onStart: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.express_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.express_body, number(preview.minutes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymTheme.colors.textDim,
                )
                preview.kept.forEach { Text(keptText(it), style = MaterialTheme.typography.bodyLarge) }
                preview.restSec?.let {
                    Text(
                        stringResource(R.string.express_rest, PlanLabels.seconds(it).text()),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (preview.removed.isNotEmpty() || preview.walkMinutes != null) {
                    Text(
                        stringResource(R.string.express_removed_title),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    preview.removed.forEach { RemovedLine(stringResource(R.string.plan_change_removed, it)) }
                    PlanLabels.walkChange(preview.walkMinutes, null)?.let { RemovedLine(it.text()) }
                }
            }
            PrimaryButton(stringResource(R.string.express_start), onStart, Modifier.fillMaxWidth().padding(top = 16.dp))
        }
    }
}

@Composable
private fun RemovedLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
}

@Composable
private fun keptText(item: ExpressItem): String {
    val reps = PlanLabels.reps(item.reps).text()
    val now = number(item.sets)
    if (item.fullSets == item.sets) return stringResource(R.string.plan_item, item.name, now, reps)
    return stringResource(
        R.string.plan_change_modified,
        item.name,
        stringResource(R.string.plan_sets_reps, number(item.fullSets), reps),
        stringResource(R.string.plan_sets_reps, now, reps),
    )
}
