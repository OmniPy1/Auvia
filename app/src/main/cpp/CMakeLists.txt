cmake_minimum_required(VERSION 3.22)
project(auvia LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set_property(GLOBAL PROPERTY JOB_POOLS compile_pool=3)
set(CMAKE_JOB_POOL_COMPILE compile_pool)
foreach(opt BUILD_SHARED_LIBS GGML_NATIVE GGML_OPENMP GGML_LLAMAFILE GGML_BACKEND_DL
    GGML_AVX GGML_AVX2 GGML_FMA GGML_F16C GGML_SSE42 GGML_CCACHE
    LLAMA_BUILD_COMMON LLAMA_BUILD_EXAMPLES LLAMA_BUILD_TESTS LLAMA_BUILD_SERVER
    LLAMA_BUILD_TOOLS LLAMA_BUILD_APP LLAMA_OPENSSL)
    set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()
set(src "${CMAKE_CURRENT_SOURCE_DIR}/../../../build/llama-src")
add_subdirectory("${src}" llama-build EXCLUDE_FROM_ALL)
add_library(auvia_local SHARED inference.cpp)
target_link_libraries(auvia_local PRIVATE llama android log)
