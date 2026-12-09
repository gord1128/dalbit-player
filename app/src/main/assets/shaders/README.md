# Bundled mpv shaders

Five GLSL files from four upstream sources ship in the APK. Each file keeps its
upstream license header, and the full license texts are in
`app/src/main/assets/licenses/`.

| File | Upstream source | License |
|---|---|---|
| `FSR.glsl` | AMD FidelityFX Super Resolution 1.0.2, mpv luma port by agyild | MIT (AMD) |
| `Anime4K_ModeA_Fast.glsl` | bloc97/Anime4K Mode A pipeline | MIT (bloc97) |
| `Anime4K_4K_Pure.glsl` | bloc97/Anime4K `Restore_CNN_S` + `Upscale_CNN_x2_S` | MIT (bloc97); the bundled `Anime4K_AutoDownscalePre_x2.glsl` notice is Unlicense |
| `ArtCNN_C4F16.glsl` | Artoriuz/ArtCNN | MIT |
| `SGSR.glsl` | Snapdragon Game Super Resolution v1 by Qualcomm, mpv port by agyild | BSD-3-Clause (Qualcomm) |

License texts: `fsr.txt`, `anime4k.txt` and `anime4k-unlicense.txt`,
`artcnn.txt`, `sgsr.txt`.

FSR.glsl: AMD FidelityFX FSR 1.0.2, mpv luma port by agyild (EASU + RCAS).
Pinned source: https://github.com/iwalton3/default-shader-pack/blob/9ab0195ece699680b422ec5bb2216d45e14c82b1/shaders/FSR.glsl
Original port: https://gist.github.com/agyild/82219c545228d70c5604f865ce0b0ce5
Dalbit modification: RCAS has the same upscaling predicate as EASU. Maximum 2x per axis; chroma uses mpv's scaler. SDR configuration, FSR_PQ=0. RCAS SHARPNESS=0.2 stops (upstream default), no adjustable slider implemented yet.

Anime4K_ModeA_Fast.glsl: mobile adaptation of the Mode A pipeline from bloc97/Anime4K commit 7684e9586f8dcc738af08a1cdceb024cc184f426. Uses official S models instead of the official Fast preset's M models; this is a custom mobile configuration, not the unmodified official Mode A Fast preset.
Configuration reference: https://github.com/bloc97/Anime4K/blob/7684e9586f8dcc738af08a1cdceb024cc184f426/md/GLSL_Instructions_Mac.md
Order: Clamp_Highlights, Restore_CNN_S, Upscale_CNN_x2_S, AutoDownscalePre_x2, AutoDownscalePre_x4, Upscale_CNN_x2_S. No CNN weight changes. Pinned S sources are glsl/Restore/Anime4K_Restore_CNN_S.glsl and glsl/Upscale/Anime4K_Upscale_CNN_x2_S.glsl.

Anime4K_4K_Pure.glsl: the Restore_CNN_S blocks followed by the Upscale_CNN_x2_S blocks, without the Mode A clamp/auto-downscale passes. The Unlicense notice for Anime4K_AutoDownscalePre_x2.glsl is bundled at the end of the file.

Galaxy Tab S8 practical profile: use Anime4K for 24fps anime; use FSR for 1080p60. The M pipeline dropped frames even at 1080p24. The S pipeline passed 1080p24 but dropped frames at 1080p60; even an upscale-only S experiment failed the 60fps steady-drop check. These are measured limits, not automatic preset switching. GPU milliseconds, battery cost, and universal quality superiority remain unmeasured.

Licensing: FSR.glsl is MIT (Advanced Micro Devices, Inc.); the Anime4K files are MIT (bloc97), except the Anime4K_AutoDownscalePre_x2.glsl portion, which is Unlicense; ArtCNN_C4F16.glsl is MIT (Joao Chrisostomo, Kacper Michajłow); SGSR.glsl is BSD-3-Clause (Qualcomm Innovation Center, Inc.). Original notices and grants remain in the GLSL files and are shipped inside the APK. Conditional passes adapt to output dimensions: an upscaler can be selected without running when downscaling.

Device verification uses Debug DalbitMpv render-pass logs from mpv vo-passes. A successful property setter alone does not prove compilation or execution. Zero/absent GPU timer values do not prove a 0ms cost.

Adreno GLES compatibility: function-like MAIN/HOOKED sampling macros are defined directly with textureLod instead of chained object-like aliases. Original texture scale/position/offset semantics remain unchanged. GLSL algorithms and CNN weights are unchanged; trailing whitespace normalized. Device regression tests fail on the unmodified ports and pass with these definitions.
