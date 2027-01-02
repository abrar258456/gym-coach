package com.company.gymme.di

import com.company.gymme.reminder.AndroidReminderNotifier
import com.company.gymme.reminder.PrefsReminderStore
import com.company.gymme.reminder.ReminderNotifier
import com.company.gymme.reminder.ReminderQueue
import com.company.gymme.reminder.ReminderStore
import com.company.gymme.reminder.WorkReminderQueue
import com.company.gymme.ui.theme.AccentStore
import com.company.gymme.ui.theme.PrefsAccentStore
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

    @Binds @Singleton
    abstract fun bindAccentStore(impl: PrefsAccentStore): AccentStore

    @Binds @Singleton
    abstract fun bindReminderStore(impl: PrefsReminderStore): ReminderStore

    @Binds @Singleton
    abstract fun bindReminderQueue(impl: WorkReminderQueue): ReminderQueue

    @Binds @Singleton
    abstract fun bindReminderNotifier(impl: AndroidReminderNotifier): ReminderNotifier
}
