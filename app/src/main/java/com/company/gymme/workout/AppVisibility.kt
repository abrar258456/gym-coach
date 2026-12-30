package com.company.gymme.workout

import javax.inject.Inject
import javax.inject.Singleton

/** Whether the app is on screen; the activity keeps it up to date. */
@Singleton
class AppVisibility @Inject constructor() {
    @Volatile var visible: Boolean = false
}
