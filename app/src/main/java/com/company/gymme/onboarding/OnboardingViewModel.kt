package com.company.gymme.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.local.OnboardingDraftDao
import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.Sex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import javax.inject.Inject

enum class OnboardingStep(val number: Int) {
    ABOUT_YOU(2), GOALS(3), INJURIES(4), TRAINING_DAYS(5), SUMMARY(6);

    companion object {
        fun fromNumber(number: Int): OnboardingStep = entries.firstOrNull { it.number == number } ?: ABOUT_YOU
    }
}

data class OnboardingUiState(
    val step: OnboardingStep,
    val draft: OnboardingDraftEntity,
    val nameInput: String,
    val ageInput: String,
    val heightInput: String,
    val weightInput: String,
    val waistInput: String,
    val canGoNext: Boolean,
    val saving: Boolean,
    /** False until the saved draft (or prefill) has been read; screens show nothing before that. */
    val loaded: Boolean = false,
    /**
     * The Profile form of a user who already trains 4 or 5 days (from the next-block offer): any valid week of 2 to 5
     * days is accepted, not only the 2 or 3 days onboarding offers.
     */
    val wideTrainingDays: Boolean = false,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val draftDao: OnboardingDraftDao,
    private val profiles: ProfileRepository,
    private val localeManager: AppLocaleManager,
    private val systemLanguage: SystemLanguageProvider,
) : ViewModel() {
    private var uid: String? = null
    private var startCalled = false
    private val _uiState = MutableStateFlow(compute(emptyDraft(""), OnboardingStep.ABOUT_YOU, inputsOf(emptyDraft("")), false, false))
    val uiState: StateFlow<OnboardingUiState> = _uiState

    // A single writer keeps draft writes in order; the mutex keeps them from landing after finish().
    private val pendingWrites = Channel<OnboardingDraftEntity>(Channel.CONFLATED)
    private val writeLock = Mutex()
    private var finished = false

    /** Loads the saved draft for the signed-in user (else [prefill]). Only the first call has an effect. */
    fun start(prefill: OnboardingDraftEntity?) {
        if (startCalled) return
        startCalled = true
        val currentUid = auth.currentUid.value ?: return
        uid = currentUid
        viewModelScope.launch {
            val initial = draftDao.get(currentUid)
                ?: prefill?.copy(uid = currentUid)
                ?: emptyDraft(currentUid)
            val step = OnboardingStep.fromNumber(initial.step)
            _uiState.value = compute(initial, step, inputsOf(initial), saving = false, loaded = true)
            launch { for (d in pendingWrites) writeLock.withLock { if (!finished) draftDao.upsert(d) } }
        }
    }

    fun onName(v: String) = editInputs { it.copy(name = v) }
    fun onAge(v: String) = editInputs { it.copy(age = v) }
    fun onHeight(v: String) = editInputs { it.copy(height = v) }
    fun onWeight(v: String) = editInputs { it.copy(weight = v) }
    fun onWaist(v: String) = editInputs { it.copy(waist = v) }
    fun onSex(s: Sex) = editDraft { it.copy(sex = s) }

    fun toggleGoal(g: Goal) = editDraft { it.copy(goals = it.goals.toggled(g)) }

    fun toggleFocus(f: FocusArea) = editDraft {
        if (f !in it.focusAreas && it.focusAreas.size >= ProfileRules.FOCUS_AREAS.last) it
        else it.copy(focusAreas = it.focusAreas.toggled(f))
    }

    fun toggleInjury(i: Injury) = editDraft { it.copy(injuries = it.injuries.toggled(i), injuriesAnswered = true) }

    fun chooseNoInjury() = editDraft { it.copy(injuries = emptySet(), injuriesAnswered = true) }

    fun toggleDay(d: DayOfWeek) = editDraft { it.copy(trainingDays = it.trainingDays.toggled(d)) }

    fun onSessionMinutes(minutes: Int) {
        if (minutes !in ProfileRules.SESSION_MINUTES) return
        editDraft { it.copy(sessionMinutes = minutes) }
    }

    fun next() {
        val s = _uiState.value
        if (!s.loaded || !s.canGoNext) return
        val target = OnboardingStep.entries.getOrNull(s.step.ordinal + 1) ?: return
        moveTo(target)
    }

    fun back() {
        val s = _uiState.value
        if (!s.loaded) return
        OnboardingStep.entries.getOrNull(s.step.ordinal - 1)?.let(::moveTo)
    }

    fun goTo(step: OnboardingStep) {
        if (_uiState.value.loaded) moveTo(step)
    }

    fun finish() {
        val s = _uiState.value
        val currentUid = uid ?: return
        if (!s.loaded || s.saving || finished) return
        val profile = buildProfile(currentUid, s) ?: return
        _uiState.update { it.copy(saving = true) }
        viewModelScope.launch {
            var saved = false
            try {
                writeLock.withLock {
                    if (finished) return@withLock
                    profiles.save(profile)
                    finished = true
                    saved = true
                    draftDao.deleteAll()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the draft; saving goes back to false below so the user can tap again.
            } finally {
                // On success stay "saving" until the app moves on, so a second tap does nothing.
                if (!saved) _uiState.update { it.copy(saving = false) }
            }
        }
    }

    private fun moveTo(step: OnboardingStep) {
        val s = _uiState.value
        publish(s.draft, step, inputsOf(s))
    }

    private fun editDraft(change: (OnboardingDraftEntity) -> OnboardingDraftEntity) {
        val s = _uiState.value
        if (!s.loaded) return
        publish(change(s.draft), s.step, inputsOf(s))
    }

    private fun editInputs(change: (Inputs) -> Inputs) {
        val s = _uiState.value
        if (!s.loaded) return
        val inputs = change(inputsOf(s))
        // Only values that parse reach the draft; the raw text stays in the inputs.
        val d = s.draft.copy(
            name = ProfileRules.normalizeName(inputs.name),
            age = NumberInput.parseInt(inputs.age, ProfileRules.AGE),
            heightCm = NumberInput.parseInt(inputs.height, ProfileRules.HEIGHT_CM),
            weightKg = NumberInput.parseDecimal(inputs.weight, ProfileRules.WEIGHT_KG),
            waistCm = NumberInput.parseInt(inputs.waist, ProfileRules.WAIST_CM),
        )
        publish(d, s.step, inputs)
    }

    private fun publish(draft: OnboardingDraftEntity, step: OnboardingStep, inputs: Inputs) {
        val d = draft.copy(step = step.number, updatedAt = System.currentTimeMillis())
        _uiState.value = compute(d, step, inputs, _uiState.value.saving, loaded = true)
        pendingWrites.trySend(d)
    }

    private fun buildProfile(uid: String, s: OnboardingUiState): Profile? {
        val d = s.draft
        if (!isDraftComplete(s)) return null
        return Profile(
            uid = uid,
            name = d.name!!,
            sex = d.sex!!,
            age = d.age!!,
            heightCm = d.heightCm!!,
            weightKg = d.weightKg,
            waistCm = d.waistCm,
            goals = d.goals,
            focusAreas = d.focusAreas,
            injuries = d.injuries,
            level = Level.BEGINNER,
            trainingDays = d.trainingDays,
            language = localeManager.current().toProfileLanguage(systemLanguage),
            updatedAt = 0,
            sessionMinutes = d.sessionMinutes,
        )
    }

    private data class Inputs(
        val name: String, val age: String, val height: String, val weight: String, val waist: String,
    )

    private fun inputsOf(s: OnboardingUiState) =
        Inputs(s.nameInput, s.ageInput, s.heightInput, s.weightInput, s.waistInput)

    private fun inputsOf(d: OnboardingDraftEntity) = Inputs(
        name = d.name.orEmpty(),
        age = d.age?.toString().orEmpty(),
        height = d.heightCm?.toString().orEmpty(),
        weight = d.weightKg?.toString().orEmpty(),
        waist = d.waistCm?.toString().orEmpty(),
    )

    private companion object {

        fun emptyDraft(uid: String) = OnboardingDraftEntity(
            uid = uid, step = OnboardingStep.ABOUT_YOU.number, name = null, sex = null, age = null,
            heightCm = null, weightKg = null, waistCm = null, goals = emptySet(), focusAreas = emptySet(),
            injuries = emptySet(), injuriesAnswered = false,
            trainingDays = ProfileRules.DEFAULT_TRAINING_DAYS, updatedAt = 0,
        )

        fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

        fun isDraftComplete(s: OnboardingUiState): Boolean {
            val d = s.draft
            return d.name != null && d.sex != null && d.age != null && d.heightCm != null &&
                optionalOk(s.weightInput, d.weightKg) && optionalOk(s.waistInput, d.waistCm) &&
                ProfileRules.isValidGoals(d.goals) && ProfileRules.isValidFocusAreas(d.focusAreas) &&
                d.injuriesAnswered && ProfileRules.isChoosableTrainingDays(d.trainingDays)
        }

        /** An optional field is fine when empty, or when what was typed parsed into [parsed]. */
        fun optionalOk(input: String, parsed: Any?) = input.isBlank() || parsed != null

        fun compute(
            draft: OnboardingDraftEntity,
            step: OnboardingStep,
            inputs: Inputs,
            saving: Boolean,
            loaded: Boolean,
        ): OnboardingUiState {
            val state = OnboardingUiState(
                step = step, draft = draft,
                nameInput = inputs.name, ageInput = inputs.age, heightInput = inputs.height,
                weightInput = inputs.weight, waistInput = inputs.waist,
                canGoNext = false, saving = saving, loaded = loaded,
            )
            val d = draft
            val ok = when (step) {
                OnboardingStep.ABOUT_YOU -> d.name != null && d.sex != null && d.age != null &&
                    d.heightCm != null && optionalOk(inputs.weight, d.weightKg) &&
                    optionalOk(inputs.waist, d.waistCm)
                OnboardingStep.GOALS ->
                    ProfileRules.isValidGoals(d.goals) && ProfileRules.isValidFocusAreas(d.focusAreas)
                OnboardingStep.INJURIES -> d.injuriesAnswered
                OnboardingStep.TRAINING_DAYS -> ProfileRules.isChoosableTrainingDays(d.trainingDays)
                OnboardingStep.SUMMARY -> isDraftComplete(state)
            }
            return state.copy(canGoNext = ok)
        }
    }
}
