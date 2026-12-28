package com.company.gymme.di

import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.FirestoreProfileRemoteDataSource
import com.company.gymme.data.profile.ProfileRemoteDataSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ProfileModule {
    @Binds @Singleton
    abstract fun bindRemote(impl: FirestoreProfileRemoteDataSource): ProfileRemoteDataSource

    companion object {
        @Provides
        fun provideClock(): Clock = Clock { System.currentTimeMillis() }
    }
}
