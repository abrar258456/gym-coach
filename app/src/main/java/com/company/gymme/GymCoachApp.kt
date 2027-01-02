package com.company.gymme

import android.app.Application
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.reminder.Reminders
import com.company.gymme.ui.theme.ThemeModeStore
import com.company.gymme.ui.theme.toNightMode
import com.company.gymme.widget.TodayWidget
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class GymCoachApp : Application(), Configuration.Provider {
    @Inject lateinit var themeModeStore: ThemeModeStore
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncScheduler: Lazy<SyncScheduler>
    @Inject lateinit var reminders: Lazy<Reminders>
    @Inject lateinit var todayWidget: Lazy<TodayWidget>
    @Inject lateinit var exerciseRepository: Lazy<ExerciseRepository>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        AppCompatDelegate.setDefaultNightMode(themeModeStore.get().toNightMode())
        syncScheduler.get().schedulePeriodic()
        reminders.get().ensurePlanned()
        todayWidget.get().follow(appScope)
        appScope.launch {
            try {
                exerciseRepository.get().ensureLoaded()
            } catch (e: Exception) {
                Log.w("GymCoachApp", "Exercise library load failed: " + e.javaClass.simpleName)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Another language: the widget's texts are already drawn, unlike a screen's.
        appScope.launch { todayWidget.get().refresh() }
    }
}
