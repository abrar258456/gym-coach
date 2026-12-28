package com.company.gymme.gym.add

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.company.gymme.R
import java.io.File

/** A machine photo from the local file when there is one (its modified time is part of the cache key), else the URL. */
@Composable
fun MachinePhoto(path: String?, url: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val file = path?.let { File(it) }?.takeIf { it.exists() }
    val model: Any? = if (file != null) {
        ImageRequest.Builder(context).data(file).memoryCacheKey("${file.absolutePath}@${file.lastModified()}").build()
    } else {
        url
    }
    if (model != null) {
        AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

/** Confirm step: name, the exercises the machine is for (suggested first), the rest collapsed, and the confirm button. */
@Composable
fun MachineConfirmContent(
    state: AddMachineUiState,
    onName: (String) -> Unit,
    onToggle: (String) -> Unit,
    onToggleOthers: () -> Unit,
    onOpenExercise: (String) -> Unit,
    onRetakePhoto: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.photoPath != null || state.photoUrl != null) {
                        MachinePhoto(
                            path = state.photoPath,
                            url = state.photoUrl,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).aspectRatio(4f / 3f).clip(MaterialTheme.shapes.medium),
                        )
                    }
                    ConfirmNoteText(state)
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = onName,
                        label = { Text(stringResource(R.string.add_machine_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.add_machine_for_label),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            items(state.suggested, key = { "s-" + it.id }) { ExerciseRow(it, onToggle, onOpenExercise) }
            if (state.others.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onToggleOthers),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.add_machine_others),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            if (state.othersExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                        )
                    }
                }
                if (state.othersExpanded) {
                    items(state.others, key = { "o-" + it.id }) { ExerciseRow(it, onToggle, onOpenExercise) }
                }
            }
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(
                onClick = onConfirm,
                enabled = state.canConfirm,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.add_machine_confirm)) }
            if (showRetakePhoto(state)) {
                TextButton(onClick = onRetakePhoto, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.add_machine_retake_photo))
                }
            }
        }
    }
}

@Composable
private fun ConfirmNoteText(state: AddMachineUiState) {
    val text = when (confirmNote(state)) {
        ConfirmNote.LOOKS_LIKE -> stringResource(R.string.add_machine_looks_like, state.suggestedName.orEmpty())
        ConfirmNote.NOT_SURE -> stringResource(R.string.add_machine_not_sure)
        ConfirmNote.NOT_RECOGNISED -> stringResource(R.string.add_machine_not_recognised)
        ConfirmNote.CAMERA_DENIED -> stringResource(R.string.add_machine_no_photo_note)
        ConfirmNote.NONE -> return
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun ExerciseRow(choice: ExerciseChoice, onToggle: (String) -> Unit, onOpenExercise: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = choice.checked, role = Role.Checkbox, onValueChange = { onToggle(choice.id) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = choice.checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        Text(choice.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { onOpenExercise(choice.id) }, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.add_machine_about_exercise))
        }
    }
}
