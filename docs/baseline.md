# Baseline — Sprint 0

Record of the build/test status **before** any change. Date: 2026-12-06.

## Environment

| Item | Value |
|---|---|
| Machine | Linux x86_64 cloud container, 4 vCPU, 15 GB RAM (Ubuntu 24.04) |
| JDK | OpenJDK 21.0.13 |
| GCC / CMake / Ninja (host) | 13.3.0 / 3.28.3 / system |
| Android SDK | `/opt/android-sdk`: cmdline-tools 17093898, platform-tools, `platforms;android-35`, `build-tools;35.0.0` |
| Android NDK | 28.2.13676358 (the version chiaki-ng Android requires) |
| CMake (SDK) | 3.22.1 (the version chiaki-ng Android requires) |
| Network | proxy with allowlist; `dl.google.com` added in this session (approved by the user). Maven Central answers 429 to many parallel connections → Gradle with `--max-workers=1` and retries. |
| Target hardware | **not available**: no computer/ADB connected to the session; Xiaomi box and PS5 not accessible |

## Repositories

| Repo | Branch | Commit | Notes |
|---|---|---|---|
| `NosferatuZodd7/OrbisLinkTV` | `claude/serene-lamport-2cajw9` (= `main`) | `a41ea36` "Initial commit" | only `README.md`; **private repository**, no declared license |
| `NosferatuZodd7/OrbisLink` | `claude/serene-lamport-2cajw9` (= local `main`) | `919685e` | public, AGPL-3.0; latest stable `v1.4.3`, latest dev `v1.4.4-dev.148` |
| `streetpea/chiaki-ng` (submodule of OrbisLink) | detached | `a9a2805` (`v1.10.0-85-ga9a2805`) | nested submodules: oboe, nanopb, jerasure, gf-complete, curl, munit, borealis, cpp-steam-tools |

No uncommitted local changes in any of the repos at the start. No LFS. Tags in the local clone: none (shallow clone).

## 1. OrbisLink — CI job `linux` (`.github/workflows/ci.yml`)

Reproduces the "Linux (GCC)" job (no Qt GUI — the CI also has a separate GUI job, not reproduced).

```sh
git submodule update --init --recursive --depth 1     # CI uses submodules: recursive
apt-get install -y cmake ninja-build libcurl4-openssl-dev libopus-dev libjson-c-dev \
  libminiupnpc-dev libevent-dev libssl-dev libavcodec-dev libavutil-dev libavformat-dev \
  protobuf-compiler python3-protobuf
cmake -S . -B build -G Ninja -DCMAKE_BUILD_TYPE=RelWithDebInfo \
  -DORBISLINK_WARNINGS_AS_ERRORS=ON -DORBISLINK_ENABLE_STREAM=ON
cmake --build build -j3
ctest --test-dir build --output-on-failure
```

| Step | Result |
|---|---|
| Configure (without nested submodules) | ❌ `third-party/chiaki-ng/third-party/nanopb does not contain a CMakeLists.txt` — environment failure (`--recursive` was missing), not a code failure |
| Configure (with submodules) | ✅ — Qt 6 absent → core + CLI only (behaviour expected by CMake) |
| Build | ✅ 186 targets, 1m05s; `liborbislink_stream.a` generated (Remote Play compiled) |
| Tests | ✅ **27/27** (includes `integration_mock_console`, 10.5 s) |

Not reproduced: job `linux-gui` (Qt 6 + screenshots), Windows jobs, `scripts/check-*.py`.

## 2. chiaki-ng — Android app (`third-party/chiaki-ng/android`)

Built in a scratch copy (so as not to dirty the OrbisLink submodule).

```sh
echo "sdk.dir=/opt/android-sdk" > local.properties
./gradlew --no-daemon --max-workers=1 assembleDebug
```

