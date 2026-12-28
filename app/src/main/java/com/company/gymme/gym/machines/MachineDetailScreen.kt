package com.company.gymme.gym.machines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import kotlinx.coroutines.launch

/** Stateless; the caller leaves the screen once [MachineDetailUiState.gone] is true. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MachineDetailScreen(
    state: MachineDetailUiState,
    onEdit: () -> Unit,
    onRequestRemove: () -> Unit,
    onConfirmRemove: () -> Unit,
    onDismissRemove: () -> Unit,
    onErrorShown: () -> Unit,
    onOpenExercise: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { SnackbarHostState() }
    val failedText = stringResource(R.string.machine_remove_failed)
    // Clearing the error changes the effect key; the snackbar must outlive that, so it runs in its own scope.
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.removeFailed) {
        if (state.removeFailed) {
            onErrorShown()
            scope.launch { snackbar.showSnackbar(failedText) }
        }
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(state.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        if (!state.loaded || state.gone) return@Scaffold
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.photo != null) {
                        MachineThumb(state.photo, Modifier.fillMaxWidth().height(200.dp))
                    }
                    Text(
                        stringResource(R.string.add_machine_for_label),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            items(state.exercises, key = { it.first }) { (id, name) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onOpenExercise(id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
            item {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onEdit, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text(stringResource(R.string.action_edit))
                    }
                    OutlinedButton(
                        onClick = onRequestRemove,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text(stringResource(R.string.machine_remove)) }
                }
            }
        }
    }
    if (state.confirmRemove) {
        AlertDialog(
            onDismissRequest = onDismissRemove,
            title = { Text(stringResource(R.string.machine_remove_title)) },
            text = { Text(stringResource(R.string.machine_remove_body)) },
            confirmButton = {
                TextButton(onClick = onConfirmRemove, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.machine_remove_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRemove, modifier = Modifier.defaultMinSize(minHeight = 52.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
