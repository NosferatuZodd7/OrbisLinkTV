# SPDX-License-Identifier: AGPL-3.0-or-later
#
# The scenes of the themes Ember and Bloom: a library of their own, so that Remote Play does not need them nor they it.
# Included by ../CMakeLists.txt; also builds alone on this machine, for the pictures of ScreenshotTest (docs/testing.md).
cmake_minimum_required(VERSION 3.22.1)
project(orbislinktv-scenes LANGUAGES CXX)

add_library(scenes SHARED scenes-jni.cpp
	orbislink/ascii/ascii_scene.cpp orbislink/ascii/bloom.cpp orbislink/ascii/bonfire.cpp)
target_include_directories(scenes PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")
# Hidden but for the JNI entry points, the C++ library inside it (the NDK's default, c++_static) too.
set_target_properties(scenes PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON CXX_EXTENSIONS OFF
	CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN ON)
target_compile_options(scenes PRIVATE -Wall -Wextra)
if(ANDROID)
	target_link_options(scenes PRIVATE -Wl,--exclude-libs,ALL)
else()
	find_package(JNI REQUIRED)
	target_include_directories(scenes PRIVATE ${JNI_INCLUDE_DIRS})
endif()
