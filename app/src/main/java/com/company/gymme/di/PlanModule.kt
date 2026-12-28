package com.company.gymme.di

import com.company.gymme.data.plan.FirestorePlanRemoteDataSource
import com.company.gymme.data.plan.PlanRemoteDataSource
import com.company.gymme.plan.ai.AiPlanGenerator
import com.company.gymme.plan.ai.FirebaseAiPlanGenerator
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlanModule {
    @Binds @Singleton
    abstract fun bindPlanRemote(impl: FirestorePlanRemoteDataSource): PlanRemoteDataSource

    @Binds @Singleton
    abstract fun bindAiPlanGenerator(impl: FirebaseAiPlanGenerator): AiPlanGenerator
}
