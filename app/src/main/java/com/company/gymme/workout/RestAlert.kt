package com.company.gymme.workout

import android.content.Context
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
    override fun restOver() {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
            .vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
