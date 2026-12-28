package com.company.gymme.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.workout.WorkoutFormat
import java.time.LocalDate

private const val DAY_MS = 86_400_000L

/** The add-measurement dialog; stateless except for whether the date picker is open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMeasurementDialog(
    draft: MeasurementDraft,
    today: LocalDate,
    dateText: String,
    onDate: (LocalDate) -> Unit,
    onWeight: (String) -> Unit,
    onWaist: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.progress_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { picking = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.DateRange, contentDescription = null)
                    Text(
                        stringResource(R.string.progress_add_date, dateText),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = draft.weight,
                    onValueChange = onWeight,
                    label = { Text(stringResource(R.string.progress_add_weight)) },
                    supportingText = draft.weightHint?.let { h ->
                        { Text(stringResource(R.string.progress_add_last_weight, WorkoutFormat.weightText(h))) }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.waist,
                    onValueChange = onWaist,
                    label = { Text(stringResource(R.string.progress_add_waist)) },
                    supportingText = draft.waistHint?.let { h ->
                        { Text(stringResource(R.string.progress_add_last_waist, h.toString())) }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(if (draft.error) R.string.progress_add_error else R.string.progress_add_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (draft.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
    if (picking) {
        val lastDay = today.toEpochDay()
        val selectable = remember(lastDay) {
            object : SelectableDates {
                // The picker works in UTC midnights.
                override fun isSelectableDate(utcTimeMillis: Long) = Math.floorDiv(utcTimeMillis, DAY_MS) <= lastDay
                override fun isSelectableYear(year: Int) = year <= today.year
            }
        }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = draft.date.toEpochDay() * DAY_MS,
            selectableDates = selectable,
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onDate(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))) }
                        picking = false
                    },
                    modifier = Modifier.heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }, modifier = Modifier.heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}
