cmake_minimum_required(VERSION 3.22.1)
project(voxmorph_audio LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)
find_library(android-lib android)

add_library(voxmorph_audio SHARED
    AudioEngine.cpp
    NativeBridge.cpp
)

target_include_directories(voxmorph_audio PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_compile_options(voxmorph_audio PRIVATE
    -O3
    -ffast-math
    -fno-exceptions
    -fno-rtti
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_libraries(voxmorph_audio
    oboe::oboe
    ${log-lib}
    ${android-lib}
)
