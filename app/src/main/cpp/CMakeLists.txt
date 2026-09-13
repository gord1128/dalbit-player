cmake_minimum_required(VERSION 3.22.1)
project(vela_player)

if(NOT DEFINED VELA_MPV_ROOT)
    message(FATAL_ERROR "VELA_MPV_ROOT must point to the pinned libmpv prefix")
endif()

add_library(mpv SHARED IMPORTED)
set_target_properties(mpv PROPERTIES
    IMPORTED_LOCATION "${VELA_MPV_ROOT}/lib/libmpv.so"
    INTERFACE_INCLUDE_DIRECTORIES "${VELA_MPV_ROOT}/include"
)

add_library(avcodec SHARED IMPORTED)
set_target_properties(avcodec PROPERTIES
    IMPORTED_LOCATION "${VELA_MPV_ROOT}/lib/libavcodec.so"
    INTERFACE_INCLUDE_DIRECTORIES "${VELA_MPV_ROOT}/include"
)

add_library(vela_player SHARED vela_mpv.cpp)
find_library(android_log_lib log)
find_library(android_lib android)
target_link_libraries(vela_player mpv avcodec ${android_log_lib} ${android_lib})
