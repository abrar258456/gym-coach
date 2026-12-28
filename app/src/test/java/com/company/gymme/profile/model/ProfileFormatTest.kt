package com.company.gymme.profile.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileFormatTest {
    @Test fun formatsWeightWithOneDecimal() {
        assertEquals("70.0", formatWeightKg(70.0))
        assertEquals("62.5", formatWeightKg(62.46))
    }
}
