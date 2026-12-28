package com.company.gymme.ui.theme

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ThemeModeStoreTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After fun resetNightMode() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @Test fun freshInstallIsDark() {
        assertThat(PrefsThemeModeStore(context).get()).isEqualTo(ThemeMode.DARK)
    }

    @Test fun setPersistsAcrossInstances() {
        PrefsThemeModeStore(context).set(ThemeMode.LIGHT)
        assertThat(PrefsThemeModeStore(context).get()).isEqualTo(ThemeMode.LIGHT)
    }

    @Test fun setAppliesNightMode() {
        PrefsThemeModeStore(context).set(ThemeMode.LIGHT)
        assertThat(AppCompatDelegate.getDefaultNightMode()).isEqualTo(AppCompatDelegate.MODE_NIGHT_NO)
    }

    @Test fun unknownStoredValueIsDark() {
        context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE).edit().putString("theme_mode", "PURPLE").commit()
        assertThat(PrefsThemeModeStore(context).get()).isEqualTo(ThemeMode.DARK)
    }

    @Test fun mapsToNightModes() {
        assertThat(ThemeMode.SYSTEM.toNightMode()).isEqualTo(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        assertThat(ThemeMode.LIGHT.toNightMode()).isEqualTo(AppCompatDelegate.MODE_NIGHT_NO)
        assertThat(ThemeMode.DARK.toNightMode()).isEqualTo(AppCompatDelegate.MODE_NIGHT_YES)
    }
}
