package com.company.gymme.profile.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NumberInputTest {
    @Test fun plainInt() = assertThat(NumberInput.parseInt("165", 120..220)).isEqualTo(165)
    @Test fun arabicIndicInt() = assertThat(NumberInput.parseInt("١٦٥", 120..220)).isEqualTo(165)
    @Test fun easternArabicIndicInt() = assertThat(NumberInput.parseInt("۱۶۵", 120..220)).isEqualTo(165)
    @Test fun outOfRangeInt() = assertThat(NumberInput.parseInt("119", 120..220)).isNull()
    @Test fun emptyOrGarbage() {
        assertThat(NumberInput.parseInt("", 16..80)).isNull()
        assertThat(NumberInput.parseInt("abc", 16..80)).isNull()
    }
    @Test fun commaDecimal() = assertThat(NumberInput.parseDecimal("62,5", 30.0..250.0)).isEqualTo(62.5)
    @Test fun arabicDecimal() = assertThat(NumberInput.parseDecimal("٦٢٫٥", 30.0..250.0)).isEqualTo(62.5)
    @Test fun roundsToOneDecimal() {
        assertThat(NumberInput.parseDecimal("62.46", 30.0..250.0)).isEqualTo(62.5)
        assertThat(NumberInput.parseDecimal("62.45", 30.0..250.0)).isEqualTo(62.5)
    }
    @Test fun decimalOutOfRange() = assertThat(NumberInput.parseDecimal("29.9", 30.0..250.0)).isNull()
    @Test fun roundingHappensBeforeRangeCheck() =
        assertThat(NumberInput.parseDecimal("29.96", 30.0..250.0)).isEqualTo(30.0)
}
