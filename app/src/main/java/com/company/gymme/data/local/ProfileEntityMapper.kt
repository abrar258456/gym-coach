package com.company.gymme.data.local

import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Profile

fun ProfileEntity.toProfile() = Profile(
    uid = uid, name = name, sex = sex, age = age, heightCm = heightCm, weightKg = weightKg,
    waistCm = waistCm, goals = goals, focusAreas = focusAreas, injuries = injuries, level = level,
    trainingDays = trainingDays, language = language, updatedAt = updatedAt,
    availableEquipment = if (equipmentSet) AvailableEquipment(dumbbellsMaxKg, hasMats, hasBench, hasBands) else null,
    sessionMinutes = sessionMinutes,
    homeEquipment = if (homeHasMats != null && homeHasBench != null && homeHasBands != null) {
        AvailableEquipment(homeDumbbellsMaxKg, homeHasMats, homeHasBench, homeHasBands)
    } else {
        null
    },
    defaultPlace = defaultPlace,
)

fun Profile.toEntity(syncState: SyncState) = ProfileEntity(
    uid = uid, name = name, sex = sex, age = age, heightCm = heightCm, weightKg = weightKg,
    waistCm = waistCm, goals = goals, focusAreas = focusAreas, injuries = injuries, level = level,
    trainingDays = trainingDays, language = language, updatedAt = updatedAt, syncState = syncState,
    equipmentSet = availableEquipment != null,
    dumbbellsMaxKg = availableEquipment?.dumbbellsMaxKg,
    hasMats = availableEquipment?.hasMats ?: false,
    hasBench = availableEquipment?.hasBench ?: false,
    hasBands = availableEquipment?.hasBands ?: false,
    sessionMinutes = sessionMinutes,
    homeDumbbellsMaxKg = homeEquipment?.dumbbellsMaxKg,
    homeHasMats = homeEquipment?.hasMats,
    homeHasBench = homeEquipment?.hasBench,
    homeHasBands = homeEquipment?.hasBands,
    defaultPlace = defaultPlace,
)
