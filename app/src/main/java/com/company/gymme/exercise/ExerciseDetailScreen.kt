package com.company.gymme.exercise

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.exercise.model.Requirement
import com.company.gymme.profile.model.Sex
import com.company.gymme.profile.model.labelRes
import com.company.gymme.progress.bestText
import com.company.gymme.progress.model.LiftSeries
import com.company.gymme.ui.VideoOnDemand
import com.company.gymme.ui.body.BesideBodyMap
import com.company.gymme.ui.body.BodyMap
import com.company.gymme.ui.body.ColorKey
import com.company.gymme.ui.body.bodyMapWidth
import com.company.gymme.ui.body.muscleNames
import com.company.gymme.ui.figure.FigureAnimation
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.Pill
import com.company.gymme.ui.theme.GymTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailScreen(
    state: ExerciseDetailUiState,
    onBack: () -> Unit,
    onOpenVideoExternally: (String) -> Unit,
    onOpenResults: (String) -> Unit,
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
            exercise != null -> ExerciseDetailContent(exercise, state, onOpenVideoExternally, onOpenResults, Modifier.padding(padding))
            state.notFound -> Text(
                stringResource(R.string.exercise_not_found),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            else -> Column(Modifier.padding(padding).fillMaxSize()) {}
        }
    }
}

@Composable
private fun ExerciseDetailContent(
    exercise: Exercise,
    state: ExerciseDetailUiState,
    onOpenVideoExternally: (String) -> Unit,
    onOpenResults: (String) -> Unit,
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
        FigureAnimation(exercise.id, exercise.name.forLanguage(lang), Modifier.fillMaxWidth())
        state.videoId?.let { VideoOnDemand(it, onOpenVideoExternally) }

        FactChips(exercise)
        MusclesCard(exercise, state.sex)
        GymCard(Modifier.fillMaxWidth()) { ExerciseSetupSteps(exercise, lang) }
        GymCard(Modifier.fillMaxWidth()) {
            Section(R.string.exercise_mistakes_title) {
                exercise.commonMistakes.forLanguage(lang).forEach { mistake ->
                    MarkedRow(mistake) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = GymTheme.colors.warn,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        state.results?.let { ResultsCard(it) { onOpenResults(exercise.id) } }
        Text(
            stringResource(R.string.exercise_pain_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The equipment, where it can be done, the level and what else it needs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactChips(exercise: Exercise) {
    val gymOnly = exercise.equipment == Equipment.MACHINE || exercise.equipment == Equipment.CABLE
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(stringResource(exercise.equipment.labelRes()))
        Pill(stringResource(if (gymOnly) R.string.place_gym else R.string.exercise_place_both))
        exercise.requires.sorted().forEach { need ->
            Pill(
                stringResource(
                    when (need) {
                        Requirement.BENCH -> R.string.exercise_needs_bench
                        Requirement.BANDS -> R.string.exercise_needs_bands
                    },
                ),
            )
        }
        if (exercise.beginnerSafe) Pill(stringResource(R.string.exercise_beginner))
    }
}

@Composable
private fun MusclesCard(exercise: Exercise, sex: Sex?) {
    val g = GymTheme.colors
    val secondary = exercise.secondaryMuscles - exercise.primaryMuscles.toSet()
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.exercise_muscles_title), style = MaterialTheme.typography.titleMedium)
        BesideBodyMap(
            mapWidth = bodyMapWidth(150.dp),
            map = {
                // The names next to it say the same.
                BodyMap(
                    sex = sex,
                    colorOf = { muscle ->
                        when (muscle) {
                            in exercise.primaryMuscles -> g.bodyMain
                            in secondary -> g.bodySecond
                            else -> null
                        }
                    },
                    description = null,
                    modifier = Modifier.height(150.dp),
                )
            },
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MuscleGroup(R.string.exercise_primary_muscles, g.bodyMain, exercise.primaryMuscles)
                if (secondary.isNotEmpty()) MuscleGroup(R.string.exercise_secondary_muscles, g.bodySecond, secondary)
            }
        }
    }
}

@Composable
private fun MuscleGroup(@StringRes title: Int, color: Color, muscles: List<Muscle>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ColorKey(color, stringResource(title))
        Text(muscleNames(muscles), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The best set of the latest session; opens the exercise's whole history. */
@Composable
private fun ResultsCard(results: LiftSeries, onOpen: () -> Unit) {
    GymCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.exercise_results_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.progress_lift_latest, bestText(results.measure, results.latest)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymTheme.colors.textDim,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

/** A line of text after a small round [mark]. */
@Composable
private fun MarkedRow(text: String, mark: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Grows with large text instead of cutting the number.
        Box(
            Modifier.background(GymTheme.colors.raised, CircleShape).sizeIn(minWidth = 28.dp, minHeight = 28.dp),
            contentAlignment = Alignment.Center,
        ) { mark() }
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(top = 2.dp))
    }
}

/** The numbered setup steps under their title; shared by the exercise sheet and the logger. */
@Composable
internal fun ExerciseSetupSteps(exercise: Exercise, language: String) {
    Section(R.string.exercise_setup_title) {
        exercise.setupSteps.forLanguage(language).forEachIndexed { index, step ->
            MarkedRow(step) {
                // Latin digits in every language.
                Text(
                    String.format(Locale.ROOT, "%d", index + 1),
                    style = MaterialTheme.typography.labelLarge,
                    color = GymTheme.colors.accentText,
                )
            }
        }
    }
}

@Composable
private fun Section(titleRes: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
        content()
    }
}
