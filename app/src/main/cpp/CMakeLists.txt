# CMakeLists.txt — Rakan Studio native 3D engine (Android NDK build)
cmake_minimum_required(VERSION 3.22)
project(rakan3d LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ---- draco (mesh compression) ----
set(DRACO_TESTS OFF CACHE BOOL "" FORCE)
set(DRACO_JS_GLUE OFF CACHE BOOL "" FORCE)
set(DRACO_TRANSCODER_SUPPORTED OFF CACHE BOOL "" FORCE)
set(DRACO_PREDICTIVE_EDGEBREAKER_SUPPORTED ON CACHE BOOL "" FORCE)
add_subdirectory(third_party/draco EXCLUDE_FROM_ALL)

# ---- engine library ----
add_library(rakan3d SHARED
    core/mini_json.cpp
    core/glb_loader.cpp
    core/animator.cpp
    core/ik.cpp
    core/physics.cpp
    core/engine.cpp
    render/renderer.cpp
    jni_bridge.cpp
)

target_include_directories(rakan3d PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/core
    ${CMAKE_CURRENT_SOURCE_DIR}/render
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/draco/src
    ${CMAKE_BINARY_DIR}   # draco يولّد draco/draco_features.h هنا
)

target_compile_definitions(rakan3d PRIVATE RAKAN_HAS_DRACO)

target_compile_options(rakan3d PRIVATE
    -O2
    -fvisibility=hidden
    -Wall
    -Wno-unused-parameter
)

# draco exposes the "draco::draco" alias (→ draco_static in this configuration)
target_link_libraries(rakan3d PRIVATE
    draco::draco
    android
    GLESv3
    EGL
    log
)
