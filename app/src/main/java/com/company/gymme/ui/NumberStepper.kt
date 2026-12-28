package com.company.gymme.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.NumberInput
import java.util.Locale
import kotlin.math.round

/**
 * Text field with -/+ buttons. [value] is the raw text; the buttons parse it, move by [step]
 * within [range] and report the result formatted with Latin digits. [initial] is where the
 * first tap starts when the field is empty or unreadable.
 */
@Composable
fun NumberStepper(
    value: String,
    onValueChange: (String) -> Unit,
    step: Double,
    range: ClosedFloatingPointRange<Double>,
    label: String,
    unit: String?,
    modifier: Modifier = Modifier,
    initial: Double = range.start,
    isError: Boolean = false,
) {
    val current = NumberInput.parseDecimal(value, range)
    fun move(direction: Int) {
        val base = current ?: initial
        val target = if (current == null) base else base + direction * step
        val next = round(target.coerceIn(range.start, range.endInclusive) * 10) / 10
        onValueChange(formatStepperValue(next))
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val decrease = stringResource(R.string.cd_decrease, label)
        FilledTonalIconButton(
            onClick = { move(-1) },
            modifier = Modifier.size(52.dp).semantics { contentDescription = decrease },
        ) { Icon(painterResource(R.drawable.ic_remove), contentDescription = null) }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            suffix = unit?.let { { Text(it) } },
            singleLine = true,
            isError = isError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp),
        )
        val increase = stringResource(R.string.cd_increase, label)
        FilledTonalIconButton(
            onClick = { move(1) },
            modifier = Modifier.size(52.dp).semantics { contentDescription = increase },
        ) { Icon(Icons.Filled.Add, contentDescription = null) }
    }
}

/** Whole values without decimals ("20"), others with one ("22.5"); always Latin digits. */
fun formatStepperValue(value: Double): String {
    val rounded = round(value * 10) / 10
    return if (rounded % 1.0 == 0.0) String.format(Locale.ROOT, "%d", rounded.toLong())
    else String.format(Locale.ROOT, "%.1f", rounded)
}
