package com.company.gymme.di

import android.content.Context
import androidx.room.Room
import com.company.gymme.data.body.BodyMetricDao
import com.company.gymme.data.exercise.ExerciseDao
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.MIGRATION_10_11
import com.company.gymme.data.local.MIGRATION_11_12
import com.company.gymme.data.local.MIGRATION_12_13
import com.company.gymme.data.local.MIGRATION_2_3
import com.company.gymme.data.local.MIGRATION_3_4
import com.company.gymme.data.group.GroupDao
import com.company.gymme.data.gym.GymMachineDao
import com.company.gymme.data.local.MIGRATION_4_5
import com.company.gymme.data.local.MIGRATION_5_6
import com.company.gymme.data.local.MIGRATION_6_7
import com.company.gymme.data.local.MIGRATION_7_8
import com.company.gymme.data.local.MIGRATION_8_9
import com.company.gymme.data.local.MIGRATION_9_10
import com.company.gymme.data.local.OnboardingDraftDao
import com.company.gymme.data.local.ProfileDao
import com.company.gymme.data.plan.PlanDao
import com.company.gymme.data.workout.WorkoutDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): GymDatabase =
        Room.databaseBuilder(context, GymDatabase::class.java, "gym.db")
            .addMigrations(
                MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideProfileDao(db: GymDatabase): ProfileDao = db.profileDao()

    @Provides
    fun provideOnboardingDraftDao(db: GymDatabase): OnboardingDraftDao = db.onboardingDraftDao()

    @Provides
    fun provideExerciseDao(db: GymDatabase): ExerciseDao = db.exerciseDao()

    @Provides
    fun provideWorkoutDao(db: GymDatabase): WorkoutDao = db.workoutDao()

    @Provides
    fun providePlanDao(db: GymDatabase): PlanDao = db.planDao()

    @Provides
    fun provideGymMachineDao(db: GymDatabase): GymMachineDao = db.gymMachineDao()

    @Provides
    fun provideBodyMetricDao(db: GymDatabase): BodyMetricDao = db.bodyMetricDao()

    @Provides
    fun provideGroupDao(db: GymDatabase): GroupDao = db.groupDao()
}
