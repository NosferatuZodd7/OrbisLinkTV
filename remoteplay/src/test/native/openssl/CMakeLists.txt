# SPDX-License-Identifier: AGPL-3.0-or-later
#
# The APK's OpenSSL (../../../main/cpp/openssl.cmake: same tarball, SHA-256 and options) for this machine, to run
# chiaki-lib's tests and ours with: cmake -S . -B <build> && cmake --build <build>, then give chiaki-ng's CMake
# -DOPENSSL_ROOT_DIR=<build>/openssl -DOPENSSL_USE_STATIC_LIBS=TRUE.
cmake_minimum_required(VERSION 3.22)
project(orbislinktv-host-openssl LANGUAGES C)

include("${CMAKE_CURRENT_SOURCE_DIR}/../../../main/cpp/openssl.cmake")
oltv_add_openssl("${CMAKE_CURRENT_BINARY_DIR}/openssl" "linux-x86_64" "CC=${CMAKE_C_COMPILER}")
