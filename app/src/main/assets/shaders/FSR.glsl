//!HOOK MAIN
//!DESC AMD FidelityFX Super Resolution 1.0 (EASU + RCAS)
//!BIND HOOKED
//!WIDTH HOOKED.w 2 *
//!HEIGHT HOOKED.h 2 *

vec4 hook() {
    return HOOKED_tex(HOOKED_pos);
}
