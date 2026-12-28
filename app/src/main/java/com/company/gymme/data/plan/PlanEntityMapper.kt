package com.company.gymme.data.plan

import com.company.gymme.data.local.SyncState
import com.company.gymme.plan.model.Archetype
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.PlanStatus
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate

private val daysSerializer = ListSerializer(PlanDay.serializer())

fun Plan.toEntity(syncState: SyncState) = PlanEntity(
    id = id,
    uid = uid,
    blockNumber = blockNumber,
    startDate = startDate?.toEpochDay(),
    endDate = endDate?.toEpochDay(),
    status = status.name,
    source = source.name,
    archetype = archetype.name,
    inputsSignature = inputsSignature,
    daysJson = Json.encodeToString(daysSerializer, days),
    coachNote = coachNote,
    coachNoteKey = coachNoteKey,
    createdAt = createdAt,
    updatedAt = updatedAt,
    syncState = syncState,
    stage = stage,
)

fun PlanEntity.toDomain() = Plan(
    id = id,
    uid = uid,
    blockNumber = blockNumber,
    startDate = startDate?.let(LocalDate::ofEpochDay),
    endDate = endDate?.let(LocalDate::ofEpochDay),
    status = PlanStatus.valueOf(status),
    source = PlanSource.valueOf(source),
    archetype = Archetype.valueOf(archetype),
    inputsSignature = inputsSignature,
    days = Json.decodeFromString(daysSerializer, daysJson),
    coachNote = coachNote,
    coachNoteKey = coachNoteKey,
    createdAt = createdAt,
    updatedAt = updatedAt,
    stage = stage,
)
