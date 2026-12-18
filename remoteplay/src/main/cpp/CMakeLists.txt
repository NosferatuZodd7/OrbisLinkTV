# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Builds chiaki-lib for Android without changing a line of chiaki-ng
# (ADR-0001), the way OrbisLink's cmake/ChiakiLib.cmake does: drive
# chiaki-ng's third-party/ and lib/ directly. Its top-level CMakeLists.txt is
# not used because it does add_subdirectory(android/app).
#
# Native dependencies come from pinned sources only (ADR-0004):
#   - nanopb, jerasure, gf-complete, curl: chiaki-ng's nested submodules;
#   - json-c, miniupnpc: our submodules in third-party/, no download;
#   - OpenSSL 1.1.1w and Opus 1.5.2: release tarballs checked against their SHA-256.

cmake_minimum_required(VERSION 3.22.1)
project(orbislinktv-remoteplay LANGUAGES C)

get_filename_component(REPO_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../.." ABSOLUTE)
set(CHIAKI_DIR "${REPO_ROOT}/third-party/chiaki-ng")

foreach(dep
		"${CHIAKI_DIR}/lib/CMakeLists.txt"
		"${CHIAKI_DIR}/third-party/curl/CMakeLists.txt"
		"${CHIAKI_DIR}/third-party/nanopb/CMakeLists.txt"
		"${CHIAKI_DIR}/third-party/jerasure/src/jerasure.c"
		"${CHIAKI_DIR}/third-party/gf-complete/src/gf.c"
		"${REPO_ROOT}/third-party/json-c/CMakeLists.txt"
		"${REPO_ROOT}/third-party/miniupnp/miniupnpc/CMakeLists.txt")
	if(NOT EXISTS "${dep}")
		message(FATAL_ERROR "Missing ${dep}. Run: git submodule update --init --recursive")
	endif()
endforeach()

# Same choices as chiaki-ng's android/app/build.gradle. The GUI/CLI/setsu/
# steamdeck switches only exist in chiaki-ng's top-level CMakeLists, which is
# not used here, so they are off by construction.
set(CHIAKI_ENABLE_ANDROID ON)              # holepunch uses select() instead of libevent
set(CHIAKI_IS_SWITCH OFF)
set(CHIAKI_ENABLE_TESTS OFF)
set(CHIAKI_ENABLE_STEAM_SHORTCUT OFF)
set(CHIAKI_ENABLE_FFMPEG_DECODER OFF)      # video goes to MediaCodec
set(CHIAKI_ENABLE_PI_DECODER OFF)
set(CHIAKI_LIB_ENABLE_OPUS ON)              # the microphone's encoder (opusencoder.c); console audio is decoded by MediaCodec
set(CHIAKI_LIB_ENABLE_MBEDTLS OFF)
set(CHIAKI_USE_SYSTEM_NANOPB OFF)
set(CHIAKI_USE_SYSTEM_JERASURE OFF)
set(CHIAKI_USE_SYSTEM_CURL OFF)
set(CHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT ON)
set(CHIAKI_LIB_JSONC_EXTERNAL_PROJECT ON)
set(CHIAKI_LIB_MINIUPNPC_EXTERNAL_PROJECT ON)

# The nanopb generator is a Python script (protoc comes from the host).
find_package(Python3 COMPONENTS Interpreter REQUIRED)
set(PYTHON_EXECUTABLE "${Python3_EXECUTABLE}")

##################
# OpenSSL 1.1.1w
##################
# chiaki-ng's cmake/OpenSSLExternalProject.cmake, with the GitHub release URL
# (www.openssl.org is not reachable from every build network) and imported
# static targets, so Ninja knows which step produces libcrypto.a/libssl.a.
include(ExternalProject)

if(ANDROID_ABI STREQUAL "armeabi-v7a")
	set(OPENSSL_TARGET android-arm)
elseif(ANDROID_ABI STREQUAL "arm64-v8a")
	set(OPENSSL_TARGET android-arm64)
elseif(ANDROID_ABI STREQUAL "x86_64")
	set(OPENSSL_TARGET android-x86_64)
else()
	message(FATAL_ERROR "No OpenSSL target for ANDROID_ABI '${ANDROID_ABI}'")
endif()

set(OPENSSL_INSTALL_DIR "${CMAKE_CURRENT_BINARY_DIR}/openssl")
get_filename_component(NDK_BIN_DIR "${CMAKE_C_COMPILER}" DIRECTORY)
set(OPENSSL_ENV "ANDROID_NDK_HOME=${ANDROID_NDK}" "PATH=${NDK_BIN_DIR}:$ENV{PATH}")
find_program(MAKE_EXE NAMES gmake make REQUIRED)

ExternalProject_Add(openssl-build
	URL https://github.com/openssl/openssl/releases/download/OpenSSL_1_1_1w/openssl-1.1.1w.tar.gz
	URL_HASH SHA256=cf3098950cb4d853ad95c0841f1f9c6d3dc102dccfcacd521d93925208b76ac8
	INSTALL_DIR "${OPENSSL_INSTALL_DIR}"
	CONFIGURE_COMMAND ${CMAKE_COMMAND} -E env ${OPENSSL_ENV}
		<SOURCE_DIR>/Configure --prefix=<INSTALL_DIR> no-shared
		-D__ANDROID_API__=${ANDROID_NATIVE_API_LEVEL} ${OPENSSL_TARGET}
	BUILD_COMMAND ${CMAKE_COMMAND} -E env ${OPENSSL_ENV} ${MAKE_EXE} -j2 build_libs
	INSTALL_COMMAND ${CMAKE_COMMAND} -E env ${OPENSSL_ENV} ${MAKE_EXE} install_dev
	BUILD_BYPRODUCTS <INSTALL_DIR>/lib/libcrypto.a <INSTALL_DIR>/lib/libssl.a)

# Imported targets need their include dir to exist at configure time.
file(MAKE_DIRECTORY "${OPENSSL_INSTALL_DIR}/include")
add_library(OpenSSL::Crypto STATIC IMPORTED GLOBAL)
set_target_properties(OpenSSL::Crypto PROPERTIES
	IMPORTED_LOCATION "${OPENSSL_INSTALL_DIR}/lib/libcrypto.a"
	INTERFACE_INCLUDE_DIRECTORIES "${OPENSSL_INSTALL_DIR}/include")
add_dependencies(OpenSSL::Crypto openssl-build)
add_library(OpenSSL::SSL STATIC IMPORTED GLOBAL)
set_target_properties(OpenSSL::SSL PROPERTIES
	IMPORTED_LOCATION "${OPENSSL_INSTALL_DIR}/lib/libssl.a"
	INTERFACE_INCLUDE_DIRECTORIES "${OPENSSL_INSTALL_DIR}/include"
	INTERFACE_LINK_LIBRARIES OpenSSL::Crypto)
add_dependencies(OpenSSL::SSL openssl-build)
# Name chiaki-ng's lib/CMakeLists.txt links with CHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT.
add_library(OpenSSL_Crypto ALIAS OpenSSL::Crypto)

# For curl's find_package(OpenSSL): the library does not exist until build time.
set(OPENSSL_FOUND TRUE CACHE BOOL "" FORCE)
set(OPENSSL_VERSION "1.1.1w" CACHE STRING "" FORCE)
set(OPENSSL_INCLUDE_DIR "${OPENSSL_INSTALL_DIR}/include" CACHE PATH "" FORCE)
set(OPENSSL_CRYPTO_LIBRARY "${OPENSSL_INSTALL_DIR}/lib/libcrypto.a" CACHE FILEPATH "" FORCE)
set(OPENSSL_SSL_LIBRARY "${OPENSSL_INSTALL_DIR}/lib/libssl.a" CACHE FILEPATH "" FORCE)

##################
# Opus 1.5.2
##################
# For the microphone only: chiaki's opusencoder.c makes the 10 ms, 40-byte packets its audio sender expects, which
# MediaCodec's Opus encoder (20 ms frames, API 29+) cannot. Release tarball checked against its SHA-256, as OpenSSL.
set(OPUS_VERSION "1.5.2")
set(OPUS_INSTALL_DIR "${CMAKE_CURRENT_BINARY_DIR}/opus")
ExternalProject_Add(opus-build
	URL https://github.com/xiph/opus/releases/download/v${OPUS_VERSION}/opus-${OPUS_VERSION}.tar.gz
	URL_HASH SHA256=65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1
	INSTALL_DIR "${OPUS_INSTALL_DIR}"
	CMAKE_ARGS
		-DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}
		-DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM}
		-DANDROID_ABI=${ANDROID_ABI}
		-DANDROID_PLATFORM=${ANDROID_PLATFORM}
		-DCMAKE_BUILD_TYPE=Release
		-DCMAKE_INSTALL_PREFIX=<INSTALL_DIR>
		-DCMAKE_INSTALL_LIBDIR=lib
		-DOPUS_INSTALL_PKG_CONFIG_MODULE=OFF
		-DOPUS_INSTALL_CMAKE_CONFIG_MODULE=OFF
	BUILD_BYPRODUCTS <INSTALL_DIR>/lib/libopus.a)
