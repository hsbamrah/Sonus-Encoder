cmake_minimum_required(VERSION 3.22.1)
project(sonus_exhale LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 11)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Build bundled libopus 1.6.1 as a static library (no tests/programs/install rules)
set(OPUS_BUILD_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
add_subdirectory(
    "${CMAKE_CURRENT_SOURCE_DIR}/opus"
    "${CMAKE_CURRENT_BINARY_DIR}/opus"
    EXCLUDE_FROM_ALL
)

set(EXHALE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/exhale")

set(EXHALE_LIB_SOURCES
    "${EXHALE_DIR}/src/lib/bitAllocation.cpp"
    "${EXHALE_DIR}/src/lib/bitStreamWriter.cpp"
    "${EXHALE_DIR}/src/lib/entropyCoding.cpp"
    "${EXHALE_DIR}/src/lib/exhaleEnc.cpp"
    "${EXHALE_DIR}/src/lib/exhaleLibPch.cpp"
    "${EXHALE_DIR}/src/lib/lappedTransform.cpp"
    "${EXHALE_DIR}/src/lib/linearPrediction.cpp"
    "${EXHALE_DIR}/src/lib/quantization.cpp"
    "${EXHALE_DIR}/src/lib/specAnalysis.cpp"
    "${EXHALE_DIR}/src/lib/specGapFilling.cpp"
    "${EXHALE_DIR}/src/lib/stereoProcessing.cpp"
    "${EXHALE_DIR}/src/lib/tempAnalysis.cpp"
)

set(EXHALE_APP_SOURCES
    "${EXHALE_DIR}/src/app/basicMP4Writer.cpp"
    "${EXHALE_DIR}/src/app/basicWavReader.cpp"
    "${EXHALE_DIR}/src/app/exhaleApp.cpp"
    "${EXHALE_DIR}/src/app/exhaleAppPch.cpp"
    "${EXHALE_DIR}/src/app/loudnessEstim.cpp"
)

# Rename exhale's main() entry point and enable live encoding progress callbacks for JNI
set_source_files_properties(
    "${EXHALE_DIR}/src/app/exhaleApp.cpp"
    PROPERTIES COMPILE_DEFINITIONS "main=exhale_cli_main;SONUS_EXHALE_PROGRESS_HOOK"
)

add_library(sonus_exhale SHARED
    ${EXHALE_LIB_SOURCES}
    ${EXHALE_APP_SOURCES}
    exhale_bridge.cpp
    opus_bridge.cpp
    exhale_jni.cpp
)

target_include_directories(sonus_exhale PRIVATE
    "${EXHALE_DIR}/include"
    "${EXHALE_DIR}/src/lib"
    "${EXHALE_DIR}/src/app"
    "${CMAKE_CURRENT_SOURCE_DIR}/opus/include"
    "${CMAKE_CURRENT_SOURCE_DIR}"
)

target_compile_options(sonus_exhale PRIVATE -O2)

find_library(log-lib log)
target_link_libraries(sonus_exhale opus ${log-lib})
