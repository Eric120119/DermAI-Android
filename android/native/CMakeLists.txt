cmake_minimum_required(VERSION 3.22)
project(dermai_llm LANGUAGES C CXX)
if(NOT ANDROID OR NOT EXISTS "${LLAMA_DIR}/src/models/qwen35.cpp")
    message(FATAL_ERROR "Android NDK and the pinned llama.cpp source are required")
endif()

set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
foreach(flag LLAMA_BUILD_COMMON LLAMA_BUILD_TESTS LLAMA_BUILD_TOOLS LLAMA_BUILD_EXAMPLES
        LLAMA_BUILD_APP LLAMA_BUILD_SERVER LLAMA_SUBPROCESS LLAMA_ALL_WARNINGS MTMD_VIDEO
        GGML_NATIVE GGML_OPENMP GGML_BACKEND_DL GGML_CPU_REPACK GGML_CPU_KLEIDIAI
        GGML_BLAS GGML_CCACHE GGML_LLAMAFILE GGML_ALL_WARNINGS
        GGML_AVX GGML_AVX2 GGML_FMA GGML_F16C GGML_BMI2)
    set(${flag} OFF CACHE BOOL "" FORCE)
endforeach()
set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
if(ANDROID_ABI STREQUAL "x86_64")
    set(GGML_SSE42 ON CACHE BOOL "" FORCE)
    add_compile_options(-mno-avx -mno-avx2 -mno-fma -mno-f16c)
endif()

add_subdirectory("${LLAMA_DIR}" llama-src EXCLUDE_FROM_ALL)
add_library(dermai_llm SHARED bridge.cpp)
target_link_libraries(dermai_llm PRIVATE mtmd llama android log)
target_link_options(dermai_llm PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-z,max-page-size=16384"
                                       "-Wl,--gc-sections" "-Wl,--no-undefined" "-Wl,--strip-all")
