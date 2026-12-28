package com.company.gymme.data.body

import java.time.LocalDate

/** One day's body measurements; at least one of [weightKg] and [waistCm] is set. */
data class BodyMetric(val date: LocalDate, val weightKg: Double?, val waistCm: Int?)

enum class SaveResult { SAVED, INVALID }
