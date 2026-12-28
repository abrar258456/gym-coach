package com.company.gymme.profile

import androidx.lifecycle.ViewModel
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import javax.inject.Inject

/** Holds the in-progress edit of one section so it survives rotation; saving goes through [ProfileViewModel]. */
@HiltViewModel
class ProfileEditViewModel @Inject constructor() : ViewModel() {
    private val _form = MutableStateFlow<ProfileEditForm?>(null)
    val form: StateFlow<ProfileEditForm?> = _form

    /** Only the first call has an effect. */
    fun start(profile: Profile, section: ProfileSection) {
        _form.update { it ?: ProfileEditForm.from(profile, section) }
    }

    fun onName(v: String) = edit { it.withName(v) }
    fun onAge(v: String) = edit { it.withAge(v) }
    fun onHeight(v: String) = edit { it.withHeight(v) }
    fun onWeight(v: String) = edit { it.withWeight(v) }
    fun onWaist(v: String) = edit { it.withWaist(v) }
    fun onSex(s: Sex) = edit { it.withSex(s) }
    fun toggleGoal(g: Goal) = edit { it.toggleGoal(g) }
    fun toggleFocus(f: FocusArea) = edit { it.toggleFocus(f) }
    fun toggleInjury(i: Injury) = edit { it.toggleInjury(i) }
    fun clearInjuries() = edit { it.clearInjuries() }
    fun toggleDay(d: DayOfWeek) = edit { it.toggleDay(d) }

    fun onSessionMinutes(minutes: Int) = edit { it.withSessionMinutes(minutes) }

    private fun edit(change: (ProfileEditForm) -> ProfileEditForm) {
        _form.update { it?.let(change) }
    }
}
