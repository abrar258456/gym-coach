package com.company.gymme.exercise

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.company.gymme.workout.model.WorkoutDefaults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.text.Collator
import java.util.Locale
import javax.inject.Inject

data class ExerciseRow(val id: String, val name: String, val equipment: Equipment, val avoidFor: Set<Injury>)

data class ExerciseListUiState(
    /** The query these rows were filtered with; the search field reads [ExerciseListViewModel.query] instead. */
    val query: String = "",
    val equipment: Equipment? = null,
    val focus: Set<FocusArea> = emptySet(),
    val rows: List<ExerciseRow> = emptyList(),
    val warmups: List<ExerciseRow> = emptyList(),
    /** False until the library has been read into Room; the screen shows a progress indicator meanwhile. */
    val loaded: Boolean = false,
)

private data class Filters(
    val equipment: Equipment? = null,
    val focus: Set<FocusArea> = emptySet(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExerciseListViewModel @Inject constructor(
    exercises: ExerciseRepository,
    profiles: ProfileRepository,
    auth: AuthRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
) : ViewModel() {
    private val _query = MutableStateFlow("")

    /** Updated synchronously on every keystroke so the text field never lags or drops characters. */
    val query: StateFlow<String> = _query.asStateFlow()

    private val filters = MutableStateFlow(Filters())
    private val language = MutableStateFlow(currentLanguage())

    private val profile = auth.currentUid.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else profiles.observe(uid)
    }

    val uiState: StateFlow<ExerciseListUiState> =
        combine(exercises.observeAll(), profile, _query, filters, language) { all, p, q, f, lang ->
            buildState(all, p?.injuries.orEmpty(), q, f, lang)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExerciseListUiState())

    /** Re-reads the app language; the list recomputes names and order if it changed. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    fun onQuery(q: String) {
        _query.value = q
    }

    fun onEquipment(e: Equipment?) = filters.update { it.copy(equipment = e) }

    fun toggleFocus(f: FocusArea) = filters.update {
        it.copy(focus = if (f in it.focus) it.focus - f else it.focus + f)
    }

    private fun buildState(
        all: List<Exercise>,
        injuries: Set<Injury>,
        query: String,
        f: Filters,
        lang: String,
    ): ExerciseListUiState {
        val collator = Collator.getInstance(Locale.forLanguageTag(lang))
        fun List<Exercise>.toRows() = map { e ->
            ExerciseRow(e.id, e.name.forLanguage(lang), e.equipment, e.avoidIf intersect injuries)
        }.sortedWith { a, b -> collator.compare(a.name, b.name) }

        val searched = all.filter { ExerciseSearch.matches(query, it.name.forLanguage(lang)) }
        // The finisher walk is listed with the warm-up cardio, never among the exercises.
        val (warmups, main) = searched.partition { WorkoutDefaults.isCardio(it) }
        val rows = main.filter { e ->
            (f.equipment == null || e.equipment == f.equipment) &&
                (f.focus.isEmpty() || e.primaryMuscles.any { it.focusArea in f.focus })
        }
        return ExerciseListUiState(query, f.equipment, f.focus, rows.toRows(), warmups.toRows(), loaded = all.isNotEmpty())
    }
}
