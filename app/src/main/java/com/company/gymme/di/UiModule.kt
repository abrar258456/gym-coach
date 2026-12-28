package com.company.gymme.di

import com.company.gymme.ui.theme.PrefsThemeModeStore
import com.company.gymme.ui.theme.ThemeModeStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class UiModule {
    @Binds @Singleton
    abstract fun bindThemeModeStore(impl: PrefsThemeModeStore): ThemeModeStore
}
