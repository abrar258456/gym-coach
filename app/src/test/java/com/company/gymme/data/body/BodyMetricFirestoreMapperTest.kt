package com.company.gymme.data.body

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class BodyMetricFirestoreMapperTest {
    private val metric = BodyMetric(LocalDate.of(2026, 3, 2), 72.5, 80)

    @Test fun roundTrips() {
        val map = BodyMetricFirestoreMapper.toMap(metric, 123L)
        assertThat(map["date"]).isEqualTo("2026-03-02")
        assertThat(BodyMetricFirestoreMapper.fromMap("2026-03-02", map)).isEqualTo(RemoteBodyMetric(metric, 123L))
    }

    @Test fun roundTripsWithOnlyOneValue() {
        val only = BodyMetric(metric.date, null, 80)
        val map = BodyMetricFirestoreMapper.toMap(only, 1L)
        assertThat(BodyMetricFirestoreMapper.fromMap("2026-03-02", map).metric).isEqualTo(only)
    }

    @Test fun roundTripsEveryMeasureAndOneAlone() {
        val all = BodyMetric(metric.date, 72.5, 80, 55, 96, 98, 31, 37)
        assertThat(BodyMetricFirestoreMapper.fromMap("2026-03-02", BodyMetricFirestoreMapper.toMap(all, 1L)).metric).isEqualTo(all)
        val thigh = BodyMetric(metric.date, null, null, thighCm = 55)
        assertThat(BodyMetricFirestoreMapper.fromMap("2026-03-02", BodyMetricFirestoreMapper.toMap(thigh, 1L)).metric).isEqualTo(thigh)
        assertThrows(IllegalArgumentException::class.java) {
            BodyMetricFirestoreMapper.fromMap("2026-03-02", mapOf("thighCm" to 121, "updatedAt" to 1L))
        }
    }

    @Test fun acceptsIntegerWeightFromFirestore() {
        val map = mapOf("weightKg" to 72L, "waistCm" to null, "updatedAt" to 1L)
        assertThat(BodyMetricFirestoreMapper.fromMap("2026-03-02", map).metric.weightKg).isEqualTo(72.0)
    }

    private fun bad(id: String = "2026-03-02", weight: Any? = 72.5, waist: Any? = 80, updatedAt: Any? = 1L) =
        assertThrows(IllegalArgumentException::class.java) {
            BodyMetricFirestoreMapper.fromMap(id, mapOf("weightKg" to weight, "waistCm" to waist, "updatedAt" to updatedAt))
        }

    @Test fun rejectsBadDocuments() {
        bad(id = "not-a-date")
        bad(id = "2026-13-40")
        bad(weight = 29.9)
        bad(weight = 250.1)
        bad(waist = 39)
        bad(waist = 201)
        bad(weight = null, waist = null)
        bad(weight = "72")
        bad(updatedAt = null)
    }
}
