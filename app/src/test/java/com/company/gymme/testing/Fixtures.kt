package com.company.gymme.testing

import com.company.gymme.data.profile.ProfileRemoteDataSource
import com.company.gymme.data.workout.toEntities
import com.company.gymme.data.profile.RemoteFetch
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import java.time.DayOfWeek

class FakeProfileRemote : ProfileRemoteDataSource {
    var fetchResult: RemoteFetch = RemoteFetch.NotFound
    var fetchError: Exception? = null
    var uploadError: Exception? = null
    var onUpload: suspend (Profile) -> Unit = {}
    val uploaded = mutableListOf<Profile>()

    override suspend fun fetch(uid: String): RemoteFetch {
        fetchError?.let { throw it }
        return fetchResult
    }

    override suspend fun upload(profile: Profile) {
        uploadError?.let { throw it }
        onUpload(profile)
        uploaded += profile
    }
}

fun sampleProfile(uid: String = "u1", updatedAt: Long = 1) = Profile(
    uid = uid, name = "A", sex = Sex.FEMALE, age = 28, heightCm = 165, weightKg = 60.5, waistCm = 70,
    goals = setOf(Goal.TONE), focusAreas = setOf(FocusArea.GLUTES, FocusArea.BACK),
    injuries = emptySet(), level = Level.BEGINNER,
    trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
    language = "en", updatedAt = updatedAt,
)

class FakeAuthRepository(
    var result: com.company.gymme.auth.AuthResult = com.company.gymme.auth.AuthResult.Success,
) : com.company.gymme.auth.AuthRepository {
    val calls = mutableListOf<String>()
    override val currentUid = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    override suspend fun signUp(email: String, password: String): com.company.gymme.auth.AuthResult {
        calls += "signUp:$email"; return result
    }
    override suspend fun signIn(email: String, password: String): com.company.gymme.auth.AuthResult {
        calls += "signIn:$email"; return result
    }
    override suspend fun sendPasswordReset(email: String): com.company.gymme.auth.AuthResult {
        calls += "reset:$email"; return result
    }
    override fun signOut() { currentUid.value = null }
}

class FakeLocaleManager(var current: com.company.gymme.locale.AppLanguage = com.company.gymme.locale.AppLanguage.SYSTEM) :
    com.company.gymme.locale.AppLocaleManager {
    val applied = mutableListOf<com.company.gymme.locale.AppLanguage>()
    override fun current() = current
    override fun apply(language: com.company.gymme.locale.AppLanguage) { applied += language; current = language }
}

class FakeSessionRemote : com.company.gymme.data.workout.SessionRemoteDataSource {
    var fetchResult: List<com.company.gymme.workout.model.WorkoutSession> = emptyList()
    var fetchError: Exception? = null
    var uploadError: Exception? = null
    var onUpload: suspend (com.company.gymme.workout.model.WorkoutSession) -> Unit = {}
    val uploaded = mutableListOf<com.company.gymme.workout.model.WorkoutSession>()
    var fetchCalls = 0
    val deleted = mutableListOf<String>()
    var deleteError: Exception? = null
    var onDelete: suspend (String) -> Unit = {}

    override suspend fun upload(session: com.company.gymme.workout.model.WorkoutSession) {
        uploadError?.let { throw it }
        onUpload(session)
        uploaded += session
    }

    override suspend fun delete(uid: String, id: String) {
        deleteError?.let { throw it }
        onDelete(id)
        deleted += id
    }

    override suspend fun fetchAll(uid: String): List<com.company.gymme.workout.model.WorkoutSession> {
        fetchCalls++
        fetchError?.let { throw it }
        return fetchResult
    }
}

/** A finished one-exercise session; set ids follow the scheme SessionFirestoreMapper.fromMap derives. */
fun sampleSession(
    id: String = "s1",
    uid: String = "u1",
    finishedAt: Long? = 2_000,
    updatedAt: Long = finishedAt ?: 1_000,
) = com.company.gymme.workout.model.WorkoutSession(
    id = id, uid = uid, planDayId = "day1", startedAt = 1_000, finishedAt = finishedAt, updatedAt = updatedAt,
    exercises = listOf(com.company.gymme.workout.model.SessionExercise(0, 0, "bench", false)),
    sets = listOf(
        com.company.gymme.workout.model.LoggedSet(
            "${id}_0_1", id, "bench", 0, 1, 20.0, 10, null, com.company.gymme.workout.model.Effort.GOOD, 1_500,
        ),
    ),
)

class FakeUidAuth(uid: String?) : com.company.gymme.auth.AuthRepository {
    override val currentUid: kotlinx.coroutines.flow.StateFlow<String?> = kotlinx.coroutines.flow.MutableStateFlow(uid)
    override suspend fun signUp(email: String, password: String): com.company.gymme.auth.AuthResult = com.company.gymme.auth.AuthResult.Success
    override suspend fun signIn(email: String, password: String): com.company.gymme.auth.AuthResult = com.company.gymme.auth.AuthResult.Success
    override suspend fun sendPasswordReset(email: String): com.company.gymme.auth.AuthResult = com.company.gymme.auth.AuthResult.Success
    override fun signOut() = Unit
}

suspend fun com.company.gymme.data.local.GymDatabase.seed(
    s: com.company.gymme.workout.model.WorkoutSession,
    state: com.company.gymme.data.local.SyncState = com.company.gymme.data.local.SyncState.PENDING,
) {
    val (session, exercises, sets) = s.toEntities(state)
    workoutDao().insertSession(session)
    workoutDao().upsertExercises(exercises)
    sets.forEach { workoutDao().insertSet(it) }
}

