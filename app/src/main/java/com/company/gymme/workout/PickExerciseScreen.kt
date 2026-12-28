package com.company.gymme.workout

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.exercise.ExerciseListScreen
import com.company.gymme.exercise.ExerciseListUiState
import com.company.gymme.exercise.ExerciseRow
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.labelRes
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.profile.model.FocusArea

/** The exercise list in pick mode: tapping a row adds it to the workout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickExerciseScreen(
    state: ExerciseListUiState,
    query: String,
    pendingAvoid: ExerciseRow?,
    onQuery: (String) -> Unit,
    onEquipment: (Equipment?) -> Unit,
    onToggleFocus: (FocusArea) -> Unit,
    onPick: (ExerciseRow) -> Unit,
    onConfirmAvoid: () -> Unit,
    onDismissAvoid: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pick_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(52.dp, 52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        ExerciseListScreen(
            state = state,
            query = query,
            onQuery = onQuery,
            onEquipment = onEquipment,
            onToggleFocus = onToggleFocus,
            onOpen = { id -> (state.rows + state.warmups).firstOrNull { it.id == id }?.let(onPick) },
            modifier = Modifier.padding(padding),
        )
    }

    pendingAvoid?.let { row ->
        val separator = stringResource(R.string.list_separator)
        val injuries: Set<Injury> = row.avoidFor
        val labels = injuries.map { stringResource(it.labelRes()) }.joinToString(separator)
        AlertDialog(
            onDismissRequest = onDismissAvoid,
            title = { Text(stringResource(R.string.pick_avoid_title)) },
            text = { Text(stringResource(R.string.pick_avoid_body, labels)) },
            confirmButton = {
                TextButton(onClick = onConfirmAvoid, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.action_add_anyway))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAvoid, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
