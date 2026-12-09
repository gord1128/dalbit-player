package app.dalbit.player.playback

import android.content.Context
import java.io.File
import java.io.FileOutputStream

enum class ShaderPreset {
    None,
    FSR,
    Anime4K,
    Anime4KPure
}

internal class ShaderManager(
    private val context: Context,
    private val mpvBridge: NativeMpvBridge? = null
) {
    val shaderDir: File = File(context.filesDir, "shaders").apply { mkdirs() }

    init {
        extractAssetShaders()
    }

    private fun extractAssetShaders() {
        val assetManager = context.assets
        val shaderFiles = listOf(
            "FSR.glsl",
            "Anime4K_ModeA_Fast.glsl",
            "Anime4K_4K_Pure.glsl"
        )
        // Shaders dropped from the APK (SGSR, ArtCNN) must not linger in app storage.
        shaderDir.listFiles()?.filter { it.name !in shaderFiles }?.forEach { it.delete() }
        for (name in shaderFiles) {
            val dest = File(shaderDir, name)
            runCatching {
                assetManager.open("shaders/$name").use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    fun buildGlslShadersProperty(preset: ShaderPreset): String {
        return when (preset) {
            ShaderPreset.None -> ""
            ShaderPreset.FSR -> File(shaderDir, "FSR.glsl").absolutePath
            ShaderPreset.Anime4K -> File(shaderDir, "Anime4K_ModeA_Fast.glsl").absolutePath
            ShaderPreset.Anime4KPure -> File(shaderDir, "Anime4K_4K_Pure.glsl").absolutePath
        }
    }

    fun applyShader(preset: ShaderPreset, deband: Boolean = false): Boolean {
        var success = true
        val glslPath = buildGlslShadersProperty(preset)
        if (mpvBridge != null) {
            success = mpvBridge.setOption("glsl-shaders", glslPath) && success
            success = mpvBridge.setOption("deband", if (deband) "yes" else "no") && success
        }
        return success
    }
}
