package com.company.gymme.navigation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.group.GroupRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.profile.RemoteFetch
import com.company.gymme.data.profile.RemoteProfile
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.reminder.Reminders
import com.company.gymme.workout.RestTimer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppStartViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val plans: PlanRepository,
    private val machines: GymMachineRepository,
    private val bodyMetrics: BodyMetricRepository,
    private val groups: GroupRepository,
    private val localeManager: AppLocaleManager,
    private val restTimer: RestTimer,
    private val reminders: Reminders,
) : ViewModel() {
    private val retryCount = MutableStateFlow(0)
    private val _state = MutableStateFlow<AppStartState>(AppStartState.Loading)
    val state: StateFlow<AppStartState> = _state

    init {
        auth.currentUid
            .flatMapLatest { uid -> if (uid == null) flowOf(AppStartState.SignedOut) else resolve(uid) }
            .onEach { _state.value = it }
            .launchIn(viewModelScope)
        pullHistoryOnceProfileExists()
    }

    /**
     * Restores finished sessions, plans, gym machines and body metrics on every signed-in start once a local profile exists. pullOnce does nothing
     * after one successful pull for the uid, so a pull that failed offline is retried on the next start. It runs
     * beside the start-up flow and never changes [state].
     */
    private fun pullHistoryOnceProfileExists() {
        auth.currentUid
            .flatMapLatest { uid ->
                if (uid == null) emptyFlow() else flow {
                    profiles.observe(uid).first { it != null }
                    emit(uid)
                }
            }
            .onEach { uid ->
                // Independent pulls: one failing (offline, bad document) must not block the other.
                pullLogged("sessions") { workouts.pullOnce(uid) }
                // Machines first: plans are judged against them (an AI plan needs its machines).
                pullLogged("gym machines") { machines.pullOnce(uid) }
                pullLogged("plans") { plans.pullOnce(uid) }
                pullLogged("body metrics") { bodyMetrics.pullOnce(uid) }
                pullLogged("group") { groups.refresh(uid) }
            }
            .launchIn(viewModelScope)
    }

    private suspend fun pullLogged(what: String, pull: suspend () -> Unit) {
        try {
            pull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AppStart", "Could not pull $what", e)
        }
    }

    fun signOut() {
        restTimer.skip()
        viewModelScope.launch {
            groups.clearLocal() // first: see GroupRepository.publish
            workouts.clearLocal()
            plans.clearLocal()
            machines.clearLocal()
            bodyMetrics.clearLocal()
            profiles.clearLocal()
            reminders.clear()
            auth.signOut()
        }
    }

    fun retry() {
        retryCount.value += 1
    }

    private fun resolve(uid: String): Flow<AppStartState> = combine(
        profiles.observe(uid),
        retryCount.transformLatest { _ ->
            emit(Result.success(null))
            emit(runCatching { fetchIfNoLocal(uid) }.onFailure { if (it is CancellationException) throw it })
        },
    ) { local, outcome ->
        // A thrown (non-network) fetch error is not a RemoteFetch, so it is mapped here.
        if (outcome.isFailure && local == null) AppStartState.FetchFailed
        else AppStart.decide(uid, local, outcome.getOrNull())
    }

    /** Returns null when a local profile exists (no fetch needed). */
    private suspend fun fetchIfNoLocal(uid: String): RemoteFetch? {
        if (profiles.getLocal(uid) != null) return null
        val fetch = profiles.fetchRemote(uid)
        val remote = (fetch as? RemoteFetch.Found)?.remote
        if (remote is RemoteProfile.Complete) {
            // Safe to overwrite: only reached when this uid has no local profile.
            // Apply language first so Ready (emitted once the row is stored) never precedes it.
            localeManager.apply(AppLanguage.fromTag(remote.profile.language))
            profiles.clearLocal()
            reminders.clear()
            profiles.storeFromRemote(remote.profile)
        }
        return fetch
    }
}
