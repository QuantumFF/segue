package com.quantumff.segue.feature.nowplaying

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NowPlayingMotionTest {
    @Test
    fun withReduceMotionLyricLinesKeepTheirSizeAndJump() {
        val motion = NowPlayingMotion.lyricLines(reduceMotion = true)
        assertThat(motion.scale(active = true)).isEqualTo(1f)
        assertThat(motion.scale(active = false)).isEqualTo(1f)
        assertThat(motion.smoothScroll).isFalse()
    }
}
