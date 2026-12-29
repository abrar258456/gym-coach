package com.company.gymme.programme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.plan.model.FoodTip
import com.company.gymme.plan.model.FoodTips
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanEstimate
import com.company.gymme.plan.model.PlanExplanation
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.WeekGuide
import com.company.gymme.plan.model.WeekNote
import com.company.gymme.plan.model.WhyLine
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** A working exercise of a plan day with this week's [sets]; [name] is in the app language and [reps] a RepsToken string. */
data class ProgrammeExercise(val id: String, val name: String, val sets: Int, val reps: String)

/** [name] is the stored English day name (the screen shows its label); [walkMinutes] the finisher walk, gym only. */
data class ProgrammeDay(
    val index: Int,
    val isNext: Boolean,
    val exerciseCount: Int,
    val setCount: Int,
    val minutes: Int,
    val focusAreas: List<FocusArea>,
    val warmupNames: List<String>,
    val exercises: List<ProgrammeExercise>,
    val name: String = "",
    val walkMinutes: Int? = null,
    /** The day's main muscles, for its body map. */
    val muscles: Set<Muscle> = emptySet(),
)

data class ProgrammeUiState(
    val loading: Boolean = true,
    val hasPlan: Boolean = false,
    /** Today's week of the block and the block's weeks; null when the plan has no dates. */
    val week: Int? = null,
    val weeks: Int? = null,
    /** This week's note, shown under the week; null outside the block's dates and once it is over. */
    val weekNote: WeekNote? = null,
    val coachNote: String? = null,
    val coachNoteKey: String? = null,
    val days: List<ProgrammeDay> = emptyList(),
    /** "Why this plan?" lines; empty until the profile is read. */
    val whyLines: List<WhyLine> = emptyList(),
    /** The "Why this plan?" card shows all its lines, not only the first ones. */
    val whyExpanded: Boolean = false,
    /** Whose days [days] are: the switch's choice, else the profile's usual place. */
    val place: Place = Place.GYM,
    /** The profile was read, so the "Your home" card can tell "not answered yet" from loading. */
    val profileLoaded: Boolean = false,
    /** The home equipment; null until answered. */
    val homeEquipment: AvailableEquipment? = null,
    /** The "Food and sleep" tips for the profile's goals ([FoodTips]); empty until the profile is read. */
    val foodTips: List<FoodTip> = emptyList(),
    /** Which outline the body maps use; null until the profile is read. */
    val sex: Sex? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProgrammeViewModel @Inject constructor(
    auth: AuthRepository,
    private val plans: PlanRepository,
    exercises: ExerciseRepository,
    workouts: WorkoutRepository,
    profiles: ProfileRepository,
    machines: GymMachineRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
) : ViewModel() {
    private val language = MutableStateFlow(currentLanguage())
    private val whyExpanded = MutableStateFlow(false)
    // Null until the switch is used: the profile's usual place applies. Never stored.
    private val selectedPlace = MutableStateFlow<Place?>(null)

    val uiState: StateFlow<ProgrammeUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(ProgrammeUiState(loading = false))
            } else {
                // Recent sessions only serve as the signal that the next day may have changed.
                val planInputs = combine(
                    plans.observeActive(uid), exercises.observeAll(), workouts.observeRecent(uid), language,
                ) { plan, library, _, lang -> Triple(plan, library, lang) }
                combine(
                    planInputs, profiles.observe(uid), machines.observeExerciseIds(uid), selectedPlace,
                ) { (plan, library, lang), profile, machineIds, selected ->
                    val place = selected ?: profile?.defaultPlace ?: Place.GYM
                    val state = if (plan == null) {
                        ProgrammeUiState(loading = false)
                    } else {
                        val byId = library.associateBy { it.id }
                        // Without a profile the home days cannot be worked out: only the stored ones show.
                        val homeDays = if (place != Place.HOME) {
                            null
                        } else if (profile != null) {
                            plans.homeDays(plan, profile)
                        } else {
                            plan.days.map { it.home ?: PlanDayVariant(emptyList(), emptyList()) }
                        }
                        stateOf(plan, byId, plans.lastPlanDayId(uid, plan.id), lang, homeDays, plans.firstPlanStart(uid))
                            .copy(whyLines = whyLines(profile, plan, byId, machineIds))
                    }
                    state.copy(
                        place = place,
                        profileLoaded = profile != null,
                        homeEquipment = profile?.homeEquipment,
                        sex = profile?.sex,
                        foodTips = profile?.let { FoodTips.forGoals(it.goals) }.orEmpty(),
                    )
                }
            }
        }
        .combine(whyExpanded) { state, expanded -> state.copy(whyExpanded = expanded) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgrammeUiState())

    /** "Show all" / "Show less" on the "Why this plan?" card. */
    fun toggleWhy() {
        whyExpanded.value = !whyExpanded.value
    }

    /** The Gym / Home switch: shows the days of [place] (not stored). */
    fun selectPlace(place: Place) {
        selectedPlace.value = place
    }

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    /**
     * [homeDays]: the home version of each day to show instead of the gym days; null shows the gym days. The days
     * show this week's sets ([WeekGuide]); the stored plan never changes.
     */
    private fun stateOf(
        plan: Plan,
        library: Map<String, Exercise>,
        lastPlanDayId: String?,
        lang: String,
        homeDays: List<PlanDayVariant>?,
        firstPlanStart: LocalDate?,
    ): ProgrammeUiState {
        val next = plans.nextDayIndex(plan, lastPlanDayId)
        val today = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()
        val block = PlanEstimate.blockWeek(plan.startDate, plan.endDate, today)
        val guide = WeekGuide.forPlan(plan, today, firstPlanStart)
        fun name(id: String) = library[id]?.name?.forLanguage(lang) ?: id
        return ProgrammeUiState(
            loading = false,
            hasPlan = true,
            week = block?.first,
            weeks = block?.second,
            weekNote = guide?.note,
            coachNote = plan.coachNote,
            coachNoteKey = plan.coachNoteKey,
            days = plan.days.mapIndexed { index, gymDay ->
                // The finisher walk is a gym-only part of the day.
                val placeDay = homeDays?.getOrNull(index)
                    ?.let { gymDay.copy(warmup = it.warmup, exercises = it.exercises, finisher = null) } ?: gymDay
                val day = guide?.let { placeDay.copy(exercises = it.dose.applyTo(placeDay.exercises)) } ?: placeDay
                ProgrammeDay(
                    index = index,
                    name = gymDay.name,
                    walkMinutes = PlanEstimate.finisherMinutes(day),
                    isNext = index == next,
                    exerciseCount = day.exercises.size,
                    setCount = PlanEstimate.setCount(day),
                    minutes = PlanEstimate.minutes(day, library),
                    focusAreas = PlanEstimate.focusAreas(day, library),
                    muscles = PlanEstimate.muscles(day, library),
                    warmupNames = day.warmup.map(::name),
                    exercises = day.exercises.map { ProgrammeExercise(it.exerciseId, name(it.exerciseId), it.sets, it.reps) },
                )
            },
        )
    }

    /**
     * The lines describe the starter rules for the current profile: shown only for a starter plan built from
     * exactly these inputs (not while an updated plan waits for review, nor for an AI plan).
     */
    private fun whyLines(profile: Profile?, plan: Plan, library: Map<String, Exercise>, machineIds: Set<String>): List<WhyLine> {
        if (profile == null || plan.source != PlanSource.TEMPLATE) return emptyList()
        if (plan.inputsSignature != PlanRules.signature(profile, machineIds)) return emptyList()
        return PlanExplanation.lines(profile, PlanExplanation.machinesUsed(plan, library, machineIds), plan.stage)
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)
}
