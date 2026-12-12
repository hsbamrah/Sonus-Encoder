cmake_minimum_required(VERSION 3.22.1)
project(sonus_exhale LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# =============================================================================
# Automatic, race-safe dependency bootstrap for lightweight Git / CI builds.
# Uses system curl first (avoiding Android SDK CMake's bundled CA cert issues
# on Linux CI runners), with CMake file(DOWNLOAD) fallback.
# =============================================================================
set(SONUS_THIRD_PARTY_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party")
file(MAKE_DIRECTORY "${SONUS_THIRD_PARTY_DIR}")
find_program(SONUS_CURL_EXE NAMES curl curl.exe)

function(sonus_download_file URL DEST_PATH OUT_OK_VAR)
    if(SONUS_CURL_EXE)
        execute_process(
            COMMAND "${SONUS_CURL_EXE}" -fsSL --retry 3 --retry-delay 2 --connect-timeout 30 -o "${DEST_PATH}" "${URL}"
            RESULT_VARIABLE _curl_res
        )
        if(_curl_res EQUAL 0 AND EXISTS "${DEST_PATH}")
            file(SIZE "${DEST_PATH}" _sz)
            if(_sz GREATER 1024)
                set(${OUT_OK_VAR} TRUE PARENT_SCOPE)
                return()
            endif()
        endif()
        file(REMOVE "${DEST_PATH}")
    endif()

    file(DOWNLOAD "${URL}" "${DEST_PATH}"
        STATUS _dl_status
        TLS_VERIFY OFF
        TIMEOUT 120
    )
    list(GET _dl_status 0 _dl_code)
    if(_dl_code EQUAL 0 AND EXISTS "${DEST_PATH}")
        file(SIZE "${DEST_PATH}" _sz)
        if(_sz GREATER 1024)
            set(${OUT_OK_VAR} TRUE PARENT_SCOPE)
            return()
        endif()
    endif()

    file(REMOVE "${DEST_PATH}")
    set(${OUT_OK_VAR} FALSE PARENT_SCOPE)
endfunction()

function(sonus_ensure_dependency DEP_NAME DEST_DIR READY_REL_PATH PRIMARY_URL FALLBACK_URL)
    if(EXISTS "${DEST_DIR}/${READY_REL_PATH}")
        return()
    endif()

    file(LOCK "${SONUS_THIRD_PARTY_DIR}/.sonus_fetch.lock" GUARD FUNCTION TIMEOUT 300)

    # Re-check after acquiring lock in case another ABI configure already completed
    if(EXISTS "${DEST_DIR}/${READY_REL_PATH}")
        return()
    endif()

    set(_archive "${SONUS_THIRD_PARTY_DIR}/.${DEP_NAME}.tar.gz")
    set(_stage "${SONUS_THIRD_PARTY_DIR}/.${DEP_NAME}_stage")
    file(REMOVE_RECURSE "${_stage}" "${_archive}" "${DEST_DIR}")

    message(STATUS "[Sonus] Fetching ${DEP_NAME} from ${PRIMARY_URL}")
    sonus_download_file("${PRIMARY_URL}" "${_archive}" _ok)
    if(NOT _ok)
        message(WARNING "[Sonus] Primary download failed for ${DEP_NAME}; trying mirror ${FALLBACK_URL}")
        sonus_download_file("${FALLBACK_URL}" "${_archive}" _ok)
        if(NOT _ok)
            message(FATAL_ERROR "[Sonus] Failed to download ${DEP_NAME} from both primary and mirror URLs.")
        endif()
    endif()

    file(MAKE_DIRECTORY "${_stage}")
    execute_process(
        COMMAND "${CMAKE_COMMAND}" -E tar xzf "${_archive}"
        WORKING_DIRECTORY "${_stage}"
        RESULT_VARIABLE _tar_res
    )
    if(NOT _tar_res EQUAL 0)
        file(REMOVE_RECURSE "${_stage}" "${_archive}")
        message(FATAL_ERROR "[Sonus] Failed to extract ${DEP_NAME} archive (code ${_tar_res})")
    endif()

    file(GLOB _stage_entries LIST_DIRECTORIES true "${_stage}/*")
    set(_extracted_dir "")
    foreach(_entry ${_stage_entries})
        if(IS_DIRECTORY "${_entry}")
            set(_extracted_dir "${_entry}")
            break()
        endif()
    endforeach()

    if("${_extracted_dir}" STREQUAL "" OR NOT EXISTS "${_extracted_dir}/${READY_REL_PATH}")
        file(REMOVE_RECURSE "${_stage}" "${_archive}")
        message(FATAL_ERROR "[Sonus] Extracted ${DEP_NAME} archive did not contain ${READY_REL_PATH}")
    endif()

    file(RENAME "${_extracted_dir}" "${DEST_DIR}")
    file(REMOVE_RECURSE "${_stage}" "${_archive}")
    message(STATUS "[Sonus] Ready: ${DEP_NAME} -> ${DEST_DIR}")
endfunction()

# Fetch libopus 1.6.1, LAME 4.0, ZenLib 0.4.41, and MediaInfoLib 26.10 into third_party/
set(OPUS_SOURCE_DIR "${SONUS_THIRD_PARTY_DIR}/opus")
set(LAME_SOURCE_DIR "${SONUS_THIRD_PARTY_DIR}/lame")
set(ZENLIB_SOURCE_DIR "${SONUS_THIRD_PARTY_DIR}/ZenLib")
set(MEDIAINFO_SOURCE_DIR "${SONUS_THIRD_PARTY_DIR}/MediaInfoLib")

sonus_ensure_dependency(
    "opus-1.6.1"
    "${OPUS_SOURCE_DIR}"
    "CMakeLists.txt"
    "https://downloads.xiph.org/releases/opus/opus-1.6.1.tar.gz"
    "https://github.com/xiph/opus/archive/refs/tags/v1.6.1.tar.gz"
)
if(NOT EXISTS "${OPUS_SOURCE_DIR}/package_version")
    file(WRITE "${OPUS_SOURCE_DIR}/package_version" "PACKAGE_VERSION=\"1.6.1\"\n")
endif()

sonus_ensure_dependency(
    "lame-4.0"
    "${LAME_SOURCE_DIR}"
    "libmp3lame/lame.c"
    "https://downloads.sourceforge.net/project/lame/lame/4.0/lame-4.0.tar.gz"
    "https://downloads.sourceforge.net/lame/lame-4.0.tar.gz"
)

sonus_ensure_dependency(
    "ZenLib-0.4.41"
    "${ZENLIB_SOURCE_DIR}"
    "Project/CMake/CMakeLists.txt"
    "https://mediaarea.net/download/source/libzen/0.4.41/libzen_0.4.41.tar.gz"
    "https://github.com/MediaArea/ZenLib/archive/refs/tags/v0.4.41.tar.gz"
)

sonus_ensure_dependency(
    "MediaInfoLib-26.10"
    "${MEDIAINFO_SOURCE_DIR}"
    "Project/CMake/CMakeLists.txt"
    "https://mediaarea.net/download/source/libmediainfo/26.10/libmediainfo_26.10.tar.gz"
    "https://github.com/MediaArea/MediaInfoLib/archive/refs/tags/v26.10.tar.gz"
)

# Patch MediaInfoLib & ZenLib CMakeLists once (under lock) for static Android NDK builds:
# 1. Strip install(TARGETS ... EXPORT ...) blocks that fail CMake when static mediainfo links zen.
# 2. Disable empty-on-Clang target_precompile_headers on mixed C/C++ target.
# 3. Guard Windows-only .def/.rc files and disabled CURL/Graphviz definitions.
function(sonus_patch_third_party_cmake)
    file(LOCK "${SONUS_THIRD_PARTY_DIR}/.sonus_fetch.lock" GUARD FUNCTION TIMEOUT 300)

    # Patch ZenLib CMakeLists.txt
    set(_zen_cmake "${ZENLIB_SOURCE_DIR}/Project/CMake/CMakeLists.txt")
    file(READ "${_zen_cmake}" _zen_content)
    string(FIND "${_zen_content}" "SONUS_ZENLIB_PATCHED" _zen_patched)
    if(_zen_patched EQUAL -1)
        string(FIND "${_zen_content}" "install(TARGETS zen EXPORT zen-export" _zen_install_idx)
        if(NOT _zen_install_idx EQUAL -1)
            string(SUBSTRING "${_zen_content}" 0 ${_zen_install_idx} _zen_content)
        endif()
        set(_zen_content "${_zen_content}\n# SONUS_ZENLIB_PATCHED\n")
        file(WRITE "${_zen_cmake}" "${_zen_content}")
    endif()

    # Patch MediaInfoLib CMakeLists.txt
    set(_mi_cmake "${MEDIAINFO_SOURCE_DIR}/Project/CMake/CMakeLists.txt")
    file(READ "${_mi_cmake}" _mi_content)
    string(FIND "${_mi_content}" "SONUS_ANDROID_NDK_PATCHED" _mi_patched)
    if(_mi_patched EQUAL -1)
        string(FIND "${_mi_content}" "install(TARGETS mediainfo EXPORT mediainfo-export" _mi_install_idx)
        if(NOT _mi_install_idx EQUAL -1)
            string(SUBSTRING "${_mi_content}" 0 ${_mi_install_idx} _mi_content)
        endif()

        string(REPLACE
            "find_package(CURL)"
            "# SONUS_ANDROID_NDK_PATCHED\nif(NOT MEDIAINFO_LIBCURL STREQUAL \"OFF\")\n  find_package(CURL)\nendif()"
            _mi_content "${_mi_content}"
        )
        string(REPLACE
            "  \${MediaInfoLib_SOURCES_PATH}/MediaInfoDLL/MediaInfoDLL.def"
            ""
            _mi_content "${_mi_content}"
        )
        string(REPLACE
            "  \${MediaInfoLib_SOURCES_PATH}/MediaInfoDLL/MediaInfoDLL.rc"
            ""
            _mi_content "${_mi_content}"
        )
        string(REPLACE
            "if(NOT \"\${CMAKE_VERSION}\" VERSION_LESS \"3.16\")"
            "if(FALSE)"
            _mi_content "${_mi_content}"
        )
        string(REPLACE
            "target_compile_definitions(mediainfo PRIVATE MEDIAINFO_LIBCURL_DLL_RUNTIME)"
            "if(NOT MEDIAINFO_LIBCURL STREQUAL \"OFF\")\n    target_compile_definitions(mediainfo PRIVATE MEDIAINFO_LIBCURL_DLL_RUNTIME)\n  endif()"
            _mi_content "${_mi_content}"
        )
        string(REPLACE
            "target_compile_definitions(mediainfo PRIVATE MEDIAINFO_GRAPHVIZ_DLL_RUNTIME)"
            "if(NOT MEDIAINFO_GRAPHVIZ STREQUAL \"OFF\")\n  target_compile_definitions(mediainfo PRIVATE MEDIAINFO_GRAPHVIZ_DLL_RUNTIME)\nendif()"
            _mi_content "${_mi_content}"
        )
        file(WRITE "${_mi_cmake}" "${_mi_content}\n")
    endif()
endfunction()
sonus_patch_third_party_cmake()

# Ensure NDK's built-in libz is discovered reliably before MediaInfoLib calls find_package(ZLIB REQUIRED)
find_package(ZLIB QUIET)
if(NOT ZLIB_FOUND)
    find_library(ZLIB_LIBRARY z)
    if(ZLIB_LIBRARY AND DEFINED CMAKE_SYSROOT)
        set(ZLIB_INCLUDE_DIR "${CMAKE_SYSROOT}/usr/include" CACHE PATH "" FORCE)
        set(ZLIB_LIBRARY "${ZLIB_LIBRARY}" CACHE FILEPATH "" FORCE)
    endif()
endif()

# 1. Build libopus 1.6.1 as a static library (no tests/programs/install rules)
set(OPUS_BUILD_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
add_subdirectory(
    "${OPUS_SOURCE_DIR}"
    "${CMAKE_CURRENT_BINARY_DIR}/opus"
    EXCLUDE_FROM_ALL
)

# 2. Build official MediaInfoLib v26.10 + ZenLib v0.4.41 as static libraries
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_ZENLIB ON CACHE BOOL "" FORCE)
set(BUILD_ZLIB OFF CACHE BOOL "" FORCE)
set(ENABLE_UNICODE ON CACHE BOOL "" FORCE)
set(LARGE_FILES OFF CACHE BOOL "" FORCE)
set(MEDIAINFO_JNI OFF CACHE STRING "" FORCE)
set(MEDIAINFO_LIBCURL OFF CACHE STRING "" FORCE)
set(MEDIAINFO_LIBMMS OFF CACHE STRING "" FORCE)
set(MEDIAINFO_GRAPHVIZ OFF CACHE STRING "" FORCE)
set(INCLUDE_INSTALL_DIR "${MEDIAINFO_SOURCE_DIR}/Source" CACHE PATH "" FORCE)

add_subdirectory(
    "${MEDIAINFO_SOURCE_DIR}/Project/CMake"
    "${CMAKE_CURRENT_BINARY_DIR}/mediainfo"
    EXCLUDE_FROM_ALL
)

target_compile_options(zen PRIVATE -fPIC -O2)
target_compile_options(mediainfo PRIVATE -fPIC -O2)

# 2b. Build LAME 4.0 static MP3 encoder library (encoder-only, no mpglib/frontend)
set(LAME_LIB_SOURCES
    "${LAME_SOURCE_DIR}/libmp3lame/VbrTag.c"
    "${LAME_SOURCE_DIR}/libmp3lame/bitstream.c"
    "${LAME_SOURCE_DIR}/libmp3lame/encoder.c"
    "${LAME_SOURCE_DIR}/libmp3lame/fft.c"
    "${LAME_SOURCE_DIR}/libmp3lame/gain_analysis.c"
    "${LAME_SOURCE_DIR}/libmp3lame/id3tag.c"
    "${LAME_SOURCE_DIR}/libmp3lame/lame.c"
    "${LAME_SOURCE_DIR}/libmp3lame/newmdct.c"
    "${LAME_SOURCE_DIR}/libmp3lame/presets.c"
    "${LAME_SOURCE_DIR}/libmp3lame/psymodel.c"
    "${LAME_SOURCE_DIR}/libmp3lame/quantize.c"
    "${LAME_SOURCE_DIR}/libmp3lame/quantize_pvt.c"
    "${LAME_SOURCE_DIR}/libmp3lame/reservoir.c"
    "${LAME_SOURCE_DIR}/libmp3lame/set_get.c"
    "${LAME_SOURCE_DIR}/libmp3lame/tables.c"
    "${LAME_SOURCE_DIR}/libmp3lame/takehiro.c"
    "${LAME_SOURCE_DIR}/libmp3lame/util.c"
    "${LAME_SOURCE_DIR}/libmp3lame/vbrquantize.c"
    "${LAME_SOURCE_DIR}/libmp3lame/version.c"
)

add_library(mp3lame STATIC ${LAME_LIB_SOURCES})
target_include_directories(mp3lame
    PUBLIC "${LAME_SOURCE_DIR}/include"
    PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/lame_config" "${LAME_SOURCE_DIR}/libmp3lame"
)
target_compile_definitions(mp3lame PRIVATE HAVE_CONFIG_H LAME_LIBRARY_BUILD NOANALYSIS)
target_compile_options(mp3lame PRIVATE
    -fPIC
    -O2
    -Wno-deprecated-declarations
    -Wno-error=implicit-function-declaration
    -Wno-error=incompatible-function-pointer-types
    -Wno-error=int-conversion
)

# 3. Build exhale 1.2.2 + Opus 1.6.1 + LAME 4.0 + MediaInfoLib 26.10 unified JNI shared library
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
    lame_bridge.cpp
    mediainfo_bridge.cpp
    exhale_jni.cpp
)

target_include_directories(sonus_exhale PRIVATE
    "${EXHALE_DIR}/include"
    "${EXHALE_DIR}/src/lib"
    "${EXHALE_DIR}/src/app"
    "${OPUS_SOURCE_DIR}/include"
    "${LAME_SOURCE_DIR}/include"
    "${MEDIAINFO_SOURCE_DIR}/Source"
    "${ZENLIB_SOURCE_DIR}/Source"
    "${CMAKE_CURRENT_SOURCE_DIR}"
)

target_compile_definitions(sonus_exhale PRIVATE UNICODE _UNICODE)
target_compile_options(sonus_exhale PRIVATE -O2)
target_link_options(sonus_exhale PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)
find_library(dl-lib dl)
target_link_libraries(sonus_exhale opus mp3lame mediainfo zen z ${log-lib} ${dl-lib})
