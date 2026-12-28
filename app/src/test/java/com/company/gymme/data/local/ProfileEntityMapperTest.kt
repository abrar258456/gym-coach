package com.company.gymme.data.local

import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Level
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek

class ProfileEntityMapperTest {
    private val full = Profile(
        uid = "u1",
        name = "Sam",
        sex = Sex.MALE,
        age = 30,
        heightCm = 180,
        weightKg = 82.5,
        waistCm = 90,
        goals = setOf(Goal.BUILD_MUSCLE, Goal.LOSE_FAT),
        focusAreas = setOf(FocusArea.CHEST, FocusArea.SHOULDERS),
        injuries = setOf(Injury.SHOULDER_PAIN),
        level = Level.BEGINNER,
        trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
        language = "fr",
        updatedAt = 42,
    )

    @Test
    fun roundTripKeepsEveryField() {
        val entity = full.toEntity(SyncState.PENDING)
        assertThat(entity.syncState).isEqualTo(SyncState.PENDING)
        assertThat(entity.toProfile()).isEqualTo(full)
    }

    @Test
    fun nullOptionalsRoundTrip() {
        val p = full.copy(weightKg = null, waistCm = null)
        assertThat(p.toEntity(SyncState.PENDING).toProfile()).isEqualTo(p)
    }

    @Test
    fun equipmentRoundTrip() {
        val p = full.copy(availableEquipment = AvailableEquipment(20, hasMats = true, hasBench = false, hasBands = true))
        val entity = p.toEntity(SyncState.PENDING)
        assertThat(entity.equipmentSet).isTrue()
        assertThat(entity.toProfile()).isEqualTo(p)
    }

    @Test
    fun equipmentWithoutDumbbellsRoundTrips() {
        val p = full.copy(availableEquipment = AvailableEquipment(null, hasMats = false, hasBench = true, hasBands = false))
        assertThat(p.toEntity(SyncState.PENDING).toProfile()).isEqualTo(p)
    }

    @Test
    fun nullEquipmentRoundTrips() {
        val entity = full.toEntity(SyncState.PENDING)
        assertThat(entity.equipmentSet).isFalse()
        assertThat(entity.toProfile().availableEquipment).isNull()
    }

    @Test
    fun homeEquipmentAndDefaultPlaceRoundTrip() {
        val p = full.copy(
            homeEquipment = AvailableEquipment(null, hasMats = true, hasBench = false, hasBands = true),
            defaultPlace = Place.HOME,
        )
        val entity = p.toEntity(SyncState.PENDING)
        assertThat(entity.homeHasMats).isTrue()
        assertThat(entity.defaultPlace).isEqualTo(Place.HOME)
        assertThat(entity.toProfile()).isEqualTo(p)
        val withDumbbells = p.copy(homeEquipment = AvailableEquipment(8, false, true, false))
        assertThat(withDumbbells.toEntity(SyncState.PENDING).toProfile()).isEqualTo(withDumbbells)
    }

    @Test
    fun unansweredHomeEquipmentIsAllNull() {
        val entity = full.toEntity(SyncState.PENDING)
        assertThat(listOf(entity.homeDumbbellsMaxKg, entity.homeHasMats, entity.homeHasBench, entity.homeHasBands))
            .containsExactly(null, null, null, null)
        assertThat(entity.defaultPlace).isEqualTo(Place.GYM)
        assertThat(entity.toProfile().homeEquipment).isNull()
    }
}
