package com.company.gymme.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.company.gymme.data.body.BodyMetricDao
import com.company.gymme.data.body.BodyMetricEntity
import com.company.gymme.data.exercise.ExerciseDao
import com.company.gymme.data.exercise.ExerciseEntity
import com.company.gymme.data.exercise.LibraryMetaEntity
import com.company.gymme.data.gym.GymMachineDao
import com.company.gymme.data.gym.GymMachineEntity
import com.company.gymme.data.plan.PlanDao
import com.company.gymme.data.plan.PlanEntity
import com.company.gymme.data.workout.SessionDeleteEntity
import com.company.gymme.data.workout.SessionExerciseEntity
import com.company.gymme.data.workout.WorkoutDao
import com.company.gymme.data.workout.WorkoutSessionEntity
import com.company.gymme.data.workout.WorkoutSetEntity

@Database(
    entities = [
        ProfileEntity::class, OnboardingDraftEntity::class, ExerciseEntity::class, LibraryMetaEntity::class,
        WorkoutSessionEntity::class, SessionExerciseEntity::class, WorkoutSetEntity::class, PlanEntity::class,
        GymMachineEntity::class, BodyMetricEntity::class, SessionDeleteEntity::class,
    ],
    version = 12,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class GymDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun onboardingDraftDao(): OnboardingDraftDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun planDao(): PlanDao
    abstract fun gymMachineDao(): GymMachineDao
    abstract fun bodyMetricDao(): BodyMetricDao
}
