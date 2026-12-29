package com.company.gymme.exercise

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.navigation.Route
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Sex
import com.company.gymme.progress.model.LiftSeries
import com.company.gymme.progress.model.ProgressStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ExerciseDetailUiState(
    val exercise: Exercise? = null,
    val language: String = "en",
    val videoId: String? = null,
    val avoidFor: Set<Injury> = emptySet(),
    val notFound: Boolean = false,
    /** Which outline the body map uses; null until the profile is read. */
    val sex: Sex? = null,
    /** The user's results for this exercise; null when it was never logged. */
    val results: LiftSeries? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExerciseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    exercises: ExerciseRepository,
    profiles: ProfileRepository,
    auth: AuthRepository,
    workouts: WorkoutRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val id = savedStateHandle.toRoute<Route.ExerciseDetail>().id
    private val language = MutableStateFlow(currentLanguage())

    private val profile = auth.currentUid.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else profiles.observe(uid)
    }

    private val sessions = auth.currentUid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else workouts.observeFinished(uid)
    }

    val uiState: StateFlow<ExerciseDetailUiState> =
        combine(exercises.observeAll(), profile, language, sessions) { all, p, lang, finished ->
            val exercise = all.find { it.id == id }
            ExerciseDetailUiState(
                exercise = exercise,
                language = lang,
                videoId = exercise?.let { VideoChoice.pick(it.videoIds, lang) },
                avoidFor = exercise?.avoidIf.orEmpty() intersect p?.injuries.orEmpty(),
                // Only "not found" once the library has loaded; before that the sheet just waits.
                notFound = exercise == null && all.isNotEmpty(),
                sex = p?.sex,
                results = exercise?.let { ProgressStats.liftOf(it, finished) },
            )
        }.flowOn(computeDispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExerciseDetailUiState(language = language.value))

    /** Re-reads the app language; the sheet recomputes text and video if it changed. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)
}
