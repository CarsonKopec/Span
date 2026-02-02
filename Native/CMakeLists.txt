cmake_minimum_required(VERSION 3.20)
project(DxgiNvencCapture LANGUAGES CXX)

# ---- C++ standard ----
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ---- Find Java JNI ----
find_package(Java REQUIRED)
find_package(JNI REQUIRED)
message(STATUS "JNI Include dirs: ${JNI_INCLUDE_DIRS}")

set(NVENC_INCLUDE "C:/Program Files/NVIDASDKS/Video_Codec_SDK_13.0.37/Interface")
set(NVENC_LIB "C:/Program Files/NVIDASDKS/Video_Codec_SDK_13.0.37/Lib/win/x64/nvencodeapi.lib")

# ---- Include directories ----
include_directories(
    ${NVENC_INCLUDE}
    ${JNI_INCLUDE_DIRS}
    ${JNI_INCLUDE_DIRS}/win32
    ${CMAKE_CURRENT_SOURCE_DIR}/include
)

# ---- Source files ----
file(GLOB_RECURSE SOURCES "${CMAKE_CURRENT_SOURCE_DIR}/src/*.cpp")

# ---- Add shared library ----
add_library(DxgiNvencCapture SHARED ${SOURCES})




# ---- Link Windows APIs ----
target_link_libraries(DxgiNvencCapture
    d3d11
    dxgi
    dxguid
    dxcompiler
    ${NVENC_LIB}
)

# ---- Output DLL in resources folder ----
set_target_properties(DxgiNvencCapture PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}/resources"
)