class FakePlanRemote : com.company.gymme.data.plan.PlanRemoteDataSource {
    var fetchResult: List<com.company.gymme.plan.model.Plan> = emptyList()
    var fetchError: Exception? = null
    var uploadError: Exception? = null
    var onUpload: suspend (com.company.gymme.plan.model.Plan) -> Unit = {}
    val uploaded = mutableListOf<com.company.gymme.plan.model.Plan>()
    var fetchCalls = 0
    var onFetch: () -> Unit = {}

    override suspend fun upload(plan: com.company.gymme.plan.model.Plan) {
        uploadError?.let { throw it }
        onUpload(plan)
        uploaded += plan
    }

    override suspend fun fetchAll(uid: String): List<com.company.gymme.plan.model.Plan> {
        fetchCalls++
        onFetch()
        fetchError?.let { throw it }
        return fetchResult
    }
}

/** A two-day plan with fixed content; the end date is the start date + 27 days. */
fun samplePlan(
    id: String = "p1",
    uid: String = "u1",
    status: com.company.gymme.plan.model.PlanStatus = com.company.gymme.plan.model.PlanStatus.ACTIVE,
    blockNumber: Int = 1,
    startDate: java.time.LocalDate? = java.time.LocalDate.of(2026, 10, 26),
    updatedAt: Long = 5_000,
) = com.company.gymme.plan.model.Plan(
    id = id, uid = uid, blockNumber = blockNumber, startDate = startDate, endDate = startDate?.plusDays(27),
    status = status, source = com.company.gymme.plan.model.PlanSource.TEMPLATE,
    archetype = com.company.gymme.plan.model.Archetype.GLUTES_BACK, inputsSignature = "sig",
    days = listOf(
        com.company.gymme.plan.model.PlanDay(
            "Full body A", listOf("bike_5min", "glute_bridge"),
            listOf(com.company.gymme.plan.model.PlanExercise("clamshell", 3, "15/side", 45)),
        ),
        com.company.gymme.plan.model.PlanDay(
            "Full body B", listOf("bike_5min"),
            listOf(com.company.gymme.plan.model.PlanExercise("glute_bridge", 3, "8-12", 90)),
        ),
    ),
    coachNote = null, coachNoteKey = "GLUTES_BACK", createdAt = 1_000, updatedAt = updatedAt,
)


class FakeGymMachineRemote : com.company.gymme.data.gym.GymMachineRemoteDataSource {
    var fetchResult: List<com.company.gymme.gym.model.GymMachine> = emptyList()
    var fetchError: Exception? = null
    var uploadError: Exception? = null
    var photoError: Exception? = null
    var deleteError: Exception? = null
    var onUpload: suspend (com.company.gymme.gym.model.GymMachine) -> Unit = {}
    val uploaded = mutableListOf<com.company.gymme.gym.model.GymMachine>()
    val photoUploads = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var fetchCalls = 0

    override suspend fun uploadPhoto(uid: String, machineId: String, file: java.io.File, fileName: String): String {
        photoError?.let { throw it }
        photoUploads += "$machineId/$fileName"
        return "https://photos/$uid/$machineId/$fileName"
    }

    override suspend fun upload(m: com.company.gymme.gym.model.GymMachine) {
        uploadError?.let { throw it }
        onUpload(m)
        uploaded += m
    }

    override suspend fun delete(uid: String, machineId: String) {
        deleteError?.let { throw it }
        deleted += machineId
    }

    override suspend fun fetchAll(uid: String): List<com.company.gymme.gym.model.GymMachine> {
        fetchCalls++
        fetchError?.let { throw it }
        return fetchResult
    }
}

fun sampleMachine(
    id: String = "m1",
    uid: String = "u1",
    localPhotoPath: String? = null,
    localStickerPath: String? = null,
    photoUrl: String? = null,
    updatedAt: Long = 1_000,
) = com.company.gymme.gym.model.GymMachine(
    id = id, uid = uid, name = "Chest press", exerciseIds = listOf("chest_press", "incline_press"),
    source = com.company.gymme.gym.model.MachineSource.AI, confidence = 0.9,
    localPhotoPath = localPhotoPath, localStickerPath = localStickerPath,
    photoUrl = photoUrl, stickerPhotoUrl = null, createdAt = 500, updatedAt = updatedAt,
)

/** Returns [result] and records every call. */
class FakeAiPlanGenerator(
    var result: com.company.gymme.plan.ai.AiPlanResult = com.company.gymme.plan.ai.AiPlanResult.Fallback,
) : com.company.gymme.plan.ai.AiPlanGenerator {
    val calls = mutableListOf<Pair<String, com.company.gymme.plan.ai.AiPlanInputs>>()

    override suspend fun generate(language: String, inputs: com.company.gymme.plan.ai.AiPlanInputs): com.company.gymme.plan.ai.AiPlanResult {
        calls += language to inputs
        return result
    }
}

class FakeThemeModeStore(initial: com.company.gymme.ui.theme.ThemeMode = com.company.gymme.ui.theme.ThemeMode.DARK) :
    com.company.gymme.ui.theme.ThemeModeStore {
    val sets = mutableListOf<com.company.gymme.ui.theme.ThemeMode>()
    override val mode = kotlinx.coroutines.flow.MutableStateFlow(initial)
    override fun set(mode: com.company.gymme.ui.theme.ThemeMode) {
        sets += mode
        this.mode.value = mode
    }
}

class FakeAccentStore(initial: com.company.gymme.ui.theme.Accent = com.company.gymme.ui.theme.Accent.LIME) :
    com.company.gymme.ui.theme.AccentStore {
    override val accent = kotlinx.coroutines.flow.MutableStateFlow(initial)
    override fun set(accent: com.company.gymme.ui.theme.Accent) {
        this.accent.value = accent
    }
}
