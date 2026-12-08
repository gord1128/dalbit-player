package app.dalbit.player.ui

import android.util.Rational
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PipParamsTest {

    @Test
    fun `ultrawide videos are clamped to the maximum`() {
        assertEquals(Rational(239, 100), PipParams.aspectRatio(3840, 1600))
        assertEquals(Rational(239, 100), PipParams.aspectRatio(5120, 1440))
    }

    @Test
    fun `portrait videos keep their ratio above the lower bound`() {
        assertEquals(Rational(9, 20), PipParams.aspectRatio(1080, 2400))
        assertEquals(Rational(9, 16), PipParams.aspectRatio(1080, 1920))
    }

    @Test
    fun `portrait videos below the lower bound are clamped`() {
        assertEquals(Rational(100, 239), PipParams.aspectRatio(1080, 2600))
    }

    @Test
    fun `unknown sizes fall back to sixteen by nine`() {
        assertEquals(Rational(16, 9), PipParams.aspectRatio(null, null))
        assertEquals(Rational(16, 9), PipParams.aspectRatio(0, 0))
        assertEquals(Rational(16, 9), PipParams.aspectRatio(1920, 0))
        assertEquals(Rational(16, 9), PipParams.aspectRatio(0, 1080))
        assertEquals(Rational(16, 9), PipParams.aspectRatio(1920, -1080))
    }

    @Test
    fun `ordinary videos keep their own ratio`() {
        assertEquals(Rational(16, 9), PipParams.aspectRatio(1920, 1080))
        assertEquals(Rational(4, 3), PipParams.aspectRatio(1440, 1080))
    }
}
