cmake_minimum_required(VERSION 3.22)
project(tinysd LANGUAGES C CXX)

set(SD_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../stable-diffusion.cpp")
if(NOT EXISTS "${SD_DIR}/ggml/CMakeLists.txt")
    message(FATAL_ERROR "Missing image engine. Run git submodule update --init app/src/main/cpp/stable-diffusion.cpp, then git -C app/src/main/cpp/stable-diffusion.cpp submodule update --init ggml")
endif()

# Keep the diffusion runtime self-contained.
# Experimental GPU builds use the same pinned engine and keep CPU available.
# Vulkan headers (including vulkan.hpp), SPIRV-Headers and host glslc are
# supplied by the caller's Vulkan SDK. Never silently publish an untested GPU build.
option(TINY_IMAGE_VULKAN "Build the experimental Vulkan image backend" OFF)
set(SD_VULKAN ${TINY_IMAGE_VULKAN} CACHE BOOL "" FORCE)
set(GGML_VULKAN ${TINY_IMAGE_VULKAN} CACHE BOOL "" FORCE)
# In particular, never bind to the GGML
# version shipped by the existing chat AAR. Never optimize for the build host.
# Each optimized model translation unit can consume several hundred MiB.
set_property(GLOBAL APPEND PROPERTY JOB_POOLS tinysd_compile=4)
set(CMAKE_JOB_POOL_COMPILE tinysd_compile)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
foreach(opt SD_BUILD_EXAMPLES SD_BUILD_SHARED_LIBS SD_BUILD_SHARED_GGML_LIB SD_OPENSSL
            SD_WEBP SD_WEBM GGML_NATIVE GGML_OPENMP GGML_LLAMAFILE GGML_CPU_KLEIDIAI
            GGML_METAL GGML_ACCELERATE GGML_BLAS GGML_CCACHE)
    set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()
set(GGML_CPU_ARM_ARCH "armv8-a" CACHE STRING "" FORCE)

# Run CPU inference with optimizations even in debug APKs. Retain normal
# debug symbols and build flags for our own JNI translation unit.
function(add_image_engine)
    set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG -g0")
    set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG -g0")
    add_subdirectory("${SD_DIR}" sd EXCLUDE_FROM_ALL)
endfunction()
add_image_engine()

add_library(tinysd SHARED sd_bridge.cpp)
target_compile_features(tinysd PRIVATE cxx_std_17)
if(TINY_IMAGE_VULKAN)
    find_package(SPIRV-Headers CONFIG REQUIRED)
    target_link_libraries(ggml-vulkan PRIVATE SPIRV-Headers::SPIRV-Headers)
    # Do not auto-probe Vulkan as a side effect of enumerating CPU devices.
    # Explicit native GPU sessions register it only while they own the engine.
    set_property(SOURCE "${SD_DIR}/ggml/src/ggml-backend-reg.cpp" TARGET_DIRECTORY ggml
        APPEND PROPERTY COMPILE_OPTIONS "-UGGML_USE_VULKAN")
    target_compile_definitions(tinysd PRIVATE TINY_IMAGE_VULKAN=1)
endif()
target_include_directories(tinysd PRIVATE "${SD_DIR}/include")
target_compile_options(tinysd PRIVATE -fvisibility=hidden -fvisibility-inlines-hidden -Wall -Wextra)
target_link_libraries(tinysd PRIVATE stable-diffusion ggml z)
set(exports "${CMAKE_CURRENT_SOURCE_DIR}/exports.map")
set_property(TARGET tinysd APPEND PROPERTY LINK_DEPENDS "${exports}")
target_link_options(tinysd PRIVATE
    "-Wl,--exclude-libs,ALL" "-Wl,--version-script=${exports}" "-Wl,-z,max-page-size=16384")
