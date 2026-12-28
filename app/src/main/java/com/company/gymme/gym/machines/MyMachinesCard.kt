package com.company.gymme.gym.machines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import com.company.gymme.ui.kit.GymCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R

/** Programme screen entry that shows how many machines were added and opens the list. */
@Composable
fun MyMachinesCard(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GymCard(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.my_machines_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (count == 0) {
                    stringResource(R.string.my_machines_card_empty)
                } else {
                    pluralStringResource(R.plurals.machines_count, count, number(count))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
