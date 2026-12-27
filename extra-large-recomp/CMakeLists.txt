cmake_minimum_required(VERSION 3.20)
project(shrek_extra_large_recompiled C CXX)

set(SHREK_WORKSPACE "${CMAKE_CURRENT_SOURCE_DIR}/..")
set(SHREK_SYMBOLS "${CMAKE_CURRENT_SOURCE_DIR}/analysis/dtk/GS9E6S.map" CACHE FILEPATH "DTK symbols for GS9E6S")
if(WIN32)
    option(GCN_OPENXR "Enable the optional desktop VR frontend" OFF)
    if(MSVC)
        # Read Cyrillic source literals identically on every Windows locale.
        add_compile_options(/utf-8)
    endif()
endif()
if(ANDROID)
    # Use the shared core and GLES sources without the desktop or headset shell.
    set(GCN_BENCH_ONLY ON)
    set(GCN_GUEST_CHECKS ON)
endif()
add_subdirectory("${SHREK_WORKSPACE}/tools/gcn-recomp" "${CMAKE_CURRENT_BINARY_DIR}/gcn-recomp")

gcn_add_game(
    NAME shrek
    TITLE "Shrek Extra Large"
    LABEL "Shrek Extra Large Recompiled"
    DISC_ID GS9E6S
    DOL_SHA1 ee002e65d380f4ecfc9e1494487ec44f819ebec1
    SYMBOLS "${SHREK_SYMBOLS}"
    TABLES "${CMAKE_CURRENT_SOURCE_DIR}/analysis/gcn/tables"
    IMAGE_DIR "${SHREK_WORKSPACE}/workspace/runtime/extracted"
    FPS 60
)

if(ANDROID)
    if(NOT GCN_HAVE_GAME_ISO)
        message(FATAL_ERROR "Pass the USA ISO/CISO with -DGAME_ISO=...")
    endif()
    set(AAUDIO "${GCN_RT}/../android/audio_aaudio.cpp")
    set_source_files_properties("${AAUDIO}" PROPERTIES COMPILE_DEFINITIONS "audio_render=phone_audio_render")
    add_library(shrek SHARED android/phone.cpp "${AAUDIO}"
        ${GCN_AUDIO_SOURCES} ${GCN_RENDER_SOURCES} ${GCN_GLAD_SOURCE})
    target_compile_features(shrek PRIVATE cxx_std_20)
    list(FILTER GCN_GAME_DEFS EXCLUDE REGEX "^GCN_DEFAULT_ISO=")
    target_compile_definitions(shrek PRIVATE ${GCN_GAME_DEFS} ${GCN_GL_DEFS} GCN_GL_ES30 GCN_LOG_TAG="shrek")
    target_include_directories(shrek PRIVATE ${GCN_RT} ${GCN_GEN_DIR} ${GCN_GLAD_INCLUDE_DIR})
    target_link_libraries(shrek PRIVATE gcn_core game_recomp EGL android log aaudio dl)
endif()

# Translate the writing on the original movie pages. Speech never creates text.
set(SHREK_INTRO_RU AUTO CACHE STRING "Russian book lettering (AUTO, ON or OFF)")
set_property(CACHE SHREK_INTRO_RU PROPERTY STRINGS AUTO ON OFF)
if(TARGET shrek AND NOT SHREK_INTRO_RU STREQUAL "OFF")
    target_sources(shrek PRIVATE src/intro.cpp)
    target_compile_definitions(shrek PRIVATE GCN_XFB_OVERLAY=shrek_intro)
    message(STATUS "Russian book lettering enabled (cinema.bin in the language pack)")
endif()

if(TARGET game_recomp)
    target_sources(game_recomp PRIVATE src/language.cpp src/card-ru.cpp src/system-ru.cpp)
endif()
