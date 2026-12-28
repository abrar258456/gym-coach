package com.company.gymme.ui.kit

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import kotlin.math.hypot
import org.junit.Test

class RadarGeometryTest {
    private fun assertNear(actual: Offset, x: Float, y: Float) {
        assertThat(actual.x).isWithin(1e-4f).of(x)
        assertThat(actual.y).isWithin(1e-4f).of(y)
    }

    @Test
    fun firstAxisPointsUp() {
        assertNear(RadarGeometry.direction(0, 7), 0f, -1f)
    }

    @Test
    fun axesGoClockwiseOnScreen() {
        assertNear(RadarGeometry.direction(1, 4), 1f, 0f)
        assertNear(RadarGeometry.direction(2, 4), 0f, 1f)
        assertNear(RadarGeometry.direction(3, 4), -1f, 0f)
    }

    @Test
    fun directionsHaveUnitLength() {
        for (count in 3..8) {
            for (i in 0 until count) {
                val d = RadarGeometry.direction(i, count)
                assertThat(hypot(d.x, d.y)).isWithin(1e-4f).of(1f)
            }
        }
    }

    @Test
    fun polygonScalesValuesAroundTheCenter() {
        val points = RadarGeometry.polygon(listOf(4, 0, 2, 0), 4, Offset(100f, 100f), 50f)!!
        assertThat(points).hasSize(4)
        assertNear(points[0], 100f, 50f)
        assertNear(points[1], 100f, 100f)
        assertNear(points[2], 100f, 125f)
        assertNear(points[3], 100f, 100f)
    }

    @Test
    fun allZerosHaveNoPolygon() {
        assertThat(RadarGeometry.polygon(listOf(0, 0, 0), 4, Offset(100f, 100f), 50f)).isNull()
    }
}
