# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Host tests of :remoteplay's native code (docs/testing.md). The log filter, the
# video header store and the microphone's frame need nothing; the others need a
# host build of chiaki-lib, given as -DCHIAKI_BUILD_DIR=<chiaki-ng build tree>
# (CI's chiaki-unit job has one), linked to the OpenSSL that openssl/ builds.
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
	include("${CPP_DIR}/openssl.cmake")
	# The very OpenSSL chiaki-lib was built with, whatever it is: openssl_test fails when it is not the pinned one.
	load_cache("${CHIAKI_BUILD_DIR}" READ_WITH_PREFIX CHIAKI_ OPENSSL_INCLUDE_DIR OPENSSL_CRYPTO_LIBRARY OPENSSL_SSL_LIBRARY)
	find_package(ZLIB REQUIRED)
	add_executable(discovery_test discovery_test.c "${CPP_DIR}/discovery.c" "${CPP_DIR}/log-filter.c")
	add_executable(registration_test registration_test.c "${CPP_DIR}/registration.c" "${CPP_DIR}/log-filter.c")
	add_executable(session_refusal_test session_refusal_test.c "${CPP_DIR}/registration.c")
	add_executable(openssl_test openssl_test.c)
	# Our decoders and session-jni.c (included by its test) on a made-up MediaCodec and JNI (fake/).
	add_executable(video_decoder_test video_decoder_test.c fake/fake_codec.c "${CPP_DIR}/video-decoder.c" "${CPP_DIR}/video-header.c")
	add_executable(audio_decoder_test audio_decoder_test.c fake/fake_codec.c "${CPP_DIR}/audio-decoder.c")
	add_executable(session_jni_test session_jni_test.c fake/fake_codec.c "${CPP_DIR}/video-decoder.c" "${CPP_DIR}/video-header.c"
		"${CPP_DIR}/audio-decoder.c" "${CPP_DIR}/mic.c" "${CPP_DIR}/registration.c" "${CPP_DIR}/log-filter.c")
	foreach(test video_decoder audio_decoder session_jni)
		target_include_directories(${test}_test PRIVATE fake)
	endforeach()
	target_link_options(audio_decoder_test PRIVATE -Wl,--wrap=chiaki_time_now_monotonic_us)
	target_link_options(session_jni_test PRIVATE -Wl,--wrap=chiaki_time_now_monotonic_us
		-Wl,--wrap=stream_connection_send_idr_request,--wrap=stream_connection_send_corrupt_frame)
	foreach(test discovery registration session_refusal openssl video_decoder audio_decoder session_jni)
		# chiaki-lib from the host build links system json-c, miniupnpc and libevent (CI installs them).
		# The generated config.h comes first, as in chiaki's own lib/CMakeLists.txt.
		target_include_directories(${test}_test PRIVATE "${CHIAKI_BUILD_DIR}/lib/include" "${CHIAKI_DIR}/lib/include")
		target_link_libraries(${test}_test PRIVATE
			"${CHIAKI_BUILD_DIR}/lib/libchiaki.a"
			"${CHIAKI_BUILD_DIR}/third-party/nanopb/libprotobuf-nanopb.a"
			"${CHIAKI_BUILD_DIR}/third-party/libjerasure.a"
			"${CHIAKI_BUILD_DIR}/third-party/libgf_complete.a"
			"${CHIAKI_BUILD_DIR}/third-party/curl/lib/libcurl.a"
			"${CHIAKI_OPENSSL_SSL_LIBRARY}" "${CHIAKI_OPENSSL_CRYPTO_LIBRARY}" ZLIB::ZLIB json-c miniupnpc event Threads::Threads m ${CMAKE_DL_LIBS})
		add_test(NAME ${test}_test COMMAND ${test}_test)
	endforeach()
	# They bind chiaki's fixed ports: never at the same time.
	set_tests_properties(registration_test session_refusal_test openssl_test PROPERTIES RUN_SERIAL TRUE)

	target_include_directories(openssl_test PRIVATE "${CHIAKI_OPENSSL_INCLUDE_DIR}")
	# What chiaki-lib says to the console in the stream, to answer it (its own headers: not checked with our warnings).
	target_include_directories(openssl_test SYSTEM PRIVATE "${CHIAKI_BUILD_DIR}/lib/protobuf" "${CHIAKI_DIR}/lib/src"
		"${CHIAKI_DIR}/third-party/nanopb")
	target_compile_definitions(openssl_test PRIVATE OPENSSL_SUPPRESS_DEPRECATED PB_C99_STATIC_ASSERT
		OLTV_OPENSSL_VERSION="${OLTV_OPENSSL_VERSION}" OLTV_VECTORS="${CMAKE_CURRENT_SOURCE_DIR}/openssl-1.1.1w.txt")
	target_link_options(openssl_test PRIVATE -Wl,--wrap=chiaki_random_bytes_crypt,--wrap=chiaki_random_32
		-Wl,--wrap=EC_KEY_generate_key,--wrap=chiaki_senkusha_run)
endif()
