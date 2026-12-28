package com.company.gymme.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R

/** The running rest: time left with "+30 s" and "Skip". */
@Composable
fun RestBanner(
    secondsLeft: Int,
    onExtend: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.rest_title), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(R.string.rest_left, WorkoutFormat.elapsed(secondsLeft * 1000L)),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            TextButton(onClick = onExtend, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                Text(stringResource(R.string.rest_extend))
            }
            TextButton(onClick = onSkip, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                Text(stringResource(R.string.rest_skip))
            }
        }
    }
}
