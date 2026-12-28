package com.company.gymme.locale

import com.company.gymme.locale.AppLanguage.ARABIC
import com.company.gymme.locale.AppLanguage.ENGLISH
import com.company.gymme.locale.AppLanguage.FRENCH
import com.company.gymme.locale.AppLanguage.SYSTEM
import com.company.gymme.locale.AppLanguage.Companion.fromTag
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    @Test fun nullOrEmptyTagIsSystem() {
        assertThat(fromTag(null)).isEqualTo(SYSTEM)
        assertThat(fromTag("")).isEqualTo(SYSTEM)
    }

    @Test fun exactTagsMap() {
        assertThat(fromTag("en")).isEqualTo(ENGLISH)
        assertThat(fromTag("fr")).isEqualTo(FRENCH)
        assertThat(fromTag("ar")).isEqualTo(ARABIC)
    }

    @Test fun regionalTagsMapToBaseLanguage() {
        assertThat(fromTag("fr-CA")).isEqualTo(FRENCH)
        assertThat(fromTag("ar-TN")).isEqualTo(ARABIC)
    }

    @Test fun unsupportedTagIsSystem() {
        assertThat(fromTag("de")).isEqualTo(SYSTEM)
    }

    @Test fun multiTagListUsesFirst() {
        assertThat(fromTag("ar,fr")).isEqualTo(ARABIC)
    }

    @Test fun arabicTagUsesLatinDigits() {
        assertThat(String.format(Locale.forLanguageTag(ARABIC.tag!!), "%d", 1234)).isEqualTo("1234")
    }

    @Test fun arabicExtensionTagMapsToArabic() {
        assertThat(fromTag("ar-u-nu-latn")).isEqualTo(ARABIC)
    }

    @Test fun systemHasNoTag() {
        assertThat(SYSTEM.tag).isNull()
    }
}
