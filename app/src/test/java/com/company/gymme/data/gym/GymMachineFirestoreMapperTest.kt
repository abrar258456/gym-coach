package com.company.gymme.data.gym

import com.company.gymme.testing.sampleMachine
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class GymMachineFirestoreMapperTest {
    @Test fun roundTripDropsLocalPaths() {
        val m = sampleMachine(localPhotoPath = "/p.jpg", photoUrl = "https://x").copy(stickerPhotoUrl = "https://y")
        val map = GymMachineFirestoreMapper.toMap(m)
        assertThat(map.keys).containsExactly(
            "identifiedName", "exerciseIds", "confirmed", "confidence", "source", "photoUrl", "stickerPhotoUrl",
            "createdAt", "updatedAt",
        )
        assertThat(map["confirmed"]).isEqualTo(true)
        assertThat(GymMachineFirestoreMapper.fromMap("u1", "m1", map)).isEqualTo(m.copy(localPhotoPath = null))
    }

    @Test fun nullConfidenceAndUrlsRoundTrip() {
        val m = sampleMachine().copy(confidence = null)
        assertThat(GymMachineFirestoreMapper.fromMap("u1", "m1", GymMachineFirestoreMapper.toMap(m))).isEqualTo(m)
    }

    @Test fun readsIntegerOrDoubleNumbers() {
        val map = GymMachineFirestoreMapper.toMap(sampleMachine()).toMutableMap()
        map["createdAt"] = 5.0
        map["updatedAt"] = 6
        val m = GymMachineFirestoreMapper.fromMap("u1", "m1", map)
        assertThat(m.createdAt).isEqualTo(5L)
        assertThat(m.updatedAt).isEqualTo(6L)
    }

    private fun malformed(change: (MutableMap<String, Any?>) -> Unit) {
        val map = GymMachineFirestoreMapper.toMap(sampleMachine()).toMutableMap().also(change)
        assertThrows(IllegalArgumentException::class.java) { GymMachineFirestoreMapper.fromMap("u1", "m1", map) }
    }

    @Test fun missingNameThrows() = malformed { it.remove("identifiedName") }
    @Test fun nonListIdsThrow() = malformed { it["exerciseIds"] = "chest_press" }
    @Test fun nonStringIdThrows() = malformed { it["exerciseIds"] = listOf(1) }
    @Test fun unknownSourceThrows() = malformed { it["source"] = "ROBOT" }
    @Test fun missingTimestampThrows() = malformed { it.remove("updatedAt") }
}
