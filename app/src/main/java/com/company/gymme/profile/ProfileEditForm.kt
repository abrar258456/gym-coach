package com.company.gymme.profile

import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.onboarding.OnboardingStep
import com.company.gymme.onboarding.OnboardingUiState
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.Sex
import com.company.gymme.profile.model.formatWeightKg
import java.time.DayOfWeek

/**
 * Edit state for one profile section. Reuses the onboarding step composables by presenting itself
 * as an [OnboardingUiState]; the draft entity is only a carrier and is never written to Room.
 */
data class ProfileEditForm(
    val base: Profile,
    val section: ProfileSection,
    private val draft: OnboardingDraftEntity,
    private val nameInput: String,
    private val ageInput: String,
    private val heightInput: String,
    private val weightInput: String,
    private val waistInput: String,
) {
    val isValid: Boolean
        get() = when (section) {
            ProfileSection.ABOUT_YOU -> draft.name != null && draft.age != null && draft.heightCm != null &&
                optionalOk(weightInput, draft.weightKg) && optionalOk(waistInput, draft.waistCm)
            ProfileSection.GOALS -> ProfileRules.isValidGoals(draft.goals) &&
                ProfileRules.isValidFocusAreas(draft.focusAreas)
            ProfileSection.INJURIES -> true
            ProfileSection.TRAINING_DAYS -> if (wideTrainingDays) {
                ProfileRules.isValidTrainingDays(draft.trainingDays)
            } else {
                ProfileRules.isChoosableTrainingDays(draft.trainingDays)
            }
        }

    /** A user already on 4 or 5 days (from the next-block offer) may keep or edit any valid week of 2 to 5 days. */
    private val wideTrainingDays: Boolean
        get() = base.trainingDays.size > ProfileRules.CHOOSABLE_TRAINING_DAY_COUNT.last

    fun toUiState() = OnboardingUiState(
        step = when (section) {
            ProfileSection.ABOUT_YOU -> OnboardingStep.ABOUT_YOU
            ProfileSection.GOALS -> OnboardingStep.GOALS
            ProfileSection.INJURIES -> OnboardingStep.INJURIES
            ProfileSection.TRAINING_DAYS -> OnboardingStep.TRAINING_DAYS
        },
        draft = draft,
        nameInput = nameInput, ageInput = ageInput, heightInput = heightInput,
        weightInput = weightInput, waistInput = waistInput,
        canGoNext = isValid, saving = false, loaded = true,
        wideTrainingDays = wideTrainingDays,
    )

    /** The base profile with only this section's fields replaced. */
    fun toProfile(): Profile = when (section) {
        ProfileSection.ABOUT_YOU -> base.copy(
            name = draft.name ?: base.name, sex = draft.sex ?: base.sex,
            age = draft.age ?: base.age, heightCm = draft.heightCm ?: base.heightCm,
            weightKg = draft.weightKg.takeIf { weightInput.isNotBlank() },
            waistCm = draft.waistCm.takeIf { waistInput.isNotBlank() },
        )
        ProfileSection.GOALS -> base.copy(goals = draft.goals, focusAreas = draft.focusAreas)
        ProfileSection.INJURIES -> base.copy(injuries = draft.injuries)
        ProfileSection.TRAINING_DAYS -> base.copy(trainingDays = draft.trainingDays, sessionMinutes = draft.sessionMinutes)
    }

    fun withName(v: String) = withInputs(name = v)
    fun withAge(v: String) = withInputs(age = v)
    fun withHeight(v: String) = withInputs(height = v)
    fun withWeight(v: String) = withInputs(weight = v)
    fun withWaist(v: String) = withInputs(waist = v)
    fun withSex(s: Sex) = copy(draft = draft.copy(sex = s))
    fun toggleGoal(g: Goal) = copy(draft = draft.copy(goals = draft.goals.toggled(g)))

    fun toggleFocus(f: FocusArea) =
        if (f !in draft.focusAreas && draft.focusAreas.size >= ProfileRules.FOCUS_AREAS.last) this
        else copy(draft = draft.copy(focusAreas = draft.focusAreas.toggled(f)))

    fun toggleInjury(i: Injury) =
        copy(draft = draft.copy(injuries = draft.injuries.toggled(i), injuriesAnswered = true))

    fun clearInjuries() = copy(draft = draft.copy(injuries = emptySet(), injuriesAnswered = true))
    fun toggleDay(d: DayOfWeek) = copy(draft = draft.copy(trainingDays = draft.trainingDays.toggled(d)))

    /** Only the offered lengths; any other value leaves the form unchanged. */
    fun withSessionMinutes(minutes: Int) =
        if (minutes in ProfileRules.SESSION_MINUTES) copy(draft = draft.copy(sessionMinutes = minutes)) else this

    private fun withInputs(
        name: String = nameInput, age: String = ageInput, height: String = heightInput,
        weight: String = weightInput, waist: String = waistInput,
    ) = copy(
        // Only values that parse reach the draft; the raw text stays in the inputs.
        draft = draft.copy(
            name = ProfileRules.normalizeName(name),
            age = NumberInput.parseInt(age, ProfileRules.AGE),
            heightCm = NumberInput.parseInt(height, ProfileRules.HEIGHT_CM),
            weightKg = NumberInput.parseDecimal(weight, ProfileRules.WEIGHT_KG),
            waistCm = NumberInput.parseInt(waist, ProfileRules.WAIST_CM),
        ),
        nameInput = name, ageInput = age, heightInput = height, weightInput = weight, waistInput = waist,
    )

    companion object {
        fun from(profile: Profile, section: ProfileSection) = ProfileEditForm(
            base = profile, section = section,
            draft = OnboardingDraftEntity(
                uid = profile.uid, step = 0, name = profile.name, sex = profile.sex, age = profile.age,
                heightCm = profile.heightCm, weightKg = profile.weightKg, waistCm = profile.waistCm,
                goals = profile.goals, focusAreas = profile.focusAreas, injuries = profile.injuries,
                injuriesAnswered = true, trainingDays = profile.trainingDays, updatedAt = 0,
                sessionMinutes = profile.sessionMinutes,
            ),
            nameInput = profile.name,
            ageInput = profile.age.toString(),
            heightInput = profile.heightCm.toString(),
            weightInput = profile.weightKg?.let { formatWeightKg(it) }.orEmpty(),
            waistInput = profile.waistCm?.toString().orEmpty(),
        )

        private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

        /** An optional field is fine when empty, or when what was typed parsed into [parsed]. */
        private fun optionalOk(input: String, parsed: Any?) = input.isBlank() || parsed != null
    }
}
