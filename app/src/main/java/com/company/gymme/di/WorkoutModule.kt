package com.company.gymme.di

import com.company.gymme.data.workout.FirestoreSessionRemoteDataSource
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.SessionRemoteDataSource
import com.company.gymme.workout.AndroidRestPermission
import com.company.gymme.workout.AndroidRestShade
import com.company.gymme.workout.RestAlert
import com.company.gymme.workout.RestPermission
import com.company.gymme.workout.RestShade
import com.company.gymme.workout.VibratorRestAlert
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class WorkoutModule {
    @Binds @Singleton
    abstract fun bindSessionRemote(impl: FirestoreSessionRemoteDataSource): SessionRemoteDataSource

    @Binds
    abstract fun bindRestAlert(impl: VibratorRestAlert): RestAlert

    @Binds
    abstract fun bindRestShade(impl: AndroidRestShade): RestShade

    @Binds
    abstract fun bindRestPermission(impl: AndroidRestPermission): RestPermission

    companion object {
        @Provides
        fun provideIdGenerator(): IdGenerator = IdGenerator { UUID.randomUUID().toString() }
    }
}
