package com.company.gymme.profile.model

import androidx.annotation.StringRes
import com.company.gymme.R
import java.time.DayOfWeek

@StringRes
fun Sex.labelRes(): Int = when (this) {
    Sex.MALE -> R.string.sex_male
    Sex.FEMALE -> R.string.sex_female
}

@StringRes
fun Goal.labelRes(): Int = when (this) {
    Goal.BUILD_MUSCLE -> R.string.goal_build_muscle
    Goal.LOSE_FAT -> R.string.goal_lose_fat
    Goal.TONE -> R.string.goal_tone
    Goal.GET_STRONGER -> R.string.goal_get_stronger
}

@StringRes
fun Place.labelRes(): Int = when (this) {
    Place.GYM -> R.string.place_gym
    Place.HOME -> R.string.place_home
}

@StringRes
fun FocusArea.labelRes(): Int = when (this) {
    FocusArea.CHEST -> R.string.focus_chest
    FocusArea.SHOULDERS -> R.string.focus_shoulders
    FocusArea.BACK -> R.string.focus_back
    FocusArea.GLUTES -> R.string.focus_glutes
    FocusArea.LEGS -> R.string.focus_legs
    FocusArea.ARMS -> R.string.focus_arms
    FocusArea.CORE -> R.string.focus_core
}

@StringRes
fun Injury.labelRes(): Int = when (this) {
    Injury.LOWER_BACK_PAIN -> R.string.injury_lower_back
    Injury.KNEE_PAIN -> R.string.injury_knee
    Injury.SHOULDER_PAIN -> R.string.injury_shoulder
    Injury.WRIST_PAIN -> R.string.injury_wrist
    Injury.NECK_PAIN -> R.string.injury_neck
}

@StringRes
fun DayOfWeek.shortLabelRes(): Int = when (this) {
    DayOfWeek.MONDAY -> R.string.day_mon
    DayOfWeek.TUESDAY -> R.string.day_tue
    DayOfWeek.WEDNESDAY -> R.string.day_wed
    DayOfWeek.THURSDAY -> R.string.day_thu
    DayOfWeek.FRIDAY -> R.string.day_fri
    DayOfWeek.SATURDAY -> R.string.day_sat
    DayOfWeek.SUNDAY -> R.string.day_sun
}

@StringRes
fun DayOfWeek.fullLabelRes(): Int = when (this) {
    DayOfWeek.MONDAY -> R.string.day_mon_full
    DayOfWeek.TUESDAY -> R.string.day_tue_full
    DayOfWeek.WEDNESDAY -> R.string.day_wed_full
    DayOfWeek.THURSDAY -> R.string.day_thu_full
    DayOfWeek.FRIDAY -> R.string.day_fri_full
    DayOfWeek.SATURDAY -> R.string.day_sat_full
    DayOfWeek.SUNDAY -> R.string.day_sun_full
}
