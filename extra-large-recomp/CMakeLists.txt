cmake_minimum_required(VERSION 3.20)
project(shrek_extra_large_recompiled C CXX)

set(SHREK_WORKSPACE "${CMAKE_CURRENT_SOURCE_DIR}/..")
set(image_dir "${SHREK_WORKSPACE}/workspace/runtime/extracted")
set(disc GS9E6S)
if(NOT DEFINED GAME_ISO)
    file(GLOB images "${image_dir}/*.iso" "${image_dir}/*.ciso")
    if(images)
        list(GET images 0 default_image)
        set(GAME_ISO "${default_image}" CACHE FILEPATH "GameCube ISO or CISO")
    endif()
endif()
if(GAME_ISO AND EXISTS "${GAME_ISO}")
    find_package(Python3 REQUIRED COMPONENTS Interpreter)
    set(id_script "${CMAKE_CURRENT_SOURCE_DIR}/scripts/disc-id.py")
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${id_script}")
    execute_process(COMMAND "${Python3_EXECUTABLE}" -B "${id_script}" "${GAME_ISO}"
        OUTPUT_VARIABLE disc OUTPUT_STRIP_TRAILING_WHITESPACE COMMAND_ERROR_IS_FATAL ANY)
endif()
set(tables "${CMAKE_CURRENT_SOURCE_DIR}/analysis/gcn")
if(disc STREQUAL "GS9P6S")
    set(dol_hash 11735321a44712d68279ee004effc1ab125bf8e0)
    set(tables "${tables}/GS9P6S")
    set(fps 50)
else()
    set(dol_hash ee002e65d380f4ecfc9e1494487ec44f819ebec1)
    set(fps 60)
endif()
message(STATUS "Shrek Extra Large disc: ${disc}")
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
    DISC_ID ${disc}
    DOL_SHA1 ${dol_hash}
    SYMBOLS "${CMAKE_CURRENT_SOURCE_DIR}/analysis/dtk/${disc}.map"
    TABLES "${tables}/tables"
    IMAGE_DIR "${image_dir}"
    FPS ${fps}
)

if(ANDROID)
    if(NOT GCN_HAVE_GAME_ISO)
        message(FATAL_ERROR "Pass the USA or Europe ISO/CISO with -DGAME_ISO=...")
    endif()
    set(AAUDIO "${GCN_RT}/../android/audio_aaudio.cpp")
    set_source_files_properties("${AAUDIO}" PROPERTIES COMPILE_DEFINITIONS "audio_render=phone_audio_render")
    add_library(shrek SHARED android/phone.cpp "${AAUDIO}"
        ${GCN_AUDIO_SOURCES} ${GCN_RENDER_SOURCES} ${GCN_GLAD_SOURCE})
    if(disc STREQUAL "GS9P6S")
        set_target_properties(shrek PROPERTIES OUTPUT_NAME shrek_pal)
    endif()
    target_compile_features(shrek PRIVATE cxx_std_20)
    list(FILTER GCN_GAME_DEFS EXCLUDE REGEX "^GCN_DEFAULT_ISO=")
    target_compile_definitions(shrek PRIVATE ${GCN_GAME_DEFS} ${GCN_GL_DEFS} GCN_GL_ES30 GCN_LOG_TAG="shrek")
    target_include_directories(shrek PRIVATE ${GCN_RT} ${GCN_GEN_DIR} ${GCN_GLAD_INCLUDE_DIR})
    target_link_libraries(shrek PRIVATE gcn_core game_recomp EGL android log aaudio dl)
endif()

if(TARGET gcn_core)
    target_sources(gcn_core PRIVATE src/book-prompts.cpp src/prompt-text.cpp)
    target_include_directories(gcn_core PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/src")
    target_compile_definitions(gcn_core PUBLIC GCN_BOOK_PROMPTS)
endif()

# Translate the writing on the original movie pages. Speech never creates text.
set(SHREK_INTRO_RU AUTO CACHE STRING "Russian book lettering (AUTO, ON or OFF)")
set_property(CACHE SHREK_INTRO_RU PROPERTY STRINGS AUTO ON OFF)
if(disc STREQUAL "GS9E6S" AND TARGET shrek AND NOT SHREK_INTRO_RU STREQUAL "OFF")
    target_sources(shrek PRIVATE src/intro.cpp)
    target_compile_definitions(shrek PRIVATE GCN_XFB_OVERLAY=shrek_intro)
endif()

if(TARGET game_recomp)
    target_sources(game_recomp PRIVATE src/language.cpp src/card-ru.cpp src/system-ru.cpp)
    if(disc STREQUAL "GS9P6S")
        target_compile_definitions(game_recomp PRIVATE $<$<COMPILE_LANGUAGE:CXX>:SHREK_PAL>)
    endif()
endif()

# Check the actual translated entry points with the same silent backends as shrek_bench.
if(TARGET shrek_bench AND NOT ANDROID)
    add_executable(shrek_branch_check EXCLUDE_FROM_ALL tests/branches.cpp
        ${GCN_RT}/audio_stub.cpp ${GCN_RT}/gx/render_stub.cpp)
    target_compile_features(shrek_branch_check PRIVATE cxx_std_20)
    if(disc STREQUAL "GS9P6S")
        target_compile_definitions(shrek_branch_check PRIVATE SHREK_PAL)
    endif()
    target_link_libraries(shrek_branch_check PRIVATE gcn_core game_recomp)
    if(WIN32)
        target_link_libraries(shrek_branch_check PRIVATE dbghelp ws2_32)
    endif()
endif()
