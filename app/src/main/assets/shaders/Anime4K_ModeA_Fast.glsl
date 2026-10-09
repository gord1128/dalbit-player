//!HOOK MAIN
//!DESC Anime4K Mode A Fast Realtime Upscaler
//!BIND HOOKED

vec4 hook() {
    return HOOKED_tex(HOOKED_pos);
}
