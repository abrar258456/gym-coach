package com.company.gymme.exercise

import androidx.annotation.StringRes
import com.company.gymme.R
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Muscle

@StringRes
fun Equipment.labelRes(): Int = when (this) {
    Equipment.MACHINE -> R.string.equipment_machine
    Equipment.CABLE -> R.string.equipment_cable
    Equipment.DUMBBELL -> R.string.equipment_dumbbell
    Equipment.MAT -> R.string.equipment_mat
    Equipment.BODYWEIGHT -> R.string.equipment_bodyweight
}

@StringRes
fun Muscle.labelRes(): Int = when (this) {
    Muscle.CHEST -> R.string.muscle_chest
    Muscle.SHOULDERS -> R.string.muscle_shoulders
    Muscle.UPPER_BACK -> R.string.muscle_upper_back
    Muscle.LATS -> R.string.muscle_lats
    Muscle.LOWER_BACK -> R.string.muscle_lower_back
    Muscle.GLUTES -> R.string.muscle_glutes
    Muscle.HIP_ABDUCTORS -> R.string.muscle_hip_abductors
    Muscle.HIP_ADDUCTORS -> R.string.muscle_hip_adductors
    Muscle.QUADS -> R.string.muscle_quads
    Muscle.HAMSTRINGS -> R.string.muscle_hamstrings
    Muscle.CALVES -> R.string.muscle_calves
    Muscle.BICEPS -> R.string.muscle_biceps
    Muscle.TRICEPS -> R.string.muscle_triceps
    Muscle.CORE -> R.string.muscle_core
}
