# SPDX-License-Identifier: AGPL-3.0-or-later
#
# The one place that says which OpenSSL the app has and how it is built. The APK takes it from here (CMakeLists.txt),
# and so do the host tests in CI (../../test/native/openssl), which fail when another one is linked (openssl_test).
# ui/about/Credits.kt shows the version; CreditsTest compares the two.
#
# 3.5 is the LTS branch supported until 2030-04-08. The SHA-256 is the one published next to the tarball, at
# https://github.com/openssl/openssl/releases/tag/openssl-3.5.10.
set(OLTV_OPENSSL_VERSION "3.5.10")
set(OLTV_OPENSSL_SHA256 809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03)

# What nobody uses here stays out: chiaki needs AES, SHA-2, HMAC, secp256k1 and random; its curl (only for the PSN
# connection the app does not offer) needs TLS and X.509. OpenSSL 3 links every algorithm it was built with, used or not.
set(OLTV_OPENSSL_OPTIONS no-shared no-tests no-apps no-docs
	no-engine no-module no-legacy                       # nothing loaded from outside, no legacy algorithms
	no-dtls no-quic no-psk no-srp no-cmp no-cms no-ts   # protocols
	no-ml-dsa no-ml-kem no-slh-dsa no-argon2 no-scrypt  # post-quantum keys and password hashes
	no-aria no-bf no-blake2 no-camellia no-cast no-ec2m no-idea no-rc2 no-rc4 no-rmd160 no-seed no-sm2 no-sm3 no-sm4
	no-whirlpool)                                       # ciphers, hashes and curves

include(ExternalProject)

# Builds it as the target openssl-build, static, into install_dir. env: "NAME=value" pairs for Configure and make.
function(oltv_add_openssl install_dir configure_target env)
	find_program(MAKE_EXE NAMES gmake make REQUIRED)
	ExternalProject_Add(openssl-build
		URL https://github.com/openssl/openssl/releases/download/openssl-${OLTV_OPENSSL_VERSION}/openssl-${OLTV_OPENSSL_VERSION}.tar.gz
		URL_HASH SHA256=${OLTV_OPENSSL_SHA256}
		INSTALL_DIR "${install_dir}"
		# --libdir: some targets would install to lib64.
		CONFIGURE_COMMAND ${CMAKE_COMMAND} -E env ${env}
			<SOURCE_DIR>/Configure --prefix=<INSTALL_DIR> --libdir=lib ${OLTV_OPENSSL_OPTIONS} ${configure_target}
		BUILD_COMMAND ${CMAKE_COMMAND} -E env ${env} ${MAKE_EXE} -j2 build_libs
		INSTALL_COMMAND ${CMAKE_COMMAND} -E env ${env} ${MAKE_EXE} install_dev
		BUILD_BYPRODUCTS <INSTALL_DIR>/lib/libcrypto.a <INSTALL_DIR>/lib/libssl.a)
endfunction()
