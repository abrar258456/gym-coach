package com.company.gymme.progress

import com.company.gymme.progress.model.LiftPoint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Sessions on one day would stack on one x, so each day keeps its highest value. Days in input order. */
internal fun maxPerDay(points: List<LiftPoint>, zone: ZoneId): List<Pair<LocalDate, Double>> =
    points.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() to it.value }
        .groupBy({ it.first }, { it.second })
        .map { (day, values) -> day to values.max() }
