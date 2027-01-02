package com.company.gymme.ui.theme

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AccentStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun limeUntilAnotherIsChosenAndKept() {
        val store = PrefsAccentStore(context)
        assertThat(store.accent.value).isEqualTo(Accent.LIME)
        store.set(Accent.VIOLET)
        assertThat(store.accent.value).isEqualTo(Accent.VIOLET)
        assertThat(PrefsAccentStore(context).accent.value).isEqualTo(Accent.VIOLET)
    }

    @Test fun anUnknownNameFallsBackToLime() {
        context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE).edit().putString("accent", "GONE").commit()
        assertThat(PrefsAccentStore(context).accent.value).isEqualTo(Accent.LIME)
    }
}
