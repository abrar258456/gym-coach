package com.company.gymme.gym

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import com.company.gymme.ui.kit.GymCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Place
import com.company.gymme.ui.ChoiceChips
import com.company.gymme.ui.NumberStepper
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GymEquipmentScreen(
    state: GymEquipmentUiState,
    onDumbbells: (Boolean) -> Unit,
    onMaxKg: (String) -> Unit,
    onMats: (Boolean) -> Unit,
    onBench: (Boolean) -> Unit,
    onBands: (Boolean) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.place == Place.HOME) R.string.home_equipment_title else R.string.gym_title))
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val home = state.place == Place.HOME
                Text(
                    stringResource(if (home) R.string.home_equipment_subtitle else R.string.gym_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                )
                YesNoQuestion(if (home) R.string.home_dumbbells_question else R.string.gym_dumbbells_q, state.dumbbells, onDumbbells)
                if (state.dumbbells == true) {
                    NumberStepper(
                        value = state.maxKg,
                        onValueChange = onMaxKg,
                        step = 1.0,
                        range = 1.0..60.0,
                        label = stringResource(R.string.gym_dumbbells_max),
                        unit = stringResource(R.string.unit_kg),
                        initial = GymEquipmentViewModel.DEFAULT_MAX_KG.toDouble(),
                        isError = NumberInput.parseInt(state.maxKg, GymEquipmentViewModel.MAX_KG_RANGE) == null,
                    )
                }
                YesNoQuestion(R.string.gym_mats_q, state.mats, onMats)
                YesNoQuestion(R.string.gym_bench_q, state.bench, onBench)
                YesNoQuestion(R.string.gym_bands_q, state.bands, onBands)
            }
            Button(
                onClick = onSave,
                enabled = state.canSave,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.action_save)) }
        }
    }
}

@Composable
private fun YesNoQuestion(questionRes: Int, answer: Boolean?, onAnswer: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(questionRes), style = MaterialTheme.typography.titleMedium)
        ChoiceChips(
            options = listOf(true, false),
            selected = setOfNotNull(answer),
            label = { stringResource(if (it) R.string.answer_yes else R.string.answer_no) },
            onToggle = onAnswer,
        )
    }
}

/** Programme screen entry that shows what [place] has (or asks for it) and opens the questions. */
@Composable
fun GymEquipmentCard(
    saved: AvailableEquipment?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    place: Place = Place.GYM,
) {
    val home = place == Place.HOME
    GymCard(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (home) R.string.home_equipment_title else R.string.gym_card_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = when {
                    saved != null -> summary(saved)
                    home -> stringResource(R.string.home_equipment_not_answered)
                    else -> stringResource(R.string.gym_card_unanswered)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun summary(equipment: AvailableEquipment): String =
    equipmentSummary(equipment.dumbbellsMaxKg, equipment.hasMats, equipment.hasBench, equipment.hasBands)

/** Lists only what the gym has, e.g. "Dumbbells up to 20 kg · mats · bench"; also used by "Why this plan?". */
@Composable
fun equipmentSummary(dumbbellsMaxKg: Int?, hasMats: Boolean, hasBench: Boolean, hasBands: Boolean = false): String {
    val parts = buildList {
        dumbbellsMaxKg?.let {
            add(stringResource(R.string.gym_card_dumbbells, String.format(Locale.ROOT, "%d", it)))
        }
        if (hasMats) add(stringResource(R.string.gym_card_mats))
        if (hasBench) add(stringResource(R.string.gym_card_bench))
        if (hasBands) add(stringResource(R.string.gym_card_bands))
    }
    val text = if (parts.isEmpty()) {
        stringResource(R.string.gym_card_none)
    } else {
        parts.joinToString(stringResource(R.string.gym_card_separator))
    }
    return stringResource(R.string.gym_card_summary, text.replaceFirstChar { it.titlecase() })
}
