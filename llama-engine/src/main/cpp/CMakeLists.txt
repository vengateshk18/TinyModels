cmake_minimum_required(VERSION 3.22)
project(tinyllama LANGUAGES C CXX)

set(LLAMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp")
if(NOT EXISTS "${LLAMA_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "Missing llama.cpp. Run git submodule update --init --depth 1 llama-engine/src/main/cpp/llama.cpp")
endif()

option(TINYLLAMA_HOST_TESTS "Build the engine tests for this computer" OFF)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set_property(GLOBAL APPEND PROPERTY JOB_POOLS tinyllama_compile=6)
set(CMAKE_JOB_POOL_COMPILE tinyllama_compile)

set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
foreach(opt LLAMA_BUILD_TESTS LLAMA_BUILD_TOOLS LLAMA_BUILD_EXAMPLES LLAMA_BUILD_SERVER LLAMA_BUILD_APP
            LLAMA_OPENSSL LLAMA_SUBPROCESS LLAMA_ALL_WARNINGS LLAMA_TESTS_INSTALL LLAMA_TOOLS_INSTALL
            GGML_NATIVE GGML_OPENMP GGML_LLAMAFILE GGML_CPU_KLEIDIAI GGML_METAL GGML_ACCELERATE GGML_BLAS
            GGML_CCACHE GGML_BUILD_TESTS GGML_BUILD_EXAMPLES)
    set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()

# A debug APK must still run models at full speed.
set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG -g0")
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG -g0")

if(ANDROID)
    # Only the CPU kernels are separate libraries: one per ARM feature level, and the engine loads
    # the best one the phone can run. They talk to libggml-base through its C API, so every library
    # can keep its own static C++ runtime.
    set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
    set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS ON)
    add_link_options("-Wl,-z,max-page-size=16384" "-Wl,--gc-sections" "-Wl,-s")
    add_subdirectory("${LLAMA_DIR}/ggml" ggml)
endif()

# llama.cpp and its chat-template code go inside libtinyllama.so, unseen by other libraries.
set(BUILD_SHARED_LIBS OFF)
add_subdirectory("${LLAMA_DIR}" llama EXCLUDE_FROM_ALL)

set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
if(NOT TARGET mtmd)
    add_subdirectory("${LLAMA_DIR}/tools/mtmd" mtmd EXCLUDE_FROM_ALL)  # reads photos
endif()

add_library(tinyllama_core STATIC engine.cpp embedder.cpp scorer.cpp projector.cpp)
target_include_directories(tinyllama_core PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}")
target_compile_options(tinyllama_core PRIVATE -Wall -Wextra)
target_link_libraries(tinyllama_core PRIVATE llama-common mtmd llama)

if(ANDROID)
    add_library(tinyllama SHARED jni.cpp)
    target_compile_options(tinyllama PRIVATE -Wall -Wextra -fvisibility=hidden)
    set(exports "${CMAKE_CURRENT_SOURCE_DIR}/exports.map")
    set_property(TARGET tinyllama APPEND PROPERTY LINK_DEPENDS "${exports}")
    target_link_libraries(tinyllama PRIVATE tinyllama_core llama ggml log)
    target_link_options(tinyllama PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,--version-script=${exports}")
endif()

if(TINYLLAMA_HOST_TESTS)
    set(TEST_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../test/cpp")
    add_executable(engine_test "${TEST_DIR}/engine_test.cpp" "${TEST_DIR}/tiny_model.cpp")
    target_link_libraries(engine_test PRIVATE tinyllama_core llama-common llama)
endif()
