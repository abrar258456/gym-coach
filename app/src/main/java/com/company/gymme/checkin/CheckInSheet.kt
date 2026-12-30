package com.company.gymme.checkin

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.progress.date
import com.company.gymme.progress.labelRes
import com.company.gymme.progress.measureValue
import com.company.gymme.ui.NumberStepper
import com.company.gymme.ui.formatStepperValue
import com.company.gymme.ui.kit.PrimaryButton
import com.company.gymme.ui.kit.QuietButton
import com.company.gymme.ui.theme.GymTheme
import java.time.LocalDate
import java.util.Locale

private const val DAY_MS = 86_400_000L

/** The body check-in form; stateless except for whether the date picker is open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInSheet(
    draft: CheckInDraft,
    onDate: (LocalDate) -> Unit,
    onValue: (BodyMeasure, String) -> Unit,
    onShowMore: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    var picking by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.checkin_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.checkin_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = GymTheme.colors.textDim,
            )
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Filled.DateRange, contentDescription = null)
                Text(
                    stringResource(R.string.progress_add_date, date(draft.date, locale)),
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }
            BodyMeasure.entries.filter { draft.showMore || !it.optional }.forEach { MeasureField(it, draft, onValue) }
            if (!draft.showMore) {
                QuietButton(stringResource(R.string.checkin_more), onShowMore, Modifier.fillMaxWidth())
            }
            draft.error?.let {
                Text(
                    stringResource(
                        when (it) {
                            CheckInError.EMPTY -> R.string.checkin_error_empty
                            CheckInError.OUT_OF_RANGE -> R.string.checkin_error_range
                            CheckInError.FAILED -> R.string.error_unknown
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            PrimaryButton(stringResource(R.string.action_save), onSave, Modifier.fillMaxWidth())
        }
    }
    if (picking) {
        DayPicker(draft.date, draft.today, onPick = { onDate(it); picking = false }, onDismiss = { picking = false })
    }
}

@Composable
private fun MeasureField(measure: BodyMeasure, draft: CheckInDraft, onValue: (BodyMeasure, String) -> Unit) {
    val weight = measure == BodyMeasure.WEIGHT
    val hint = draft.hints[measure]
    val wrong = measure in draft.invalid
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NumberStepper(
            value = draft.texts[measure].orEmpty(),
            onValueChange = { onValue(measure, it) },
            step = if (weight) 0.1 else 1.0,
            range = measure.range,
            label = stringResource(measure.labelRes()),
            unit = stringResource(if (weight) R.string.unit_kg else R.string.unit_cm),
            initial = hint ?: measure.start,
            isError = wrong,
        )
        if (wrong) {
            Text(
                stringResource(
                    if (weight) R.string.checkin_range_kg else R.string.checkin_range_cm,
                    formatStepperValue(measure.range.start),
                    formatStepperValue(measure.range.endInclusive),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        val tip = stringResource(measure.tipRes())
        Text(
            if (hint == null) tip else stringResource(R.string.checkin_last, measureValue(measure, hint)) + "\n" + tip,
            style = MaterialTheme.typography.bodySmall,
            color = GymTheme.colors.textDim,
        )
    }
}

@StringRes
private fun BodyMeasure.tipRes(): Int = when (this) {
    BodyMeasure.WEIGHT -> R.string.checkin_tip_weight
    BodyMeasure.WAIST -> R.string.checkin_tip_waist
    BodyMeasure.THIGH -> R.string.checkin_tip_thigh
    BodyMeasure.HIPS -> R.string.checkin_tip_hips
    BodyMeasure.CHEST -> R.string.checkin_tip_chest
    BodyMeasure.ARM -> R.string.checkin_tip_arm
    BodyMeasure.CALF -> R.string.checkin_tip_calf
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(date: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val selectable = remember(today) {
        object : SelectableDates {
            // The picker works in UTC midnights.
            override fun isSelectableDate(utcTimeMillis: Long) = Math.floorDiv(utcTimeMillis, DAY_MS) <= today.toEpochDay()
            override fun isSelectableYear(year: Int) = year <= today.year
        }
    }
    val picker = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * DAY_MS, selectableDates = selectable)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { onPick(picker.selectedDateMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS)) } ?: date) },
                modifier = Modifier.heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.action_cancel)) }
        },
    ) { DatePicker(state = picker) }
}
