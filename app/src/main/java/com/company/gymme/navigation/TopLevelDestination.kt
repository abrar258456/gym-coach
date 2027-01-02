package com.company.gymme.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector
import com.company.gymme.R
import com.company.gymme.gym.EquipmentNext
import com.company.gymme.profile.ProfileSection
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Place
import com.company.gymme.progress.model.GroupPeriod
import com.company.gymme.ui.kit.GymIcons
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route {
    @Serializable data object Today : Route
    @Serializable data object Programme : Route
    @Serializable data object Progress : Route
    @Serializable data object Profile : Route
    @Serializable data object Library : Route
    @Serializable data class ExerciseDetail(val id: String) : Route
    @Serializable data class ProfileEdit(val section: ProfileSection) : Route
    @Serializable data class Workout(val sessionId: String) : Route
    @Serializable data class WorkoutPick(val sessionId: String) : Route
    @Serializable data class WorkoutExercise(val sessionId: String, val slot: Int) : Route
    @Serializable data class GymEquipment(val next: EquipmentNext, val place: Place = Place.GYM) : Route
    @Serializable data object PlanReview : Route
    @Serializable data object MyMachines : Route
    @Serializable data class AddMachine(val machineId: String? = null) : Route
    @Serializable data class MachineDetail(val id: String) : Route
    @Serializable data class LiftDetail(val exerciseId: String) : Route
    @Serializable data object History : Route
    @Serializable data class SessionDetail(val sessionId: String) : Route
    @Serializable data object AddPastSession : Route
    @Serializable data object Reminders : Route
    @Serializable data object Group : Route
    @Serializable data object Badges : Route

    /** [month] as "2026-12"; empty for the current one. */
    @Serializable data class MonthRecap(val month: String = "") : Route
    @Serializable data class MuscleGroups(val period: GroupPeriod = GroupPeriod.DAYS_30) : Route
    @Serializable data class MuscleGroup(val area: FocusArea, val period: GroupPeriod) : Route
}

enum class TopLevelDestination(
    val route: Route,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(Route.Today, R.string.nav_home, Icons.Filled.Home),
    PROGRAMME(Route.Programme, R.string.nav_programme, Icons.Filled.DateRange),
    PROGRESS(Route.Progress, R.string.nav_progress, GymIcons.Chart),
    PROFILE(Route.Profile, R.string.nav_profile, Icons.Filled.Person),
}
