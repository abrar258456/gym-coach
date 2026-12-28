package com.company.gymme.profile.model

import java.util.Locale

/** Weight with one decimal and a Latin-digit point, whatever the app language. */
fun formatWeightKg(kg: Double): String = String.format(Locale.ROOT, "%.1f", kg)
