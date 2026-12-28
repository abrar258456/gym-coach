package com.company.gymme.exercise

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.R
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.labelRes
import com.company.gymme.ui.YouTubeVideo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailScreen(
    state: ExerciseDetailUiState,
    onBack: () -> Unit,
    onOpenVideoExternally: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val exercise = state.exercise
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(exercise?.name?.forLanguage(state.language).orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        when {
            exercise != null -> ExerciseDetailContent(exercise, state, onOpenVideoExternally, Modifier.padding(padding))
            state.notFound -> Text(
                stringResource(R.string.exercise_not_found),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            else -> Column(Modifier.padding(padding).fillMaxSize()) {}
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseDetailContent(
    exercise: Exercise,
    state: ExerciseDetailUiState,
    onOpenVideoExternally: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = state.language
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.avoidFor.isNotEmpty()) {
            val separator = stringResource(R.string.list_separator)
            val labels = state.avoidFor.map { stringResource(it.labelRes()) }.joinToString(separator)
            GymCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Text(
                    stringResource(R.string.exercise_avoid_for, labels),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        state.videoId?.let { YouTubeVideo(it, onOpenVideoExternally) }

        AssistChip(onClick = {}, enabled = false, label = { Text(stringResource(exercise.equipment.labelRes())) })

        MuscleChips(R.string.exercise_primary_muscles, exercise.primaryMuscles.map { it.labelRes() })
        if (exercise.secondaryMuscles.isNotEmpty()) {
            MuscleChips(R.string.exercise_secondary_muscles, exercise.secondaryMuscles.map { it.labelRes() })
        }

        ExerciseSetupSteps(exercise, lang)
        Section(R.string.exercise_mistakes_title) {
            exercise.commonMistakes.forLanguage(lang).forEach { mistake ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyLarge)
                    Text(mistake, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Text(
            stringResource(R.string.exercise_pain_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MuscleChips(titleRes: Int, labels: List<Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEach { SuggestionChip(onClick = {}, enabled = false, label = { Text(stringResource(it)) }) }
        }
    }
}

/** The numbered setup steps under their title; shared by the exercise sheet and the logger. */
@Composable
internal fun ExerciseSetupSteps(exercise: Exercise, language: String) {
    Section(R.string.exercise_setup_title) {
        exercise.setupSteps.forLanguage(language).forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${index + 1}.", style = MaterialTheme.typography.bodyLarge)
                Text(step, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Section(titleRes: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
        content()
    }
}
