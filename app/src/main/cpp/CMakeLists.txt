cmake_minimum_required(VERSION 3.22.1)
project(dalbit_player)

if(NOT DEFINED DALBIT_MPV_ROOT)
    message(FATAL_ERROR "DALBIT_MPV_ROOT must point to the pinned libmpv prefix")
endif()

add_library(mpv SHARED IMPORTED)
set_target_properties(mpv PROPERTIES
    IMPORTED_LOCATION "${DALBIT_MPV_ROOT}/lib/libmpv.so"
    INTERFACE_INCLUDE_DIRECTORIES "${DALBIT_MPV_ROOT}/include"
)

add_library(avcodec SHARED IMPORTED)
set_target_properties(avcodec PROPERTIES
    IMPORTED_LOCATION "${DALBIT_MPV_ROOT}/lib/libavcodec.so"
    INTERFACE_INCLUDE_DIRECTORIES "${DALBIT_MPV_ROOT}/include"
)

add_library(dalbit_player SHARED dalbit_mpv.cpp)
find_library(android_log_lib log)
find_library(android_lib android)
target_link_libraries(dalbit_player mpv avcodec ${android_log_lib} ${android_lib})
