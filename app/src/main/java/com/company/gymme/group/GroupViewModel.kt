package com.company.gymme.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.group.GroupRepository
import com.company.gymme.data.group.GroupResult
import com.company.gymme.data.group.GroupSnapshot
import com.company.gymme.data.profile.Clock
import com.company.gymme.group.model.Challenge
import com.company.gymme.group.model.ChallengeProgress
import com.company.gymme.group.model.CheerKind
import com.company.gymme.group.model.GroupEvent
import com.company.gymme.group.model.GroupStats
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** One member; [name] is null while their card is missing. */
data class MemberRow(
    val uid: String,
    val name: String?,
    val me: Boolean,
    val weekDone: Int,
    val weekPlanned: Int,
    val monthWorkouts: Int,
    val streakWeeks: Int,
)

/** The group as shown. [exerciseNames] are in the app language. */
data class GroupView(
    val name: String,
    val members: List<MemberRow>,
    val iAmLeader: Boolean,
    val full: Boolean,
    val code: String?,
    val codeExpiresAt: Long?,
    val challenge: Challenge,
    val progress: ChallengeProgress,
    val activity: List<GroupEvent>,
    val exerciseNames: Map<String, String>,
) {
    fun nameOf(uid: String): String? = members.firstOrNull { it.uid == uid }?.name
    fun isMe(uid: String): Boolean = members.any { it.me && it.uid == uid }
}

data class GroupUiState(
    val loading: Boolean = true,
    /** Null when I am in no group. */
    val group: GroupView? = null,
    /** An action is running: the buttons wait. */
    val busy: Boolean = false,
    /** The last action's problem, until shown. */
    val problem: GroupResult? = null,
)

private data class ActionState(val busy: Boolean = false, val problem: GroupResult? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val groups: GroupRepository,
    exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
) : ViewModel() {
    private val language = MutableStateFlow(currentLanguage())
    private val action = MutableStateFlow(ActionState())

    val uiState: StateFlow<GroupUiState> = auth.currentUid.flatMapLatest { uid ->
        if (uid == null) {
            flowOf(GroupUiState(loading = false))
        } else {
            combine(groups.observe(uid), exercises.observeAll(), language, action) { snapshot, library, lang, act ->
                val names = library.associate { it.id to it.name.forLanguage(lang) }
                GroupUiState(false, snapshot?.toView(uid, names, clock.now()), act.busy, act.problem)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupUiState())

    /** Runs while the screen is visible: one full read, then live updates. */
    suspend fun follow() {
        val uid = auth.currentUid.value ?: return
        groups.refresh(uid)
        groups.follow(uid)
    }

    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    fun create(name: String) = run { groups.create(it, name) }
    fun join(code: String) = run { groups.join(it, code) }
    fun renewCode() = run { groups.renewCode(it) }
    fun leave() = run { groups.leave(it) }
    fun remove(memberUid: String) = run { groups.remove(it, memberUid) }
    fun setChallenge(challenge: Challenge) = run { groups.setChallenge(it, challenge) }
    fun cheer(toUid: String, kind: CheerKind) = run { groups.cheer(it, toUid, kind) }

    fun onProblemShown() = action.update { it.copy(problem = null) }

    private fun run(block: suspend (String) -> GroupResult) {
        val uid = auth.currentUid.value ?: return
        if (action.value.busy) return
        action.value = ActionState(busy = true)
        viewModelScope.launch {
            var result: GroupResult? = null
            try {
                result = block(uid)
            } finally {
                action.value = ActionState(problem = result?.takeIf { it != GroupResult.DONE })
            }
        }
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)
}

private fun dateAt(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun GroupSnapshot.toView(uid: String, exerciseNames: Map<String, String>, now: Long): GroupView {
    val today = dateAt(now)
    val week = GroupStats.weekOf(today)
    val month = YearMonth.from(today).toString()
    val code = group.liveCode(now)
    return GroupView(
        name = group.name,
        members = group.members.map { id ->
            val card = cards[id]
            MemberRow(
                id, card?.name?.takeIf { it.isNotBlank() }, id == uid, card?.doneIn(week) ?: 0, card?.weekPlanned ?: 1,
                card?.workoutsIn(month) ?: 0, card?.streakWeeks ?: 0,
            )
        },
        iAmLeader = group.leader == uid,
        full = group.full,
        code = code,
        codeExpiresAt = group.inviteExpiresAt.takeIf { code != null },
        challenge = group.challenge,
        progress = GroupStats.progress(group.challenge, cards.values, group.members.size, today),
        activity = activity,
        exerciseNames = exerciseNames,
    )
}

/** The group in one line, for Home and Profile: [trained] of [members] people trained this week. */
data class GroupGlance(val name: String, val trained: Int, val members: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupGlanceViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val groups: GroupRepository,
    clock: Clock,
) : ViewModel() {
    /** Each time Home is shown again. */
    fun onShown() {
        val uid = auth.currentUid.value ?: return
        viewModelScope.launch { groups.refreshIfOld(uid) }
    }

    /** Null when I am in no group. */
    val glance: StateFlow<GroupGlance?> = auth.currentUid.flatMapLatest { uid ->
        if (uid == null) {
            flowOf(null)
        } else {
            groups.observe(uid).map { snapshot ->
                snapshot?.let { s ->
                    val week = GroupStats.weekOf(dateAt(clock.now()))
                    GroupGlance(s.group.name, s.cards.values.count { it.doneIn(week) > 0 }, s.group.members.size)
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
