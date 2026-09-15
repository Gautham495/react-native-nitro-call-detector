project(NitroCallDetector)
cmake_minimum_required(VERSION 3.9.0)

set(PACKAGE_NAME NitroCallDetector)
set(CMAKE_VERBOSE_MAKEFILE ON)
set(CMAKE_CXX_STANDARD 20)

# Define C++ library and add all sources
add_library(${PACKAGE_NAME} SHARED src/main/cpp/cpp-adapter.cpp)

# Add Nitrogen specs :)
# Note: the file on disk is lowercase (nitrogen generates it that way from
# the module name), but the library it wires up is `NitroCallDetector`
# (matching `androidCxxLibName` in nitro.json).
include(${CMAKE_SOURCE_DIR}/../nitrogen/generated/android/nitrocalldetector+autolinking.cmake)

# Set up local includes
include_directories("src/main/cpp" "../cpp")

find_library(LOG_LIB log)

# Link all libraries together
target_link_libraries(
        ${PACKAGE_NAME}
        ${LOG_LIB}
        android
)