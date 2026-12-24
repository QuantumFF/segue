package com.quantumff.segue.feature.nowplaying.sheet

import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test

class SpeedLabelTest {
    @Test
    fun `the number follows the locale`() {
        assertThat(speedMultiplier(0.75f, Locale.GERMANY)).isEqualTo("0,75")
        assertThat(speedMultiplier(1.5f, Locale.FRANCE)).isEqualTo("1,5")
    }
}