file(MAKE_DIRECTORY "${OPUS_INSTALL_DIR}/include")
add_library(Opus::opus STATIC IMPORTED GLOBAL)
set_target_properties(Opus::opus PROPERTIES
	IMPORTED_LOCATION "${OPUS_INSTALL_DIR}/lib/libopus.a"
	INTERFACE_INCLUDE_DIRECTORIES "${OPUS_INSTALL_DIR}/include")
add_dependencies(Opus::opus opus-build)
# What chiaki's find_package(Opus) (cmake/FindOpus.cmake) sets: found here, so it searches nothing.
list(APPEND CMAKE_MODULE_PATH "${CHIAKI_DIR}/cmake")
set(Opus_INCLUDE_DIRS "${OPUS_INSTALL_DIR}/include" CACHE PATH "" FORCE)
set(Opus_LIBRARIES Opus::opus CACHE STRING "" FORCE)

##################
# json-c, miniupnpc
##################
# chiaki-ng's own FetchContent modules, pointed at our submodules: with
# FETCHCONTENT_SOURCE_DIR_<NAME> set, FetchContent downloads nothing.
set(FETCHCONTENT_SOURCE_DIR_JSON-C "${REPO_ROOT}/third-party/json-c")
set(FETCHCONTENT_SOURCE_DIR_MINIUPNPC "${REPO_ROOT}/third-party/miniupnp")
include("${CHIAKI_DIR}/cmake/JsoncExternalProject.cmake")
include("${CHIAKI_DIR}/cmake/MiniupnpcExternalProject.cmake")

##################
# chiaki-lib
##################
add_subdirectory("${CHIAKI_DIR}/third-party" chiaki/third-party)
add_subdirectory("${CHIAKI_DIR}/lib" chiaki/lib)

##################
# JNI
##################
add_library(chiakijni SHARED chiaki-jni.c chiaki-log.c log-filter.c discovery.c registration.c
	session-jni.c video-decoder.c video-header.c audio-decoder.c mic.c)
# mediandk: MediaCodec; android: ANativeWindow. PCM goes to an AudioTrack over JNI.
target_link_libraries(chiakijni PRIVATE chiaki-lib log mediandk android)
# Export only the JNI entry points (JNIEXPORT): not our own helpers (hidden by
# default) nor OpenSSL/curl/chiaki symbols (--exclude-libs).
set_target_properties(chiakijni PROPERTIES C_VISIBILITY_PRESET hidden)
# VERBOSE/DEBUG chiaki logs only in Debug builds; any other build type is a release.
target_compile_definitions(chiakijni PRIVATE $<$<CONFIG:Debug>:OLTV_DEBUG_LOG>)
target_link_options(chiakijni PRIVATE -Wl,--exclude-libs,ALL)
