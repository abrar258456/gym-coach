package com.company.gymme.data.exercise

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.company.gymme.exercise.model.Equipment

/** One library exercise; [json] is the serialized Exercise. */
@Entity("exercise")
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val equipment: Equipment,
    val json: String,
)
