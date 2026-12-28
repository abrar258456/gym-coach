package com.company.gymme.di

import com.company.gymme.locale.AppCompatLocaleManager
import com.company.gymme.locale.AppLocaleManager
import android.content.res.Resources
import com.company.gymme.locale.SystemLanguageProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LocaleModule {
    @Binds @Singleton
    abstract fun bindLocaleManager(impl: AppCompatLocaleManager): AppLocaleManager

    companion object {
        @Provides
        fun provideSystemLanguage(): SystemLanguageProvider =
            SystemLanguageProvider { Resources.getSystem().configuration.locales[0].language }
    }
}
