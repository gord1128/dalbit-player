# Bundled mpv shaders

FSR.glsl: AMD FidelityFX FSR 1.0.2, mpv luma port by agyild (EASU + RCAS).
Pinned source: https://github.com/iwalton3/default-shader-pack/blob/9ab0195ece699680b422ec5bb2216d45e14c82b1/shaders/FSR.glsl
Original port: https://gist.github.com/agyild/82219c545228d70c5604f865ce0b0ce5
Vela modification: RCAS has the same upscaling predicate as EASU. Maximum 2x per axis; chroma uses mpv's scaler. SDR configuration, FSR_PQ=0. RCAS SHARPNESS=0.2 stops (upstream default), no adjustable slider implemented yet.

Anime4K_ModeA_Fast.glsl: concatenation of the official Mode A (Fast) pipeline from bloc97/Anime4K commit 7684e9586f8dcc738af08a1cdceb024cc184f426.
Configuration reference: https://github.com/bloc97/Anime4K/blob/7684e9586f8dcc738af08a1cdceb024cc184f426/md/GLSL_Instructions_Mac.md
Order: Clamp_Highlights, Restore_CNN_M, Upscale_CNN_x2_M, AutoDownscalePre_x2, AutoDownscalePre_x4, Upscale_CNN_x2_S. No CNN weight changes.

Both sources are MIT licensed. Original notices and grants remain in the GLSL files and are shipped inside the APK. Conditional passes adapt to output dimensions: an upscaler can be selected without running when downscaling.

Device verification uses Debug VelaMpv render-pass logs from mpv vo-passes. A successful property setter alone does not prove compilation or execution. Zero/absent GPU timer values do not prove a 0ms cost.

Adreno GLES compatibility: function-like MAIN/HOOKED sampling macros are defined directly with textureLod instead of chained object-like aliases. Original texture scale/position/offset semantics remain unchanged. GLSL algorithms and CNN weights are unchanged; trailing whitespace normalized. Device regression tests fail on the unmodified ports and pass with these definitions.
