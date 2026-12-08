package app.dalbit.player.ui

import android.util.Rational

object PipParams {
    /** Android rejects a picture-in-picture ratio outside [1/2.39, 2.39]. */
    private val MIN_ASPECT_RATIO = Rational(100, 239)
    private val MAX_ASPECT_RATIO = Rational(239, 100)

    /** Picture-in-picture ratio for a video of [width] x [height]; 16:9 when the size is unknown. */
    fun aspectRatio(width: Int?, height: Int?): Rational {
        if (width == null || height == null || width <= 0 || height <= 0) return Rational(16, 9)
        val ratio = Rational(width, height)
        return when {
            ratio.toFloat() > MAX_ASPECT_RATIO.toFloat() -> MAX_ASPECT_RATIO
            ratio.toFloat() < MIN_ASPECT_RATIO.toFloat() -> MIN_ASPECT_RATIO
            else -> ratio
        }
    }
}
