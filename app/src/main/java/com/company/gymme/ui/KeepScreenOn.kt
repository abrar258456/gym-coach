package com.company.gymme.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Keeps the display on while this composable is in the composition.
 *
 * It sets and resets a flag on the shared view, so it must have a single caller (MainTabs, for all workout
 * screens): with two users, the outgoing screen's dispose during a transition would switch the flag off.
 */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}
