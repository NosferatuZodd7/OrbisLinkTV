# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Host tests of :remoteplay's native code (docs/testing.md). The log filter, the
# video header store and the microphone's frame need nothing; discovery needs a
# host build of chiaki-lib, given as -DCHIAKI_BUILD_DIR=<chiaki-ng build tree>
# (CI's chiaki-unit job has one).
cmake_minimum_required(VERSION 3.22)
project(orbislinktv-remoteplay-hosttests LANGUAGES C)
enable_testing()

set(CPP_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp")
set(CMAKE_C_STANDARD 11)
add_compile_options(-Wall -Wextra -Werror)
add_compile_definitions(_GNU_SOURCE)
find_package(Threads REQUIRED)

add_executable(log_filter_test log_filter_test.c "${CPP_DIR}/log-filter.c")
target_link_libraries(log_filter_test PRIVATE Threads::Threads)
# The test reads the source to reject glibc-only regex escapes (\b, \w, ...), which
# are literals on Android's bionic (BSD-derived) regex and would silently not match.
target_compile_definitions(log_filter_test PRIVATE LOG_FILTER_SRC="${CPP_DIR}/log-filter.c")
add_test(NAME log_filter_test COMMAND log_filter_test)

add_executable(video_header_test video_header_test.c "${CPP_DIR}/video-header.c")
add_test(NAME video_header_test COMMAND video_header_test)

add_executable(mic_test mic_test.c "${CPP_DIR}/mic.c")
add_test(NAME mic_test COMMAND mic_test)

if(CHIAKI_BUILD_DIR)
	set(CHIAKI_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third-party/chiaki-ng")
	find_package(OpenSSL REQUIRED)
	find_package(ZLIB REQUIRED)
	foreach(test discovery registration)
		add_executable(${test}_test ${test}_test.c "${CPP_DIR}/${test}.c" "${CPP_DIR}/log-filter.c")
		# chiaki-lib from the host build links system json-c, miniupnpc and libevent (CI installs them).
		# The generated config.h comes first, as in chiaki's own lib/CMakeLists.txt.
		target_include_directories(${test}_test PRIVATE "${CHIAKI_BUILD_DIR}/lib/include" "${CHIAKI_DIR}/lib/include")
		target_link_libraries(${test}_test PRIVATE
			"${CHIAKI_BUILD_DIR}/lib/libchiaki.a"
			"${CHIAKI_BUILD_DIR}/third-party/nanopb/libprotobuf-nanopb.a"
			"${CHIAKI_BUILD_DIR}/third-party/libjerasure.a"
			"${CHIAKI_BUILD_DIR}/third-party/libgf_complete.a"
			"${CHIAKI_BUILD_DIR}/third-party/curl/lib/libcurl.a"
			OpenSSL::SSL OpenSSL::Crypto ZLIB::ZLIB json-c miniupnpc event Threads::Threads m)
		add_test(NAME ${test}_test COMMAND ${test}_test)
	endforeach()
	# Both bind UDP 9295/9302 or 9303+: never at the same time.
	set_tests_properties(registration_test PROPERTIES RUN_SERIAL TRUE)
endif()
