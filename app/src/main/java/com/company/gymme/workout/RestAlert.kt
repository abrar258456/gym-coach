package com.company.gymme.workout

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Tells the user the rest is over. */
fun interface RestAlert {
    fun restOver()
}

class VibratorRestAlert @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : RestAlert {
    /** An alarm vibration: Android ignores the ordinary ones of an app in the background (locked screen). */
    override fun restOver() {
        context.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
            VibrationEffect.createWaveform(PULSES_MS, -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private companion object {
        /** Wait, vibrate, pause, vibrate. */
        val PULSES_MS = longArrayOf(0, 400, 200, 400)
    }
}
