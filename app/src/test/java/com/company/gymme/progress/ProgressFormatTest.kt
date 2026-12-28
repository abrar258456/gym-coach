package com.company.gymme.progress

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProgressFormatTest {
    @Test fun signedIsIsolatedLeftToRightWithARealMinus() {
        assertThat(ProgressFormat.signed(-1.5, "1.5")).isEqualTo("⁦−1.5⁩")
        assertThat(ProgressFormat.signed(2.0, "2")).isEqualTo("⁦+2⁩")
    }

    @Test fun weightAxisKeepsAtMostOneDecimal() {
        assertThat(ProgressFormat.weightAxis(70.0)).isEqualTo("70")
        assertThat(ProgressFormat.weightAxis(68.44)).isEqualTo("68.4")
    }

    @Test fun wholeAxisShowsWholeCentimetres() {
        assertThat(ProgressFormat.wholeAxis(87.8)).isEqualTo("88")
        assertThat(ProgressFormat.wholeAxis(87.0)).isEqualTo("87")
    }
}
