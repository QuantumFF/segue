package com.quantumff.segue.core.designsystem.art

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtTest {
    @Test
    fun `a bucket is used when it covers 90 percent of the display size`() {
        assertThat(CoverArtSize.bucketForPixels(142f)).isEqualTo(128)
        assertThat(CoverArtSize.bucketForPixels(143f)).isEqualTo(256)
    }

    @Test
    fun `box blur spreads a single bright pixel`() {
        val pixels = IntArray(32 * 32) { 0xFF000000.toInt() }
        pixels[16 * 32 + 16] = 0xFFFFFFFF.toInt()
        boxBlur(pixels, width = 32, height = 32, radius = 3, passes = 2)

        val center = pixels[16 * 32 + 16] and 0xFF
        val neighbour = pixels[16 * 32 + 18] and 0xFF
        val far = pixels[0] and 0xFF
        assertThat(center).isLessThan(0xFF)
        assertThat(neighbour).isGreaterThan(0)
        assertThat(far).isEqualTo(0)
        assertThat(pixels.all { it ushr 24 == 0xFF }).isTrue()
    }
}
