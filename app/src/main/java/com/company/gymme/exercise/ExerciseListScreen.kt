package com.company.gymme.exercise

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.labelRes

@Composable
fun ExerciseListScreen(
    state: ExerciseListUiState,
    query: String,
    onQuery: (String) -> Unit,
    onEquipment: (Equipment?) -> Unit,
    onToggleFocus: (FocusArea) -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(vertical = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = { Text(stringResource(R.string.exercise_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = state.equipment == null,
                            onClick = { onEquipment(null) },
                            label = { Text(stringResource(R.string.equipment_all)) },
                            modifier = Modifier.heightIn(min = 52.dp),
                        )
                    }
                    items(Equipment.entries) { e ->
                        FilterChip(
                            selected = state.equipment == e,
                            onClick = { onEquipment(e) },
                            label = { Text(stringResource(e.labelRes())) },
                            modifier = Modifier.heightIn(min = 52.dp),
                        )
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(FocusArea.entries) { f ->
                        FilterChip(
                            selected = f in state.focus,
                            onClick = { onToggleFocus(f) },
                            label = { Text(stringResource(f.labelRes())) },
                            modifier = Modifier.heightIn(min = 52.dp),
                        )
                    }
                }
            }
        }
        if (!state.loaded) {
            item {
                val loading = stringResource(R.string.status_loading)
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
        } else if (state.rows.isEmpty() && state.warmups.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.exercise_list_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(state.rows, key = { it.id }) { row -> ExerciseRowItem(row, onOpen) }
        if (state.warmups.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.exercise_warmup_section),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
                )
            }
            items(state.warmups, key = { "w_" + it.id }) { row -> ExerciseRowItem(row, onOpen) }
        }
    }
}

@Composable
private fun ExerciseRowItem(row: ExerciseRow, onOpen: (String) -> Unit) {
    Column {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable { onOpen(row.id) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            // Only the name and equipment are dimmed; the red avoid warning stays fully readable.
            val dim = Modifier.alpha(if (row.avoidFor.isEmpty()) 1f else 0.6f)
            Text(row.name, style = MaterialTheme.typography.bodyLarge, modifier = dim)
            Text(
                stringResource(row.equipment.labelRes()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = dim,
            )
            if (row.avoidFor.isNotEmpty()) {
                val separator = stringResource(R.string.list_separator)
                val labels = row.avoidFor.map { stringResource(it.labelRes()) }.joinToString(separator)
                Text(
                    stringResource(R.string.exercise_avoid_for, labels),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        HorizontalDivider()
    }
}
