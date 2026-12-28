package com.company.gymme.data.exercise

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson

fun Exercise.toEntity() = ExerciseEntity(id = id, equipment = equipment, json = ExerciseLibraryJson.encode(this))

fun ExerciseEntity.toDomain(): Exercise = ExerciseLibraryJson.decodeExercise(json)
