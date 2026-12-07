cmake_minimum_required(VERSION 3.22.1)
project(ennatkal_whisper C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)

# whisper.cpp is downloaded at build time (pinned tag) and compiled straight into our
# JNI library, following the official whisper.android example for this version.
include(FetchContent)
FetchContent_Declare(
    whispercpp
    GIT_REPOSITORY https://github.com/ggml-org/whisper.cpp.git
    GIT_TAG        v1.7.4
    GIT_SHALLOW    TRUE
)
FetchContent_GetProperties(whispercpp)
if (NOT whispercpp_POPULATED)
    FetchContent_Populate(whispercpp)
endif()
set(W ${whispercpp_SOURCE_DIR})

set(SOURCES
    ${CMAKE_CURRENT_SOURCE_DIR}/whisper_jni.cpp
    ${W}/src/whisper.cpp
    ${W}/ggml/src/ggml.c
    ${W}/ggml/src/ggml-alloc.c
    ${W}/ggml/src/ggml-backend.cpp
    ${W}/ggml/src/ggml-backend-reg.cpp
    ${W}/ggml/src/ggml-quants.c
    ${W}/ggml/src/ggml-threading.cpp
    ${W}/ggml/src/ggml-cpu/ggml-cpu.c
    ${W}/ggml/src/ggml-cpu/ggml-cpu.cpp
    ${W}/ggml/src/ggml-cpu/ggml-cpu-aarch64.cpp
    ${W}/ggml/src/ggml-cpu/ggml-cpu-hbm.cpp
    ${W}/ggml/src/ggml-cpu/ggml-cpu-quants.c
    ${W}/ggml/src/ggml-cpu/ggml-cpu-traits.cpp
)

find_library(LOG_LIB log)

function(build_library target_name)
    add_library(${target_name} SHARED ${SOURCES})
    target_include_directories(${target_name} PRIVATE
        ${W} ${W}/src ${W}/include ${W}/ggml/include ${W}/ggml/src ${W}/ggml/src/ggml-cpu)
    target_compile_definitions(${target_name} PRIVATE GGML_USE_CPU _GNU_SOURCE)
    if (${target_name} STREQUAL "ennatkal_whisper_fp16")
        # ARMv8.2 half-precision maths: roughly 2x faster on phones from ~2018 onwards.
        target_compile_options(${target_name} PRIVATE -march=armv8.2-a+fp16)
    endif()
    target_compile_options(${target_name} PRIVATE -O3 -fvisibility=hidden -fvisibility-inlines-hidden
        -ffunction-sections -fdata-sections)
    target_link_options(${target_name} PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL
        -Wl,-z,max-page-size=16384)
    target_link_libraries(${target_name} ${LOG_LIB} android)
endfunction()

if (${ANDROID_ABI} STREQUAL "arm64-v8a")
    build_library("ennatkal_whisper_fp16")
endif()
build_library("ennatkal_whisper")  # baseline, works on every 64-bit phone
