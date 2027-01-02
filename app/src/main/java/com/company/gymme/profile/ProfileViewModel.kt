package com.company.gymme.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.group.GroupRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.reminder.Reminders
import com.company.gymme.ui.theme.Accent
import com.company.gymme.ui.theme.AccentStore
import com.company.gymme.ui.theme.ThemeMode
import com.company.gymme.ui.theme.ThemeModeStore
import com.company.gymme.workout.RestTimer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class ProfileUiState(
    val profile: Profile?,
    val language: AppLanguage,
    val options: List<AppLanguage> = AppLanguage.entries,
    val confirmSignOut: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: Accent = Accent.LIME,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val plans: PlanRepository,
    private val machines: GymMachineRepository,
    private val bodyMetrics: BodyMetricRepository,
    private val groups: GroupRepository,
    private val localeManager: AppLocaleManager,
    private val syncScheduler: SyncScheduler,
    private val systemLanguage: SystemLanguageProvider,
    private val restTimer: RestTimer,
    private val themeModes: ThemeModeStore,
    private val accents: AccentStore,
    private val reminders: Reminders,
) : ViewModel() {
    private val language = MutableStateFlow(localeManager.current())
    private val confirming = MutableStateFlow(false)
    private var signOutJob: Job? = null

    val uiState: StateFlow<ProfileUiState> = combine(
        auth.currentUid
            .flatMapLatest { uid -> if (uid == null) flowOf(null) else profiles.observe(uid) }
            // combine waits for every source; don't hold the language back until Room answers.
            .onStart { emit(null) },
        language,
        confirming,
        themeModes.mode,
        accents.accent,
    ) { profile, language, confirm, theme, accent ->
        ProfileUiState(profile, language, confirmSignOut = confirm, themeMode = theme, accent = accent)
    }
        .stateIn(
            viewModelScope, SharingStarted.Eagerly,
            ProfileUiState(profile = null, language = localeManager.current(), themeMode = themeModes.get(), accent = accents.accent.value),
        )

    fun onLanguageSelected(language: AppLanguage) {
        // Re-applying the same locale would still recreate the Activity.
        if (language == this.language.value) return
        localeManager.apply(language)
        this.language.value = language
        viewModelScope.launch {
            val uid = auth.currentUid.value ?: return@launch
            val profile = profiles.getLocal(uid) ?: return@launch
            val code = language.toProfileLanguage(systemLanguage)
            if (profile.language != code) profiles.save(profile.copy(language = code))
        }
    }

    fun onThemeMode(mode: ThemeMode) {
        if (mode != themeModes.get()) themeModes.set(mode)
    }

    fun onAccent(accent: Accent) = accents.set(accent)

    /** The "Usual place" row: stored at once (the plan does not depend on it). */
    fun onDefaultPlace(place: Place) {
        viewModelScope.launch {
            val uid = auth.currentUid.value ?: return@launch
            val profile = profiles.getLocal(uid) ?: return@launch
            if (profile.defaultPlace != place) profiles.save(profile.copy(defaultPlace = place))
        }
    }

    fun saveSection(updated: Profile) {
        viewModelScope.launch { profiles.save(updated) }
    }

    fun requestSignOut() {
        if (signOutJob?.isActive == true) return
        signOutJob = viewModelScope.launch {
            val uid = auth.currentUid.value
            if (uid != null && (hasUnsent(uid) || groups.hasUnsent(uid))) {
                syncScheduler.syncNow()
                val sent = withTimeoutOrNull(SYNC_WAIT_MS) {
                    while (hasUnsent(uid) || groups.hasUnsent(uid)) delay(POLL_MS)
                    true
                }
                // Group news alone are worth the wait, not a warning: my own data is safe.
                if (sent == null && hasUnsent(uid)) {
                    confirming.value = true
                    return@launch
                }
            }
            clearAndSignOut()
        }
    }

    fun confirmSignOut() {
        confirming.value = false
        viewModelScope.launch { clearAndSignOut() }
    }

    fun dismissSignOut() {
        confirming.value = false
    }

    private suspend fun hasUnsent(uid: String) =
        profiles.hasPending(uid) || workouts.hasUnsent(uid) || plans.hasUnsent(uid) ||
            machines.hasUnsent(uid) || bodyMetrics.hasUnsent(uid)

    private suspend fun clearAndSignOut() {
        restTimer.skip()
        groups.clearLocal() // first: see GroupRepository.publish
        workouts.clearLocal()
        plans.clearLocal()
        machines.clearLocal()
        bodyMetrics.clearLocal()
        profiles.clearLocal()
        reminders.clear()
        auth.signOut()
    }

    private companion object {
        const val SYNC_WAIT_MS = 5_000L
        const val POLL_MS = 250L
    }
}
