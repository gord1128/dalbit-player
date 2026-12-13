package app.dalbit.player.playback

/** One frame size the shader chain produced before mpv's final fit. */
internal data class UpscaleStep(val width: Int, val height: Int)

/**
 * What the active shader does to the decoded frame before mpv scales it to the visible area.
 * [steps] are the distinct sizes after each shader pass, without the final mpv fit.
 */
internal data class UpscalePlan(
    val preset: ShaderPreset,
    val applied: Boolean,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val steps: List<UpscaleStep>,
    val outputWidth: Int,
    val outputHeight: Int,
) {
    /** True when the row shows real numbers (the "no shader" note has none). */
    val showsResolution: Boolean get() = preset == ShaderPreset.None || applied

    val shaderLabel: String
        get() = when (preset) {
            ShaderPreset.Anime4K -> "Anime4K"
            ShaderPreset.FSR -> "FSR"
            ShaderPreset.None -> "끄기"
        }

    /**
     * Source and the on-screen size only, e.g. `1920×1080 → 2560×1440`; the panel cannot show more
     * than the video area, so intermediate shader sizes go to [supportingText].
     */
    val resolutionText: String
        get() = if (preset != ShaderPreset.None && !applied) "셰이더 미적용" else "${sourceLabel()} → ${outputLabel()}"

    /** Why the shader did not run, or how it reached the screen size. */
    val supportingText: String?
        get() {
            if (!applied) {
                return when (preset) {
                    ShaderPreset.Anime4K -> "확대 폭이 1.2배 이하라 Anime4K를 실행하지 않습니다"
                    ShaderPreset.FSR -> "출력이 원본보다 크지 않아 FSR을 실행하지 않습니다"
                    ShaderPreset.None -> "mpv 기본 확대"
                }
            }
            val largest = steps.maxByOrNull { it.width.toLong() * it.height } ?: return null
            return when {
                largest.width > outputWidth ->
                    "$shaderLabel 2배(${largest.width}×${largest.height}) 후 축소"
                steps.last().width < outputWidth ->
                    "$shaderLabel ${steps.last().width}×${steps.last().height} 후 mpv 확대"
                else -> "${shaderLabel}로 직접 확대"
            }
        }

    private fun sourceLabel() = "${sourceWidth}×${sourceHeight}"

    private fun outputLabel() = "${outputWidth}×${outputHeight}"
}

/** Anime4K's CNN x2 and AutoDownscalePre passes all gate on this factor. */
private const val ANIME4K_MIN_SCALE = 1.2
private const val ANIME4K_DOWNSCALE_LIMIT = 2.0
private const val ANIME4K_X4_MIN_SCALE = 2.4
private const val ANIME4K_X4_LIMIT = 4.0

/**
 * Mirrors the pass order in assets/shaders/Anime4K_ModeA_Fast.glsl and the conditions in FSR.glsl.
 * NATIVE is the source size, MAIN the current frame size, OUTPUT the video area.
 * None means mpv's built-in scaler goes straight from the source to the output.
 */
internal fun computeUpscalePlan(
    preset: ShaderPreset,
    sourceWidth: Int,
    sourceHeight: Int,
    outputWidth: Int,
    outputHeight: Int,
): UpscalePlan {
    val sourceW = sourceWidth.coerceAtLeast(1)
    val sourceH = sourceHeight.coerceAtLeast(1)
    val outputW = outputWidth.coerceAtLeast(1)
    val outputH = outputHeight.coerceAtLeast(1)
    return when (preset) {
        ShaderPreset.None -> UpscalePlan(preset, false, sourceW, sourceH, emptyList(), outputW, outputH)
        ShaderPreset.FSR -> {
            // EASU: !WHEN OUTPUT.w OUTPUT.h * LUMA.w LUMA.h * / 1.0 >
            val runs = outputW.toLong() * outputH > sourceW.toLong() * sourceH
            val steps = if (!runs) {
                emptyList()
            } else {
                // EASU's WIDTH/HEIGHT pick min(output, 2×source) per dimension; mpv scales the remainder.
                listOf(UpscaleStep(minOf(outputW, 2 * sourceW), minOf(outputH, 2 * sourceH)))
            }
            UpscalePlan(preset, runs, sourceW, sourceH, steps, outputW, outputH)
        }
        ShaderPreset.Anime4K -> anime4kPlan(sourceW, sourceH, outputW, outputH)
    }
}

private fun anime4kPlan(sourceW: Int, sourceH: Int, outputW: Int, outputH: Int): UpscalePlan {
    var mainW = sourceW
    var mainH = sourceH
    val steps = mutableListOf<UpscaleStep>()
    fun ratio(out: Int, ref: Int) = out.toDouble() / ref
    // Every condition needs both dimensions, exactly like the shader's `OUTPUT.w ... > OUTPUT.h ... > *`.
    fun above(refW: Int, refH: Int, factor: Double) =
        ratio(outputW, refW) > factor && ratio(outputH, refH) > factor
    fun below(refW: Int, refH: Int, limit: Double) =
        ratio(outputW, refW) < limit && ratio(outputH, refH) < limit
    fun resize(width: Int, height: Int) {
        if (width == mainW && height == mainH) return
        mainW = width
        mainH = height
        if (steps.lastOrNull()?.let { it.width == width && it.height == height } != true) {
            steps += UpscaleStep(width, height)
        }
    }

    // Restore CNN runs at native size and changes nothing. Then:
    if (above(mainW, mainH, ANIME4K_MIN_SCALE)) resize(2 * mainW, 2 * mainH)               // Upscale CNN x2 #1
    if (below(sourceW, sourceH, ANIME4K_DOWNSCALE_LIMIT) &&
        above(sourceW, sourceH, ANIME4K_MIN_SCALE)) resize(outputW, outputH)              // AutoDownscalePre-x2
    if (below(sourceW, sourceH, ANIME4K_X4_LIMIT) &&
        above(sourceW, sourceH, ANIME4K_X4_MIN_SCALE)) resize(outputW / 2, outputH / 2)   // AutoDownscalePre-x4
    if (above(mainW, mainH, ANIME4K_MIN_SCALE)) resize(2 * mainW, 2 * mainH)              // Upscale CNN x2 #2
    // mpv scales MAIN to OUTPUT.
    return UpscalePlan(ShaderPreset.Anime4K, steps.isNotEmpty(), sourceW, sourceH, steps, outputW, outputH)
}
