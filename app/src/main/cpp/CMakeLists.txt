cmake_minimum_required(VERSION 3.22.1)
project(offline_voice LANGUAGES C CXX)

include(FetchContent)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)

# Use the baseline architecture for each Android ABI.
set(GGML_AVX OFF CACHE BOOL "" FORCE)
set(GGML_AVX2 OFF CACHE BOOL "" FORCE)
set(GGML_BMI2 OFF CACHE BOOL "" FORCE)
set(GGML_FMA OFF CACHE BOOL "" FORCE)
set(GGML_F16C OFF CACHE BOOL "" FORCE)
set(GGML_ARM_ARCH "armv8-a" CACHE STRING "" FORCE)

# Keep local user and checkout paths out of diagnostics embedded by __FILE__.
# Apply this before fetching whisper.cpp so its targets inherit the options.
add_compile_options(
    "-ffile-prefix-map=${CMAKE_CURRENT_BINARY_DIR}=.native-build"
    "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=app/src/main/cpp")

FetchContent_Declare(whisper_vendor
    URL "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/whisper.cpp-2eeeba56.zip"
    URL_HASH SHA256=6a27142a484c66655fa619d211487cfa469e8344a8f159eaa1ae74cdc17d7eaa)
FetchContent_MakeAvailable(whisper_vendor)

add_library(offline_whisper SHARED whisper_jni.cpp transcribe.cpp)
target_compile_features(offline_whisper PRIVATE cxx_std_17)
target_link_libraries(offline_whisper PRIVATE whisper android)
target_link_options(offline_whisper PRIVATE "-Wl,--exclude-libs,ALL")
