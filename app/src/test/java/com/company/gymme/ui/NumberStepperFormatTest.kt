package com.company.gymme.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberStepperFormatTest {
    @Test fun keepsHalfKiloWhenSteppingByWholeKilos() {
        assertEquals("23.5", formatStepperValue(22.5 + 1))
        assertEquals("21.5", formatStepperValue(22.5 - 1))
    }

    @Test fun wholeValuesHaveNoDecimals() {
        assertEquals("20", formatStepperValue(20.0))
        assertEquals("70", formatStepperValue(70.0))
    }

    @Test fun otherValuesHaveOneDecimal() {
        assertEquals("22.5", formatStepperValue(22.5))
    }
}