| Step | Result |
|---|---|
| Attempt 1 (`--max-workers=2`) | ❌ `429 Too Many Requests` from Maven Central through the proxy (network, not code) |
| Attempt 2 (`--max-workers=1`, retries) | ❌ Gradle dependencies resolved; the native configure fails: `downloading 'https://github.com/json-c/json-c/archive/…' failed … 403` — the proxy blocks `codeload.github.com`, and `www.openssl.org` does not respond |
| Attempt 3 (local native sources, see below) | ✅ **BUILD SUCCESSFUL**. `app-debug.apk` of 31.6 MB with `libchiaki-jni.so`, `liboboe.so` and `libc++_shared.so` for `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64`. 2824 compiler warnings, almost all from third-party dependencies |
| ELF alignment (arm64) | ✅ all `LOAD` segments at `0x4000` (16 KB) — `llvm-readelf -lW` |
| `./gradlew testDebugUnitTest` | ✅ **16/16** (MacAddressJsonTest 3, MacAddressTest 9, ControllerStateTest 4) |
| `./gradlew lintDebug` | ✅ 0 errors, 152 warnings. Most frequent: VectorRaster 42, GradleDependency 36, VectorPath 18, ContentDescription 15 |
| Native tests (`chiaki-unit`, munit) | not run. They are disabled in the Android build (`-DCHIAKI_ENABLE_TESTS=OFF`) and there is no upstream CI that runs them (`docs/testing.md` §1) |
| Instrumented tests / device | do not exist (`androidTest` empty) and there is no device |

**Environment deviation (only in the scratch copy, never in the submodule):**

- The URLs of the 3 ExternalProjects were pointed to local files:
  - OpenSSL 1.1.1w: official tarball downloaded from the release asset on GitHub. The `sha256` (`cf309895…76ac8`) is **identical** to chiaki-ng's `URL_HASH`, which was kept active.
  - json-c `json-c-0.17-20230812` and miniupnp `miniupnpc_2_2_8`: obtained with `git clone --branch <tag>` + `git archive`. The originals have no hash to compare against.
- Conclusion: the chiaki-ng Android build **works** with NDK 28.2. For reproducible builds, OrbisLinkTV must not depend on downloads without a hash in the configure step (ADR-0004).

## 3. OrbisLinkTV

Nothing to build (empty repo). No tests, lint or CI.

## 4. OrbisLinkTV — baseline before the session work (2026-12-11)

Fresh container (the earlier one's SDK was gone), branch `claude/nova-ecosystem-master-plan-9dn2dn` at `b9186ed`, clean tree.

| Item | Value |
|---|---|
| Machine | Linux x86_64 container, 4 vCPU shared with three other agents |
| JDK | OpenJDK 21.0.13 |
| Android SDK | `/opt/android-sdk` installed here: cmdline-tools 17093898, `platforms;android-37.1`, `build-tools;37.0.0`, `platform-tools`, `ndk;28.2.13676358`, `cmake;3.22.1`; licences accepted; `local.properties` (gitignored) points at it |
| Host packages | `protobuf-compiler`, `libjson-c-dev`, `libminiupnpc-dev`, `libevent-dev`, `libopus-dev`, `zlib1g-dev`, `libssl-dev` (apt) |
| Submodules | as CI: `git submodule update --init --depth 1`, then chiaki-ng's `nanopb curl jerasure gf-complete test/munit` |

| Command | Result |
|---|---|
| `./gradlew --no-daemon --max-workers=1 assembleDebug testDebugUnitTest lintDebug`, first attempt | ❌ environment: Maven Central answered `429 Too Many Requests` while resolving the Gradle plugins (shared egress) |
| same, with `-Dorg.gradle.internal.repository.max.tentatives=12 -Dorg.gradle.internal.repository.initial.backoff=2000` | ✅ BUILD SUCCESSFUL in 8m44s (native already built by an earlier interrupted run; a cold native build of the three ABIs takes about 15 min here) |
| JVM tests | ✅ `:app` 40/40, `:remoteplay` 39/39 |
| Lint | `:app` 0 errors, 2 warnings (`MissingApplicationIcon`, `VectorRaster` on the banner: waiting for design); `:remoteplay` no issues |
| `chiaki-unit` (host, as CI) | ✅ 110/110 munit tests (GCC 13.3, system OpenSSL 3) |
| `remoteplay/src/test/native` host tests (as CI) | ✅ 3/3 (`log_filter_test`, `discovery_test`, `registration_test`) |
| Device / console | not available: nothing here is hardware-validated |

`repo.gradle.org` is refused by the proxy (403); the build does not need it.
