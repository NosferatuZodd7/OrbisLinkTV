# Test strategy — OrbisLink TV (proposal, Sprint 0)

Author: Agent D (QA / Test Automation). Date: 2026-12-06.
Status: **proposal**. Inventory made by code reading only; nothing was built or run by this
agent (the OrbisLink build/ctest results are in `docs/baseline.md`). The modules cited
(`:app`, `:remoteplay`, `:updater`) and the contracts (`RemotePlayRepository`, `UpdateRepository`,
`ApkInstaller`, `VerifiedApk`) are the ones proposed in `docs/architecture.md` §2 and §4 — if they change, this
document follows.

References (read-only):

- `OR` = the OrbisLink repository root (Qt/C++ desktop app).
- `CK` = `third-party/chiaki-ng` of the OrbisLink repository (submodule).

---

## 1. Inventory

### 1.1 OrbisLink (desktop) — framework and execution

| Item | Where | Notes |
|---|---|---|
| Framework | `OR/tests/test_support.h` | Own harness with no dependencies: `ORBISLINK_TEST` (l. 83), `CHECK` (l. 88), `CHECK_EQ` (l. 95), `TEST_MAIN` (l. 108). Log silenced unless `ORBISLINK_TEST_VERBOSE=1` (l. 53-55). |
| CTest registration | `OR/tests/CMakeLists.txt` | One executable per suite. 20 base suites (l. 2-23, cycle l. 127-132), 3 stream ones only with `ORBISLINK_ENABLE_STREAM` (l. 26-35), `test_fpkg`/`test_targz` only with OpenSSL (l. 38-49), 7 conditioned on Qt/store (l. 51-125), Python integration (l. 134-142, timeout 180 s). |
| Count | — | 32 `test_*.cpp` files; up to 33 CTest entries depending on the options. `docs/status.md:188` says "28 suites" (outdated). Without Qt: 27/27 (see `docs/baseline.md` §1). |
| Integration | `OR/tests/integration/run_integration.py` | Launches `mock_console.py` with free ports (l. 100-116) and drives `orbislink-cli`: services, inspect, direct install, FTP put/get/mv/rm, connection drops. **Does not touch Remote Play.** |
| GUI smoke | `OR/scripts/screenshots.sh`, `OR/scripts/gui-selftest.sh` | Xvfb + mock; takes PNGs but **does not compare with a baseline** — only fails if the window does not open (header l. 1-9). |
| Static checks | `OR/scripts/check-qml.py`, `check-win32-names.py`, `check-workflows.py` | Called in `ci.yml:49-60`. |

CI (`OR/.github/workflows/ci.yml`, 530 lines):

| Job | Trigger | Does |
|---|---|---|
| `linux` (l. 23-68) | all pushes/PRs | configure with `-DORBISLINK_WARNINGS_AS_ERRORS=ON -DORBISLINK_ENABLE_STREAM=ON` (l. 42), build, static checks, **guard: fails if `liborbislink_stream.a` does not exist** (l. 61-66, "otherwise the stream tests would silently disappear"), `ctest --output-on-failure` (l. 68). |
| `linux-gui` (l. 70-105) | all | Qt 6 build, screenshots against the mock, drag-and-drop selftest, PNG upload as an artifact. |
| `windows-gui`, `windows` mingw+Wine, `windows-msvc` | PR / manual / cron only (`if: github.event_name != 'push'`, l. 124, 465, 514) | build + tests under Wine (`scripts/test-windows-wine.sh`) / MSVC + ctest (l. 530). |

Release (`OR/.github/workflows/release.yml`): a push to the `beta` branch publishes prerelease `vX.Y.Z-dev.N`
(l. 8-14, 24, 95); each file gets `<file>.sha256` (l. 609-614) and the notes get a
`### SHA-256` section (l. 770-777). This is the contract that `test_update.cpp` tests.

### 1.2 OrbisLink — what each suite covers and relevance to the TV

| Suite | Covers | TV relevance |
|---|---|---|
| `tests/test_update.cpp` (294 l.) | SHA-256 against NIST vectors (l. 13-30) and missing file ≠ empty hash (l. 32-47); version parsing with/without `v` (l. 49-71); semver ordering with numeric prerelease (l. 73-88); unreadable version never wins (l. 90-96); GitHub response parsing, draft ignored, choice of the asset and of the file's own `.sha256` (l. 143-202); Stable channel ignores prereleases (l. 204-219); does not offer the installed one nor downgrade (l. 221-236); Stable warns of a more recent beta (l. 238-254); unreadable response does not invent releases (l. 256-263); release without a platform asset (l. 265-273); badly configured repository (l. 275-284); channel by name (l. 286-292). | **High** — cases to port to Kotlin (§3). |
| `tests/test_stream_discovery.cpp` (211 l.) | UDP `FakeConsole` on 127.0.0.1 port 0 (l. 22-101); PS4 ready/standby responses (l. 103-123); state, name, id, version, game, port, target (l. 127-146); standby (l. 148-158); `SRCH` request with protocol version (l. 160-170); nobody answers → nothing invented (l. 172-183); `peek` does not touch the trace (l. 185-202); wakeup without a credential refuses (l. 204-209). | **High** — fixtures and parsing cases. |
| `tests/test_stream_credentials.cpp` (261 l.) | hex round trip and rejection (l. 39-58); 8-byte base64 Account ID (l. 60-79); save/read, PS5 saved without a flag is still PS5 (l. 99-117); several consoles, re-registration replaces, forget, one account per registration, wakeup credential, corrupted file does not bring down the app (l. 119-261). | **High** — same semantics in the TV's encrypted storage. |
| `tests/test_account_id.cpp` (120 l.) | Account ID in hex/decimal/base64, **little-endian order** (header l. 1-8, cases l. 14-120). | **High** — registration on the TV asks for the Account ID. |
| `tests/test_settings.cpp` (528 l.) | out-of-range stream settings corrected (l. 84-96) and valid ones (l. 98-109); Stable channel by default once (l. 42); logs without sensitive data (l. 139-152). | **Medium/high** — settings validation and log redaction. |
| `tests/test_console_locator.cpp` (77 l.) | console that changed IP found by host-id/MAC, never by guess (l. 35-77). | **Medium** — reconnection after DHCP. |
| `tests/test_keyboard_map.cpp` (93 l.) | Qt keys → chiaki buttons, swap on conflict, reserved keys (l. 14-93). | **Medium** — the concept (keys reserved to leave the stream, remap without duplicates), not the code. |
| `tests/test_pcm_convert.cpp`, `test_pcm_queue.cpp` | 48 kHz conversion, queue that counts what goes in and out. | **Low/medium** — the "account for in/out" idea is useful for diagnosing audio on Android. |
| Remaining (pkg, FTP, store, saves, cheats, payload, install queue, fpkg, targz, http server, rpi, library, shelf, organizer, backdrop, sfo, json) | Features outside the TV's scope. | None. |

Known OrbisLink gaps that the TV must not inherit:

- `docs/status.md:208` — there is no session test with synthetic video ("a test that does not need a console is missing").
- The download + SHA-256 verification of the update lives in the Qt controller (`src/orbislink/qt/app_controller.cpp:3830-3905`) and **has no unit test**; only `parseReleases`/`pick` are tested.
- Without a published SHA, the desktop installs anyway, only with a warning (`app_controller.cpp:3897-3902`).
- The HTTP branches of `UpdateChecker::check()` (no network, 404, 403/429, 5xx — `src/orbislink/update/update_checker.cpp:208-234`) have no test (they need network).
- Screenshots without a baseline comparison.

Patterns worth copying:

- Local fake servers on port 0, with no external network (`test_stream_discovery.cpp:32-49`).
- Guard against native tests silently disappearing (`ci.yml:61-66`).
- A comment on each test saying **why** (the real symptom it prevents).
- A status legend that distinguishes "tested against mock" from "confirmed on a real console" (`docs/status.md:8-13`, `README.md:27-32`) and a manual checklist (`README.md:532-551`).

### 1.3 mock-console (`OR/tools/mock-console/`)

`mock_console.py` (1163 l.) simulates:

| Service | Class / lines | Useful for the TV? |
|---|---|---|
| Anonymous FTP (2121) with PASV/EPSV, simulated drops | `FtpSession`/`FtpServer` l. 41-417 | No (out of scope). |
| Remote Package Installer (12800), DPI v2, Prospero Manager, Titan Core, ShadowMountPlus | l. 420-891 | No. |
| **Remote Play discovery** (HTTP-over-UDP response, 200 ready / 620 standby, PS4 or PS5) | `DiscoveryServer` l. 899-963; options `--discovery-port/-state/-name/-ps5` l. 1046-1054 | **Yes**, with limits (below). |
| Payload loader (9021/9090) | `PayloadLoader` l. 965-1021 | No. |

Limits for the TV:

- It only answers datagrams with `SRCH` (l. 957); it **ignores `WAKEUP`** (does not acknowledge the wakeup) and **does not simulate registration (9295/TCP), ctrl (9295/TCP), stream/takion (9296/UDP) or senkusha (9297/UDP)** — ports in `OR/docs/validation.md:12-26`. Anything after discovery needs a real PS5.
- chiaki-lib always sends `SRCH` to the fixed port 987 (PS4) or 9302 (PS5) (`CK/lib/src/discovery.c:474-476`). For an emulator test the mock has to listen on **9302** on the host (unprivileged; 987 needs root) and the app has to probe `10.0.2.2` by unicast. That the emulator's UDP to `10.0.2.2` works this way: **to be confirmed in a spike**. Broadcast does not cross the emulator's NAT.
- `--print-ports` (l. 1067, 1134) returns the ports as JSON, which lets a host script pass the port to the instrumented test (`-e mockPort ...`).

### 1.4 chiaki-ng — chiaki-lib tests

| Item | Where |
|---|---|
| Framework | munit (`CK/test/munit/`), one `chiaki-unit` executable, CTest `unit` (`CK/test/CMakeLists.txt:34-35`). |
| Activation | `option(CHIAKI_ENABLE_TESTS ... ON)` (`CK/CMakeLists.txt:12`, `281-284`). **Disabled** in OrbisLink (`OR/cmake/ChiakiLib.cmake:50`) and in the Android app (`CK/android/app/build.gradle:35`). |
| Suites (`CK/test/main.c:23-113`) | `seq_num` (16/32 bits), `key_state`, `reorder_queue`, `http` (`/response_parse`), `rpcrypt` (bright/ambassador/IV PS4 and PS5), `gkcrypt` (ECDH, key stream, GMAC), `takion` (`/av_packet_parse`, `/av_packet_parse_real_video`, `/send_buffer`, `/format_congestion`), `fec`, `regist` (PS4 request payload <10), `aia` (only without mbedTLS), `bitstream` (H.264/H.265 SPS), `ffmpegdecoder` (only with `CHIAKI_ENABLE_FFMPEG_DECODER`, `CK/test/CMakeLists.txt:30-32`). |
| Fixtures | `fec_test_cases.inl` (3081 l.), `takion_av_packet_parse_real_video.inl` (real video packets), `aia_fixtures.inl`. |
| Not covered | `discovery.c` (the parser `chiaki_discovery_srch_response_parse` is `CHIAKI_EXPORT` in `lib/src/discovery.c:91` but **is not in the public header**; `chiaki_http_response_parse` is, `lib/include/chiaki/http.h:33`), session state machine, ctrl, streamconnection, senkusha, feedback (rumble/trigger effects), Android JNI. |
| Upstream CI | 21 workflows in `CK/.github/workflows/`, all build/packaging. Search for `ctest`, `chiaki-unit`, `CHIAKI_ENABLE_TESTS`, `gradle`, `android`: **not found** — `chiaki-unit` does not run in the upstream CI and there is no Android workflow. |

### 1.5 chiaki-ng — Android app

| Item | Where |
|---|---|
| Unit tests | JUnit 4.13.2 (`CK/android/app/build.gradle:135`). 3 files: `app/src/test/java/com/metallic/chiaki/common/MacAddressTest.kt` (74 l.), `MacAddressJsonTest.kt` (40 l.), `lib/ControllerStateTest.kt` (50 l., controller state merging). |
| Instrumented (`androidTest`) | **not found**. |
| Build | compileSdk/targetSdk 35, minSdk 24, NDK 28.2.13676358, CMake 3.22.1 (`build.gradle:24-32, 71-73`); FFmpeg and Opus disabled, 16 KB page flags (`build.gradle:35-50`). |
| Decoding | NDK MediaCodec, `video/hevc` or `video/avc` (`app/src/main/cpp/video-decoder.c:90-117`). |
| TV manifest | `leanback` and `touchscreen` with `required="false"` (`AndroidManifest.xml:5-10`), `LEANBACK_LAUNCHER` (l. 45). |
| Input | `session/StreamInput.kt:123-205`. **The D-pad via `KEYCODE_DPAD_*` is commented out** (l. 143-147, "dpad handled by MotionEvents"): only the gamepad HAT (`AXIS_HAT_X/Y`, l. 189-200) reaches the console; L2/R2 by key become 0/255 (l. 131-138); optional ✕/○ swap (l. 148-151). |

chiaki-lib facts that limit the test matrix:

- Resolutions: only 360p/540p/720p/1080p (`CK/lib/include/chiaki/session.h:59-62`); fps 30/60 (l. 67-68). **4K does not exist in the presets** — it stays out of the matrix.
- Codecs: H.264, H.265, H.265 HDR (`CK/lib/include/chiaki/common.h:98-100`).
- Session end reasons: `CHIAKI_QUIT_REASON_*` (`session.h:96-110`) — basis of the session fake.

### 1.6 What is reusable for the TV

| Asset | How to reuse |
|---|---|
| `test_update.cpp` cases | Port 1:1 to JUnit tests of `:updater` (list in §3, "Origin" column). The JSON strings (`kGitHubReply`, l. 102-139) serve as fixtures, swapping `-setup.exe` for `.apk`. |
| Discovery responses (`test_stream_discovery.cpp:104-123`, PS5 variant in `mock_console.py:933-949`) | Text fixtures for the parser (JVM, if the parser is Kotlin; or a native test, if it is chiaki-lib's via JNI). |
| `mock_console.py` (`DiscoveryServer`) | Instrumented discovery test on the emulator (with the limits of §1.3). Without copying: call it from the submodule/reference or copy only `DiscoveryServer` (~65 lines) if OrbisLink is not available in the TV's CI — **decision**. |
| Cases of `test_account_id.cpp` and `test_stream_credentials.cpp` | Port to `:remoteplay`'s credential storage. |
| `chiaki-unit` | Run on the TV CI's Linux host (ctest), with `CHIAKI_ENABLE_TESTS=ON`. The apt dependencies are already listed in `OR/.github/workflows/ci.yml:38-40`. |
| `ControllerStateTest.kt` | Port as is to the TV's controller state type. |
| "Native library exists" guard (`ci.yml:61-66`) | TV equivalent: fail if the APK does not have the `.so` in each ABI. |
| Manual checklist (`README.md:532-551`) and ✅/🟡 legend | Basis of the verification levels (§6) and of the physical plan (§4.3). |

---

## 2. Proposed pyramid

```text
                ┌──────────────────────┐  manual, per Stable release
                │  Real PS5 (physical) │  latency, codecs, network, DualSense
               ┌┴──────────────────────┴┐ manual/ADB, per Beta release
               │  Xiaomi box (physical) │ startup, D-pad, decoder, real updater
              ┌┴────────────────────────┴┐ CI (nightly → PR when stable)
              │ TV emulator instrumented  │ JNI loads, MediaCodec, discovery vs mock
             ┌┴──────────────────────────┴┐ CI per PR
             │ Compose UI + screenshots   │ D-pad/focus, Roborazzi (JVM, Robolectric)
            ┌┴────────────────────────────┴┐ CI per PR
            │ Host native (chiaki-unit)    │ crypto, takion, FEC, bitstream
           ┌┴──────────────────────────────┴┐ CI per PR — most of the tests
           │ JVM unit                       │ updater, session (fake), input, parsing
           └────────────────────────────────┘
```

### 2.1 JVM unit (base)

- **What**: everything that is logic without Android: semver/channels/release selection, GitHub API parsing,
  streaming SHA-256 verification, tag→`versionCode` mapping, discovery parser, session state machine
  against `FakeRemotePlayRepository`, ViewModels, input mapping, settings validation,
  log redaction, Account ID conversions.
- **Tools**: `kotlinx-coroutines-test` (`runTest`, `StandardTestDispatcher`), Turbine
  (`flow.test { awaitItem() }`) for `StateFlow`/`Flow` of states, a fake HTTP server for the updater
  (OkHttp's MockWebServer or Ktor's `MockEngine` — depends on the HTTP client chosen).
- **Design rule that makes this possible**: the input mapper receives plain values
  (`keyCode`, `action`, `Float` axes), not `KeyEvent`/`MotionEvent`; the updater receives an injectable `Clock` and
  `StorageInfo`. This way Robolectric is not needed for most tests.
- **JUnit 4 vs JUnit 5**: the three proposed modules are Android (`docs/architecture.md` §2), where JUnit 5
  requires the third-party plugin `de.mannodermaus.android-junit5`, and Robolectric and the Compose rules
  (`createComposeRule`) are JUnit 4. **Recommendation: JUnit 4 everywhere** (zero plugins, a single runner).
  JUnit 5 only if a pure Kotlin/JVM module appears. Decision in §8.

### 2.2 Native (chiaki-lib on the host)

- A Linux job that configures chiaki-ng with `-DCHIAKI_ENABLE_TESTS=ON -DCHIAKI_ENABLE_GUI=OFF
  -DCHIAKI_ENABLE_CLI=OFF` and runs `ctest --output-on-failure`. Protects against regressions when updating the
  submodule (PS5 registration crypto, takion, FEC, H.265 bitstream).
- If `:remoteplay`'s own JNI has non-trivial C logic (structure conversion, queues), C tests
  in the same CMake with munit (already in the submodule — no new dependency).
- Recommended new native test: discovery parsing with the fixtures of §1.6 via
  `chiaki_http_response_parse` (public). `chiaki_discovery_srch_response_parse` is not in the public
  header — use it only if the JNI declares it explicitly (decision for the Remote Play agent).
- Optional (nightly): build `chiaki-unit` for the box's ABI and run it via `adb shell` on the box/emulator.
  Useful if the box has 32-bit userspace (see §5), where crypto/endianness deserve confirmation.

### 2.3 Robolectric — yes, but only where needed

- Needed anyway for Compose UI tests and Roborazzi on the JVM.
- Use for: Compose navigation, D-pad focus, `DataStore`/preferences, scenarios with real `KeyEvent`s.
- Do not use for: `PackageInstaller`, `MediaCodec`, JNI, real network — Robolectric fakes them and would give
  false confidence. Those go to instrumented or physical tests.
- TV qualifier to be validated in the spike: `@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")`
  (1920×1080 at xhdpi; the box's real density **to be confirmed with `adb shell wm density`**).

### 2.4 Compose UI tests with D-pad focus

Goal: prove that **there is always a focused element**, that the arrows lead where they should and that Back
does what is expected. Example (API `androidx.compose.ui.test`, `performKeyInput` is `@ExperimentalTestApi`):

```kotlin
@get:Rule val rule = createComposeRule()

@Test fun right_moves_to_next_console() {
    rule.setContent { ConsoleList(consoles = twoFakeConsoles, onSelect = {}) }
    rule.onNodeWithTag("console-0").performSemanticsAction(SemanticsActions.RequestFocus)
    rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
    rule.onNodeWithTag("console-1").assertIsFocused()
}
```

Minimum cases per screen:

| Case | Verification |
|---|---|
| Initial focus | on entering the screen, `onNode(isFocused())` exists and is the expected element |
| Arrows | each direction moves to the expected neighbour; at the edges focus is not lost |
| OK / center | `Key.DirectionCenter` and `Key.Enter` activate the focused element |
| Back | `Key.Back` returns to the previous screen and **restores focus** to the element it left from |
| Empty / error screen | even with no consoles or with an error, there is a focused button (e.g.: "Add console", "Try again") |
| Dialogs | focus stays trapped in the dialog and returns to its place on closing |
| Stream | on the stream screen the arrows **do not** move UI focus: they go to the console input; only the defined exit combination (e.g.: long Back) opens the menu |

On the emulator/box, repeat the critical cases with UiAutomator (`UiDevice.pressDPadRight()`,
`pressBack()`), because there the event goes through the real input system (key repeat, system focus
traversal).

### 2.5 Screenshot tests — Roborazzi vs Paparazzi

| Criterion | Roborazzi | Paparazzi |
|---|---|---|
| Engine | Robolectric (Native Graphics) | layoutlib (the one from Android Studio's preview) |
| Interaction before capture (D-pad, focus, clicks) | Yes — same Compose test with `performKeyInput` and then `captureRoboImage()` | Not natively — static render; the focus state would have to be forced in the preview code |
| Reuses infrastructure | Yes: Robolectric is already needed for §2.3/§2.4 | No: separate runtime, incompatible with Robolectric in the same test module |
| Speed | Slower (Robolectric startup) | Faster |
| Video (`SurfaceView`/MediaCodec) | Does not render | Does not render |

**Recommendation: Roborazzi.** On the TV the biggest visual risk is the **focus state** (focus ring/scale
invisible or clipped by overscan), and only Roborazzi captures it after navigating with the D-pad in the same test.
Baselines versioned in the repo; `verify` in the CI per PR; `record` only by explicit task, never automatic.
Capture at 1920×1080 with and without focus on each main element. The stream screen is captured with a
placeholder in place of the video. **Do not add the dependency now** — decision in §8.

**What the repository does today (no Roborazzi, no baseline comparison):** `ScreenshotTest` renders screens with
Robolectric's native graphics and writes PNGs to `docs/screenshots/`. It is opt-in, so CI skips it and never downloads
the 165 MB native runtime. Run it locally with the jar of `org.robolectric:nativeruntime-dist-compat:1.0.20` (check its
SHA-1 against Maven Central's `.sha1`):

```
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' \
  -PscreenshotRuntime=<path to the jar> -PscreenshotDir=<repo>/docs/screenshots
```

The PNGs come from the JVM, not from a TV: they show layout and text, not how a TV panel or its overscan renders them.
The `consoles*` tests render the whole app with fictitious consoles at each interface size, at 720p, 1080p and 4K
(`consoles-<size>-<resolution>.png`, and `consoles-topbar-medium-<resolution>.png` with the focus on the top bar); the repository
keeps the 1080p ones only. The `theme*` tests draw Ember's and Bloom's scenes only with the engine built for this machine
(`cmake -S remoteplay/src/main/cpp/scenes -B <dir> -DCMAKE_BUILD_TYPE=Release && cmake --build <dir>`) and
`-PscreenshotScenes=<dir>/libscenes.so`; without it they have none, like a TV whose library did not load. In the
ordinary tests `ThemesTest` records the boxes a screen draws (its rings and fills) and `SceneViewTest` counts a scene's pictures; `TacticalTest`
walks the pages in a theme: names never in capitals, addresses in the fixed-width type, one filled button. `themeTactical*`,
`themeEmber*` and `themeBloom*` are the whole app, `themesElsewhere*` the other pages, and `themesSince*` several consoles, what
other devices do, a job's line and sheet, the makers' payloads, Send NOVA-HEN, Play on a console at rest and a session's messages,
at Medium and at Large with text at 1.3. The `about*` tests do the same for About: the top (`about-<size>-<resolution>.png`), the
first credit card focused (`about-credits-<size>-<resolution>.png`) and the foot (`about-footer-medium-<resolution>.png`).

### 2.6 Instrumented on an Android TV emulator (CI)

- Targets: API 31 and API 34, **android-tv** image (or google-tv). Availability of **x86_64** TV images
  for these APIs: **to be confirmed with `sdkmanager --list | grep -E "android-tv|google-tv"`** — TV
  images were historically x86 only. If there is no x86_64, use x86 and include that ABI in the test build.
- Runner: GitHub Actions `ubuntu-latest` with KVM; action `reactivecircus/android-emulator-runner`
  (third party — decision) or Gradle Managed Devices (TV image support **to be confirmed**).
- The test build must include the emulator's ABI in addition to the box's ABIs.
- Content (small and stable — this is the slowest and most unstable level):
  1. The app starts through `LEANBACK_LAUNCHER`, first screen with focus (UiAutomator).
  2. `System.loadLibrary` of the JNI and a trivial call (e.g.: version/`errorCodeToString`) — proves that the
     right `.so` was packaged.
  3. **Synthetic video**: feed `:remoteplay`'s decoder with a short H.264 elementary stream and a short HEVC one
     (fixtures generated once on the host, versioned in `src/androidTest/assets`) and verify
     that N frames come out on a `Surface`/`ImageReader`. Fills the OrbisLink gap
     (`docs/status.md:208`). The emulator's codecs are software — it proves the path, not the performance.
  4. Discovery against `mock_console.py --discovery-port 9302 --discovery-ps5 --print-ports` on the host,
     probing `10.0.2.2` (see limits in §1.3).
  5. `ApkInstaller` flow with fixture APKs (§3): up to the system dialog; confirm/cancel with
     UiAutomator. That the dialog is automatable on the TV emulator: **to be confirmed**.

### 2.7 Manual physical tests

On the Xiaomi box (*Device verified* level) and with a PS5 (*PS5 verified* level). Plan in §4.3; checklist
versioned in `docs/` and filled in per release, in the manner of `OR/README.md:532-551`.

---

### 2.8 Test APK (sideload with adb)

Each CI run on a push builds the debug build type, a separate app (`io.github.nosferatuzodd7.orbislinktv.test`,
"OrbisLink TV (teste)"), signed with a key made for that run and deleted at its end, never the debug key; the job checks
the signer and prints the APK's SHA-256. It is **not** uploaded as an artifact: in a public repository anyone signed in to
GitHub could download it. A test APK reaches the owner directly with its `.sha256`, never through Releases or artifacts.
It never updates itself and no release replaces it; each one has its own key, so the previous test app is uninstalled
first. Nothing in it is verified on hardware.

On the TV: Settings → Device Preferences → About → press "Build" seven times; then Developer options → USB debugging
**on** and, where offered, Network debugging **on** (on Android 11+ TVs: Wireless debugging). On the PC
(Android platform-tools):

```
sha256sum -c OrbisLinkTV-test.apk.sha256      # PowerShell: Get-FileHash OrbisLinkTV-test.apk
adb connect <TV address>:5555                  # accept the prompt on the TV; Wireless debugging shows its own port
adb install -r OrbisLinkTV-test.apk
adb disconnect
```

Turn network debugging off again when done: while it is on, anyone on the LAN whose key the TV accepted can control it.

## 3. Updater — case matrix

Context: `UpdateRepository` + `ApkInstaller` (`docs/architecture.md` §4). **Level** column: J = JVM
unit (fake HTTP server / fakes), I = instrumented (emulator), D = real box.
**Origin** column: OrbisLink test to port, when there is one.

| # | Case | How to simulate | Expected result | Level | Origin |
|---|---|---|---|---|---|
| U1 | No network (DNS/timeout/connection refused) | fake server down; on the box, turn off Wi-Fi/Ethernet | state `Error(NoNetwork)`, nothing downloaded, no crash, manual retry possible | J, D | `update_checker.cpp:208-213` (no test) |
| U2 | 403 with `X-RateLimit-Remaining: 0` / 429 | fake server | "wait" message, respects `X-RateLimit-Reset`/`Retry-After`, does **not** retry in a loop | J | `update_checker.cpp:223-228` (no test) |
| U3 | 404 (private/renamed repo) | fake server | specific message, not "nothing new" | J | `update_checker.cpp:214-221` |
| U4 | 5xx | fake server | generic error with code | J | `update_checker.cpp:229-234` |
| U5 | Empty body, non-JSON, `[]`, entry without `tag_name` | fixtures | no release invented | J | `test_update.cpp:256-263` |
| U6 | `draft` release | fixture | ignored | J | `test_update.cpp:146-147` |
| U7 | Release without an `.apk` asset | fixture | shows notes/page, no install button | J | `test_update.cpp:265-273` |
| U8 | Several assets (`.apk`, `.apk.sha256`, other `.sha256`, `.aab`) | fixture | picks the `.apk` and the file's **own** `.sha256`; SHA in the notes also read | J | `test_update.cpp:166-202` |
| U9 | No published SHA-256 | fixture | **proposal: refuse to install** (the desktop installs with a warning, `app_controller.cpp:3897-3902`) — decision | J | — |
| U10 | Wrong SHA-256 | server serves different bytes | file deleted, does not install, clear message | J, I | `app_controller.cpp:3877-3884` |
| U11 | Malformed `.sha256` (≠ 64 hex) | fixture | treated as absent → U9 | J | `app_controller.cpp:3850-3856` |
| U12 | APK of another package | fixture APK with a different `applicationId` | refused **before** the `PackageInstaller` | J (apksig) or I (`getPackageArchiveInfo`) | — |
| U13 | APK with another certificate | fixture signed with test keystore B | refused before; if it slips through, the system gives `INSTALL_FAILED_UPDATE_INCOMPATIBLE` and the app shows it in words | J (apksig), I | — |
| U14 | Lower/equal `versionCode` (downgrade) | fixture | not offered; if it slips through, `INSTALL_FAILED_VERSION_DOWNGRADE` translated | J, I | `test_update.cpp:221-229` |
| U15 | Newer tag but lower `versionCode` (badly made release) | fixture | refused; and a release check in the CI guarantees tag↔`versionCode` monotonicity | J + release gate | — |
| U16 | Beta→Stable channel (on `1.3.0-beta.2`, latest Stable `1.2.1`) | fixture | nothing offered (no downgrade), message explaining | J | `test_update.cpp:221-236` |
| U17 | Stable→Beta channel | fixture | offers the most recent beta | J | `test_update.cpp:204-219` |
| U18 | Stable with nothing new but there is a more recent beta | fixture | says there is a beta, not "up to date" | J | `test_update.cpp:238-254` |
| U19 | Prerelease order (`beta.9` < `beta.10`, `beta` < final, build metadata ignored) | pure | numeric semver order | J | `test_update.cpp:49-88` |
| U20 | Unreadable `tag_name` | fixture | never wins | J | `test_update.cpp:90-96` |
| U21 | Unreadable installed version | — | on the TV use `PackageInfo.longVersionCode` as the truth; do **not** repeat "unreadable counts as old" (`update_checker.cpp:164-166`) | J | — |
| U22 | Download interrupted midway | server cuts the body (e.g.: `SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY`) | partial never installed; resumes with `Range` or restarts; progress coherent | J, D | — |
| U23 | Received size ≠ asset `size` | server truncates | fails before the SHA or by the SHA; file deleted | J | — |
| U24 | Storage full | fake `StorageInfo` with little space; simulated ENOSPC on write | checks space beforehand (size + margin); if it fails midway, deletes the partial and explains | J, D (fill carefully) | — |
| U25 | "Install unknown apps" denied | `canRequestPackageInstalls() == false` | guide screen; open `ACTION_MANAGE_UNKNOWN_APP_SOURCES`; if the Activity does not exist on the box (`ActivityNotFoundException`), text instructions — **to be confirmed on the box** | J (logic), I, D | — |
| U26 | User cancels the system dialog | UiAutomator / manual | `STATUS_FAILURE_ABORTED` → back to "available", no leftovers | I, D | — |
| U27 | Box goes into standby / app in the background midway through the download | manual | resumes or fails cleanly; nothing installed without verification | D | — |
| U28 | `browser_download_url` redirect (302 to another GitHub host) | fake server with redirect | followed; HTTPS only; refuses `http://` and hosts outside the allowlist | J | — |
| U29 | Badly configured repository | config | fails saying why | J | `test_update.cpp:275-284` |
| U30 | Channel stored by name; unknown name | pure | falls back to Stable | J | `test_update.cpp:286-292` |
| U31 | After installing | manual | app reopens on the new version; cached APK deleted | D | — |

Fixture APKs (U12-U15): generate in the CI from a minimal module with two **test** keystores
(they are not secrets; never the release key). Do not version large binaries.

---

## 4. Remote Play

### 4.1 Automatable without a console

| Area | Test | Level |
|---|---|---|
| Discovery — parsing | 200/620/other code responses → Ready/Standby/Unknown (`CK/lib/src/discovery.c:102-113`); PS5 by protocol version `00030010` (`discovery.c:38`, `discovery.h:25-27`); missing headers; garbage; request port | J or native |
| Discovery — local network | mock on the host, emulator probes `10.0.2.2:9302` | I |
| Registration — validation | 8-digit PIN; Account ID hex/decimal/base64 with little-endian order (port `test_account_id.cpp`) | J |
| Credentials | port `test_stream_credentials.cpp` (several consoles, re-registration replaces, forget, PS5 without a flag, corrupted file) to the encrypted storage | J (logic) + I (Keystore) |
| Session — state machine | `FakeRemotePlayRepository` that emits scripted states: Idle → Discovering → (Standby → Waking → Ready) → Connecting → Streaming → Stopped/Failed(reason). Verify with Turbine: cancel midway through Connecting, Back during Streaming, login PIN request, wakeup timeout, each `CHIAKI_QUIT_REASON_*` (`session.h:96-110`) → message in words, `chiaki_quit_reason_is_error` (`session.h:114-117`) distinguishes normal end from error | J |
| Lifecycle | `onStop` ends the session (`docs/architecture.md` §5); `Surface` destroyed before the session stops does not crash | J (ViewModel) + I |
| Input — mapping | `keyCode`/axes → controller state: A/B/X/Y buttons with and without ✕/○ swap; analogue L2/R2 (axes) vs digital (keys, 0/255); HAT → D-pad; **`KEYCODE_DPAD_*` of the TV remote** (chiaki-ng Android ignores them, `StreamInput.kt:143-147` — decide and test the chosen behaviour); stick dead zone; exit combination never sent to the console; two controllers at the same time (merging, port `ControllerStateTest.kt`) | J |
| Stream settings | resolution ∈ {360,540,720,1080}, fps ∈ {30,60}, codec ∈ {H.264, H.265, H.265 HDR}; invalid values corrected (port `test_settings.cpp:84-109`) | J |
| Logs | no Account ID, registration keys or PIN (port `test_settings.cpp:139-152`) | J |
| Decoder | synthetic H.264/HEVC video (§2.6) | I |
| chiaki-lib | `chiaki-unit` | host native |

### 4.2 Requires a real PS5

Registration with a real PIN, ctrl handshake (9295/TCP), stream/takion (9296/UDP), senkusha (9297/UDP), wakeup
from standby, real video/audio, latency, quality under real packet loss, PSN login PIN,
rumble/trigger effects/LED (`session.h:135-186`), behaviour with another active Remote Play session
(`CHIAKI_QUIT_REASON_SESSION_REQUEST_RP_IN_USE`).

### 4.3 Physical test plan

Prerequisites per test session: record the build (commit SHA, version, channel), the box's model and build
(commands in §5), PS5 firmware, network (type, band, router), controller used.

| # | Dimension | Values | Notes |
|---|---|---|---|
| P1 | Resolution | 720p, 1080p | **4K: N/A** — chiaki-lib only has presets up to 1080p (`session.h:59-62`). 360p/540p only as a network fallback. |
| P2 | fps | 30, 60 | confirm that the TV/box is not doing 50 Hz (check the output mode with `dumpsys display`) |
| P3 | Codec | H.264, HEVC; HEVC HDR only if box **and** TV support it | decoder support **to be confirmed** (§5) |
| P4 | Box network | Ethernet (if there is a port or USB adapter), 5 GHz Wi-Fi, 2.4 GHz Wi-Fi; PS5 always wired on the same LAN | absence of an Ethernet port on some Xiaomi models — **to be confirmed** |
| P5 | Controller | DualSense over Bluetooth, DualSense over USB, TV remote (navigation only), generic gamepad | Seen on a Mi Box (Android 9, DualSense over Bluetooth): Square arrives as BUTTON_A and Cross as BUTTON_B, the generic layout (no Sony key layout before Android 12 or without `hid-playstation`; Generic.kl names HID buttons 1..14 in order). Done: Settings > PlayStation buttons (Automatic / Android / Generic), a per-pad calibration (Cross then Circle) in Automatic, Settings > Controller test (keyCode, scanCode, layout, button, what the stream would send), navigation and the stream through the same table, analog L2/R2 on RX/RY. **To check on the Mi Box:** the banner and the calibration, every button in Controller test (touchpad click = THUMBL, Mute unmapped), L2/R2 0..255 and the right stick, navigation (Cross OK, Circle Back, Y/Z = L1/R1 tabs), then a game on the PS4; over USB too. `adb shell dumpsys input` for the device's key layout file |
| P6 | Latency | per relevant P1×P2×P3×P4 combination | method: 240 fps camera filming TV + controller; press a button with an immediate visual effect; N ≥ 20 samples; report median and p95 (ms). Compare with the same measurement on a PS5 connected directly to the TV (reference). |
| P7 | Stability | 60 min session | dropped/visible frames, audio desync, temperature/throttling, memory (`adb shell dumpsys meminfo <pkg>` at start and end) |
| P8 | Reconnection | Wi-Fi drop 10 s; PS5 goes to standby midway; router changes the PS5's IP | correct state and message; reconnects or explains; console found again by host-id (like `test_console_locator.cpp`) |
| P9 | Box sleep/wake | box goes into standby with an active session; wakes up | session ends cleanly; on return, the app does not get a black screen or a stuck decoder |
| P10 | PS5 wake | PS5 in standby → turn on from the app | wakeup and connection; time to first frame |
| P11 | HDMI-CEC | box and PS5 on the same TV with CEC enabled | record whether waking the PS5 changes the TV's input, whether the box's standby turns the TV off midway, whether the TV remote sends unexpected keys to the app |
| P12 | Real updater | Beta→Beta, Beta→Stable, permission denied/granted | cases U25-U27, U31 |
| P13 | Audio | HDMI output; (DualSense microphone: out of scope until decided) | — |

---

## 5. Compatibility matrix

> Everything in this section about Xiaomi hardware is **general knowledge not verified in this sprint** — the exact
> box model is unknown. Each cell marked "to be confirmed with ADB" has to be filled in from the
> real box before closing minSdk/ABIs (ADR-0004 in `docs/architecture.md` §7).

| Model (candidate) | SoC (probable) | Android TV (probable) | Userspace ABI | HEVC | Ethernet | Status |
|---|---|---|---|---|---|---|
| Mi Box S (1st generation) | Amlogic S905X family | 8.1 → 9 | possibly 32-bit (`armeabi-v7a`) | yes (probable) | no (probable) | to be confirmed with ADB |
| Xiaomi TV Box S (2nd generation) | Amlogic S905X4 family | 12 | to be confirmed | yes (probable) | no (probable) | to be confirmed with ADB |
| Mi TV Stick (1080p) | Amlogic S805Y | 9 | possibly 32-bit | to be confirmed | no | to be confirmed with ADB |
| Mi TV Stick 4K | Amlogic S905Y4 | 11 | to be confirmed | yes (probable) | no | to be confirmed with ADB |
| Actual box model | ? | ? | ? | ? | ? | **to be confirmed with ADB** |

Commands to close the matrix (read-only):

```sh
adb shell getprop ro.product.model
adb shell getprop ro.product.device
adb shell getprop ro.build.version.release      # Android TV version
adb shell getprop ro.build.version.sdk          # API level → minSdk
adb shell getprop ro.board.platform             # SoC family
adb shell getprop ro.soc.model                  # API 31+
adb shell getprop ro.product.cpu.abilist        # supported ABIs (32 vs 64 bits)
adb shell pm list features | grep -E "leanback|touchscreen|bluetooth|ethernet"
adb shell dumpsys media.player                  # (or) codec list; alternative below
adb shell ls /vendor/etc/ | grep media_codecs   # then: adb shell cat /vendor/etc/media_codecs*.xml
adb shell dumpsys display | grep -iE "mode|hdr|refresh"
adb shell wm size; adb shell wm density
adb shell dumpsys input                         # how the DualSense shows up (BT and USB)
adb shell uname -r                              # kernel (hid-playstation driver)
```

What has to come out of the box for the matrix:

- **ABIs**: if `abilist` only has `armeabi-v7a`, the build has to include that ABI (chiaki-ng Android
  builds the NDK's ABIs by default; 16 KB flags in `CK/android/app/build.gradle:48-50`).
- **Decoders**: names of the `video/avc` and `video/hevc` decoders (hardware `OMX.amlogic.*`/`c2.amlogic.*`
  vs software `c2.android.*`), maximum resolution/fps, `FEATURE_LowLatency` support (API 30+) — measure with
  a diagnostic screen in the app that lists `MediaCodecList`, because ADB does not give this uniformly.
- **Android TV versions to cover**: emulator API 31 and 34 in the CI (project request) + the box's real API.
  If the box is API 28 (Android TV 9), add an API 28 emulator to the nightly.

---

## 6. Verification levels (use in reports)

Each line of a report states **one** level — the highest reached — and the evidence. Never go up a
level without the evidence in the right-hand column. The levels are cumulative from *Build verified*.

| Level | Means | Required evidence |
|---|---|---|
| **Implemented** | code written/merged; nothing verified | commit SHA / PR |
| **Build verified** | compiles (debug and release APK, all ABIs) and passes lint | log or CI job link |
| **Automated tests passed** | the automated tests that cover the feature passed (say which: JVM, native, Compose, emulator API x) | CI job + test names |
| **Device verified** | tested on the real Xiaomi box | model + `ro.build.version.*` + app build + steps/checklist + photo or `adb logcat` when relevant |
| **PS5 verified** | tested end to end with a real PS5 | the previous one + PS5 firmware + network + stream settings + result (e.g.: median/p95 latency) |

Mapping with the OrbisLink legend (`OR/docs/status.md:8-13`): ✅ "tested against mock" ≈ *Automated
tests passed*; 🟡 "to confirm on a real console" = below *PS5 verified*. A test against
`mock_console.py` never counts as *PS5 verified*.

---

## 7. CI gates per PR

Blocking (all PRs):

| # | Gate | Notes |
|---|---|---|
| G1 | `assembleDebug` + `assembleRelease` build (unsigned without the release key; never the debug key) for all of the box's ABIs + the emulator's ABI | Kotlin warnings as errors (equivalent to `-DORBISLINK_WARNINGS_AS_ERRORS=ON`, `OR/.github/workflows/ci.yml:42`) |
| G2 | Android Lint with baseline, fails on new errors | includes the stock TV checks (`MissingLeanbackLauncher`, `MissingLeanbackSupport`, `ImpliedTouchscreenHardware`) — no new dependencies |
| G3 | JVM tests of `:app`, `:remoteplay`, `:updater` (includes Robolectric/Compose/D-pad) | |
| G4 | Roborazzi `verify` against versioned baselines | only after the dependency is approved |
| G5 | `chiaki-unit` on the host (ctest) | apt dependencies from `OR/.github/workflows/ci.yml:38-40` |
| G6 | Packaging guard: the APK contains the JNI `.so` in each ABI; the manifest has `leanback` and `touchscreen required=false` and `LEANBACK_LAUNCHER` | like `OR/.github/workflows/ci.yml:61-66`; verification with the SDK's `apkanalyzer`/`aapt2 dump` |
| G7 | Valid workflows | like `OR/scripts/check-workflows.py` |

Non-blocking at the start:

| # | Gate | When |
|---|---|---|
| G8 | Instrumented on the TV emulator API 31 and 34 | nightly + PRs that touch `:remoteplay` or the manifest; becomes blocking after 2 weeks without flakiness |
| G9 | `chiaki-unit` on the box's ABI via `adb` | optional nightly, if the box has 32-bit userspace |

Release gates (outside the PR):

- Beta: G1-G8 green + *Device verified* checklist of the smoke test on the box (startup, D-pad, discovery, 1 session, Beta→Beta update).
- Stable: the previous one + *PS5 verified* on the essential P1-P6 (1080p60 HEVC over 5 GHz Wi-Fi and over cable, if available) + tag↔`versionCode` monotonicity check against the previous release + `.apk.sha256` published and SHA in the notes (like `OR/.github/workflows/release.yml:609-614, 770-777`).

---

## 8. Test dependencies to decide

None was added. For the lead's decision:

| Dependency | What for | Recommendation |
|---|---|---|
| JUnit 4 (vs JUnit 5 + `android-junit5` plugin) | runner | JUnit 4 everywhere (§2.1) |
| `kotlinx-coroutines-test` | `runTest`, test dispatchers | yes |
| Turbine | assertions on `Flow`/`StateFlow` | yes |
| MockWebServer (OkHttp) **or** `MockEngine` (Ktor) | updater's fake HTTP server | whichever goes with the chosen HTTP client |
| Robolectric | Compose UI on the JVM, TV qualifiers | yes |
| `androidx.compose.ui:ui-test-junit4` | Compose and D-pad tests | yes |
| Roborazzi | screenshots with focus | yes (vs Paparazzi, §2.5) |
| UiAutomator | D-pad through the real system, installer dialogs | yes, `androidTest` only |
| `apksig` (Android build tools) | read package and certificate of APKs on the JVM (U12-U13) | yes, if the verification is done before the `PackageInstaller` on the JVM; otherwise `getPackageArchiveInfo` in instrumented |
| `reactivecircus/android-emulator-runner` (third-party action) vs Gradle Managed Devices | emulator in the CI | decide after confirming TV images (§2.6) |

## 9. To be confirmed (open)

- Box model, API, ABIs, decoders and Ethernet port (§5).
- x86_64 Android TV emulator images for API 31/34 (§2.6).
- Emulator UDP to `10.0.2.2` with the mock (§1.3).
- Whether `ACTION_MANAGE_UNKNOWN_APP_SOURCES` exists on the box's Android TV (U25).
- Chosen behaviour for the TV remote's D-pad during the stream (§4.1).
- Policy without a published SHA (U9).

---

## 10. What the session work is tested with (2026-12-11)

Everything below is **Automated tests passed** at most: JVM, Robolectric (API 37, TV qualifiers
`w960dp-h540dp-land-television-xhdpi`) and host native. No TV, controller or console was available; nothing in this
section is *Device verified* or *PS5 verified*.

| Area | Tests | How |
|---|---|---|
| Controller profiles | `InputNormalizerTest` (`:remoteplay`) | VID/PID → DS4 v1/v2, DualSense, Edge, generic |
| Input normalisation | `InputNormalizerTest` | button map, triggers from LTRIGGER/RTRIGGER, BRAKE/GAS or Z/RZ (picked from motion ranges), radial dead zone, hat → D-pad, key and analog triggers together, release |
| PlayStation button layout | `PadButtonsTest` (`:remoteplay`), `PadLayoutTest` (Robolectric, whole app) | Android and generic tables (14 buttons, Mute unmapped), calibration outcomes, layout resolution, a generic DualSense's RX/RY triggers and Z/RZ stick, the manager re-reading on a change; navigation with a generic pad (Cross OK, Circle Back, other buttons taken, Y/Z switch tabs), the calibration banner, the controller test screen |
| Controller manager | `ControllerManagerTest` (fake `InputDeviceSource`) | merge of two pads, disconnect releases everything, release-all stops rumble, rumble before any input goes to the first pad that can rumble, the TV remote never drives the session |
| Session state machine | `SessionCoordinatorTest` (fake backend, `kotlinx-coroutines-test` virtual time) | connect and user stop, single session, connect timeout, each refusal by the console's code and a silence apart from them, refusals not retried (during connect and while streaming), "in use" retried only while reconnecting (after a stall until the console lets go, failing as in use after the last attempt; at once on a first connect, except right after our own session on that console ended, streamed or not: retried until it lets go, failing as in use once the window or the attempts are over, never for another console or a refusal, and a stop during the wait ends it), login PIN request, reconnect with backoff, give up after the maximum, attempt timeout, stop during backoff, console shutdown, stall watchdog, a decoder that dies made again once and then told, stale events ignored, surface/input/rumble only for the running session, what the pad holds handed to the one that comes back, backoff bounds and jitter, HEVC only for a PS5 with a decoder |
| JNI glue | `ChiakiSessionBackendTest`, `HevcDecoderTest`, `ChiakiNativeTest` | native event codes → `SessionEvents`; only a hardware HEVC decoder counts (by its name before Android 10); the set of `external` functions matches the `Java_*` symbols |
| Stream UI | `StreamNavigationTest` (Robolectric Compose, fake backend) | Back opens and closes the overlay, Resume, Disconnect, Options+Share opens the menu, gamepad keys reach the console and remote keys do not, another window over it lets go of what the pad holds, the PS button pressed short and long (remote, Cross, TalkBack) and never left held, the console ending the session returns to the billboard with why |
| Launch | `LaunchTest`, `LaunchReducedMotionTest`, `NoControllerHintTest`, `LaunchLifecycleTest`, `LaunchLifecycleReducedMotionTest` (Robolectric, whole app, fake backend) | Play's progress in place with the focus held, no width jump and its TalkBack state, a refusal's shake and message with no stream, Back cancelling while connecting and on the passcode, L1/R1 and page keys while connecting changing no tab and sending nothing, the tile's 500 ms growth before the stream (a cut with animations off), the cover going at the first frame (a fake frame count, looked for every frame: it starts going a frame after it), at a key, or after 2 s, the ⋯ sheet's stream settings stepped with Left/Right/OK and kept, HEVC on a PS5 with a decoder, the no-controller line only while connecting and the 6 s still-connecting line; Back, a failure, Home and a recreation during the connect, the growth and the reveal, Back from Stream settings after a cancelled Forget, the ending message gone after another tab or Home. `ConsolesScreenTest` checks a step from a PS4's sheet keeps the HEVC stored for a PS5 |
| Orbit and the stream's decoder | `StreamDecoderOrderTest` (Robolectric, whole app, fake backend) | frame by frame from the connect to the stream, Orbit's video view and the stream's surface view are never in the window together (one hardware decoder); Orbit's comes back once the session is over |
| Settings | `StreamSettingsStoreTest` | every field persisted; unknown values fall back to defaults |
| Microphone | `MicrophoneSettingTest`, `MicrophoneOnTest`, `MicrophoneUnavailableTest` (Robolectric, whole app, fake backend); `SessionCoordinatorTest` | off by default and a stream then never records; turning it on asks for `RECORD_AUDIO`, a refusal turns it back off with a line; on and allowed, the microphone starts only once streaming; a revoked permission is asked for at Play and a refusal plays without it; a TV without a microphone shows Unavailable and asks nothing; the coordinator applies it on each reconnect and to the running stream; Off stops a running stream's microphone and an Off before Play never records; a microphone that cannot be opened leaves it Off with its chips and a note; a USB microphone plugged in later shows when Settings opens; a voice remote's or virtual input is not offered; `RECORD_AUDIO` refused and (API 31+, with a Bluetooth headset) `BLUETOOTH_CONNECT` refused each leave it off with the permission's name and where to allow it, and Test microphone refused records nothing and routes nothing; `BLUETOOTH_CONNECT` refused with only a built-in microphone still turns it on; a recorder whose reads never return makes Test microphone say so in words; the app declares `MODIFY_AUDIO_SETTINGS` and `BLUETOOTH_CONNECT`. `MicrophoneLegacyTest` (API 28, a Bluetooth headset): only `RECORD_AUDIO` is asked; it turns on even though an unrouted recorder finds no input (as on the box); Test microphone shows the headset's name and kind and a level that moves with a loud fake frame, a bar at 0 for silence then the "can't hear anything" hint, words when SCO never connects (and no bar), words for a TV without SCO for apps (option and test), and stops with the route undone when the focus moves away or Settings is left. `MicRouteLegacyTest` (API 28) / `MicRouteTest` (API 37): the headset is preferred, SCO connected, timed out and dropped, a CONNECTED from before `begin` (a just-ended session's) not taken as ready, SCO already up counted once settled, no SCO off call falls back or is `NoSco`, no headset uses the built-in microphone without call mode, remote and virtual inputs are never used; BLE headset as the communication device, fallback when the headset is not one, a refused one, another taking over; the mode and device restored. `MicCaptureRouteTest` (API 28, a recorder that opens only while SCO is connected, as on the box): the recorder is built only once SCO is up, nothing read before, a timeout or a drop ends the capture with its reason, a read failure and a recorder that does not open undo the route. `MicCaptureTest` (Robolectric `ShadowAudioRecord`, `:remoteplay`): frames reach the session until stop, then the thread has ended, nothing more is sent and the recorder is released; no recorder is `false`; a read error (or 0 bytes) is reported and a fresh recorder starts after. Not checked: a real microphone or Bluetooth headset (SCO timing on a real box), the console accepting the audio, echo on a real TV |
| Which jailbreak runs | `JailbreakCasesTest` (`:app`), `UnlockTest`, `FtpClientTest`, `PayloadsEngineTest` (`:remoteplay`), `PayloadsViewModelTest` | the table of cases the PC app runs too (the same file), with several folders left on the console; the installer asked once, beside the FTP server, and without it; a restart under another jailbreak followed by the card, the Store and Payloads, a run from an open page too; the loader rules after the name; an FTP data connection only to the console, whatever address its answer to PASV names |
| Store: lists | `Ed25519Test`, `StoreListsTest` (`:app`, Robolectric for `org.json`; made-up lists signed with a key made in the test) | RFC 8032 vectors and altered signatures; a wrong signature, an older list, a changed file, a silent address, the second address, the last good copy kept and checked again when read; an app's own file against the signed hash; the second list without the apps under another's title ID; PKG-Zone's MD5, its address not answering, a page instead of a list, https only; a sentence for every failure in both languages |
| Store: what it shows | `StoreRowsTest`, `ConsolesViewModelTest`, `ConsolesScreenTest` | the PS4/PS5 split, one card a title, updates, what is installed (`param.json`, `param.sfo`), when the Store and the trophies are offered, also with several folders and a silent installer, and what is said of one; the card's and the sheet's name; probes never overlap, one on the tile's focus and one before the Store or the trophies open, standby and a lost unlock hide both |
| Store: installers | `InstallersTest` (a local socket answering OrbisLink's fixture replies) | Remote Package Installer, nexHEN, DPI v2 and Prospero Manager: requests, progress, refusals in words, a reply they do not know, one cut short, a silent port; which of them answers, only by readings, and what is no answer (a page, another's `/state`, one too long, too slow, nested without end or not JSON to the letter); a port that says nothing waited for once; the staged file's server: ranges, HEAD, only its path and its console |
| Store: jobs | `StoreWorkTest` (a console's disk in memory), `NexhenPs5Test`, `StoreJobsTest` | a package whole and verified before the installer hears of it; MD5, magic, its size on the console, no MD5 and no size, a resumed download and one resumed from another file; the installed version removed only after that; staging cleared after success, failure, cancel and an earlier run; the console lost in the middle, and one failed poll that is not that; a cancel in the first second with the real nexHEN client, and one it does not take; the staged file kept once DPI v2 or nexHEN may be reading it, also by the next run, and nothing of another device deleted nor written over; what is left listed with whose it is, and deleted one at a time while it is still what was listed; app folders: SHA-256 and title ID before going live, hostile names, damage, an archive swapped after its list was read; the user's files on an update: carried over, said when they stay and never deleted, nor is any earlier copy, each named at the end; nothing replaced when the app's folder changed meanwhile, down to the bottom; a file moved only onto a free name, looked for right before; copies that a later update is taking from keep their names; also when the app wrote its own since, every request of an update failing in turn (seven ways, from ten starting states), random series of updates, every copy the PC's Store may leave, an older file never in a newer one's place, the app put back when the new one cannot take its place, changed kinds, folders that cannot be read, `..` inside names, links, also as the PS5's servers list them (as what they lead to: nothing outside the app's folders moves or goes); removal, and one whose answer is lost; one job at a time, cancel, progress |
| Activity of the other devices | `ConsoleActivityTest` (a console's disk in memory), `FtpClientTest` (`:remoteplay`) | the table of cases the PC app runs too (the same file, by its SHA-256): cut, newer, hostile and false files, each limit at its edge and over it; what does not fit counted; written beside and renamed, the old one deleted only after a refusal, nothing on another console, a failure said and never thrown; eight files a turn, 32 in all, none keeping the places; missing for a moment, two bad readings, a listing too long, and no news by count, two readings and 40 s, those without an answer too, but only for a page that shows it; a server with no room for a connection asked again for a few seconds by a client that was told to, nothing sent twice |
| What this TV says of its jobs | `TvActivityTest` (jobs on real threads, a console's disk in memory) | each operation with what it touches, before its first step, at each change, every 10 s and at its end; a package that cannot be followed handed, and so while it is on its way; the history there kept, an earlier run's unfinished job not confirmed, a history that did not come not written over; a write that fails or hangs holds nothing up, and the end is said later; nothing without FTP, on another console or by looking; another device on the same title or path asked about before anything is written, once, and again only for what is new, also when both begin at once; one without news; what cannot be known told and stopping nothing; a leftover in use not deleted, and one that a device only waits for asked about; over the real FTP client, no job lost on a server that takes one connection, whichever way it turns the next away, nor held up by one that never answers; one history whatever port the console answers on, kept also when the app closed between the delete and the rename |
| On another device | `OthersScreenTest` (Robolectric; a console's disk in memory), `StoreAppTest` | under way first, then the newest 10 that ended; a reading moves nothing under the focus, and a job that goes gives it to the next; the sheet with where it can be stopped and only Close; long, hostile and empty titles on one line; whole at each size with text at 1.3, in both languages, at 720p; the console read every 5 s with the page in front, not in the background, during Remote Play or while another page reads it, also while a job runs there, and nothing written; opened from More and back to it, and not offered without FTP |
| Settings › Storage | `StorageScreenTest` | the list with whose it is and its size; one deleted only after the question, with the focus on Cancel; one that grew stays; a console each; the list waits for a Store job; the date as the TV writes it; what another device uses not deleted, and the question about one that gave no news |
| Store: order | `DownloadCountsTest` | counts asked one every 3 s, kept a week, left alone after three refusals; both stores together, most downloaded, then by name |
| Store: page | `StoreScreenTest`, `StoreViewModelTest` (Robolectric; jobs on real threads) | the words and focus of every state; the filters, each whole and within reach when they take two lines, on one that scrolls at Large, and the console's own; PKG-Zone's sizes with the language's decimal mark; the quiet line while the list is read again; focus back on the card, or on the first one or the filter when it is gone; a filter that goes while focused; an app that shares its title ID asks more before it takes a folder's place; the focus kept on its card by a list read again in another order; a sheet closed over a page without a list leaves its button focused; the list still under a sheet that changes step; the focus back on a filter when a job's sheet came over it; a list that could not be read again says so, in one line with a store that was not read either, and is read again from there; at Large, both stores' notices in one line, and none while the list is read again; the safe answer first; nothing offered that this installer cannot do; Up shows long text's start; Back closes the sheet and the job goes on, a line at the top with how far it is that opens it again; stopping asks first, giving up one that waits does not; what is asked while another console's job runs begins after it, in order, also with its page closed; a device at work on one line that moves nothing; a job that cannot be stopped; a removal that says so from its first moment, also while it waits; a failure asks the console again; the question about another device, its safe answer focused, and the same question when the page opens later |
| Store: several consoles | `SeveralConsolesTest` (a disk in memory for each console, the real jobs), `StoreScreenTest`, `StoreAppTest`, `ScreenshotTest.several*` (opt-in, 2.5) | none ticked and no choice kept; each row's reason; the others looked at once each and in turn, not in Remote Play nor while a job runs there, one the app is not for never, nothing written on one only looked at; a job each, where one that fails or asks stops no other and can be answered or chosen again; ends and questions kept with the page closed, also two of one console; another console at the address of a chosen one left as it was; one stopped here or on all, also one begun alone, and never a removal or another app's; the installed package replaced only where there is one; the focus neither moved, hidden nor lost by what arrives, under a question too; a tick said as such |
| Store: placement | `StoreAppTest`, `NoStoreAppTest` (Robolectric, whole app); `ContrastTest` | on an unlocked console's card only; a silent installer said on the page and found by Try again once it answers; Back returns to its button; with 60 apps, the focus back on a card the new order moved off the screen, and on the one it was on when a job closed while it ran ended, the TV kept awake until then, on other pages too, and while a job waits for a reading; a job left running found again on coming back, and its end said once; a lost unlock ends on the card with one message; the row of six at Medium and Large over every backdrop |
| Store: looks | `ScreenshotTest.store*`, `others*`, `hero*Actions*` (opt-in, 2.5) | every state in English and Portuguese at Medium with text at 1.0 and 1.3, and at Large with 1.0, 1.15 and 1.3, a store and the console unread one at a time and together, and both stores refused, kept or unreadable: the focused control whole in view, a confirmation's second answer too, also when a description comes late; the hero's row with four, five and six buttons, with NOVA and with Send NOVA-HEN, at each size with text at 1.0 and 1.3, no word cut and More whole |
| Store: official tools | `OfficialToolsTest` | off in a release build and on a PS4, etaHEN's folder only when etaHEN answers and none when nobody knows, each takes its own file and has its own name on the console, a picture is a small PNG and never stops anything, no hash, a changed hash, asked per version, nothing on the console but the file; a new one that does not get its name leaves the earlier one; a file of the user's named `<tool>.old` stays |
| Native | `libchiakijni.so` exports only `Java_*` (checked with `llvm-nm`); `video_header_test` (host): which samples are kept as the codec header for a codec started late (H.264 SPS, HEVC VPS/SPS, never a slice), 3- and 4-byte start codes, short buffers, a newer header replacing the old; `mic_test` (host): mono to stereo for the Opus encoder, silent frames, and the microphone on/off control payload; on a made-up MediaCodec (`fake/`): `video_decoder_test` and `audio_decoder_test`, a decoder that dies is not asked again and is told, or made again at most once a second; `session_jni_test` (`session-jni.c` with chiaki's video receiver), when a full frame is asked for: once for a new decoder when nothing fails, once a second while the picture stands still and the video arrives | host |
| OpenSSL 3.5 | `openssl_test` (host), `CredentialStoreTest.registrationsSavedBeforeOpenSsl35AreReadUnchanged`, `CreditsTest` | built from the APK's tarball, SHA-256 and options (`remoteplay/src/main/cpp/openssl.cmake`), the linked version read at run time, and each ABI's in CI; against bytes that chiaki-lib gave with 1.1.1w (`openssl-1.1.1w.txt`): registration request, session keys, key exchange, stream encryption and GMAC, for a PS4 and a PS5; a session with a registration saved before, against a fake console on 127.0.0.1 that sends 1.1.1w's bytes, up to "connected" and the controller's first state; a registration file written before the change read unchanged |

**OpenSSL 3.5, to try on the PS4, in this order** (only a TV and a console show it): update the TV without
uninstalling; open Remote Play with the registration already saved; play a few minutes; rest mode, and wake it from the
TV. Only then forget the console and register it again.

Experimental features are tested with their switch on in the JVM tests (for example `OrbisLinkTvAppTest` sets
`transferEnabled`), and `GamepadConsoleTest` checks a default build offers none of them. To try "Receive registration
from PC" in an app, build debug with `-PexperimentalTransfer=true`. A release build has it only as a `vX.Y.Z-dev.N`
pre-release built with `-PtransferInPrerelease=true` (the Release workflow passes it when the repository variable
`ORBISLINKTV_TRANSFER_IN_DEV` is `true`); the build refuses that flag with a stable tag or none. It stays experimental until it has been tested on a real TV and console and an independent review has no open points.

The NOVA page (a registered console's page > NOVA: its state, connecting, reconnecting, updating, pairing, the free
space, the notices and the details) rides the same two switches (`BuildConfig.NOVA_ENABLED`). Only a
build that has it allows cleartext traffic (NOVA Bridge v1 is `ws://`, no TLS); its credential is kept per console in
the Keystore-encrypted, never backed up `EncryptedCredentialStore`. Tests: `NovaScreenTest` (pairing, wrong and expired
code, a dropped pairing, status and events, a lost connection, with the real client over an in-memory Bridge; and every
state of the page on its own, in both languages, at each size and with large text: its row in order and equal in width,
the cable's ends level, nothing cut, covered or past the safe area, walked by the remote; the second press ignored after a
label changes; the sheets, the switches, the disks and when the cable moves), `ContrastTest` (its text over the brightest
frames, with the cable's glow; `ScreenshotTest` checks both again with the real fonts),
`NovaAppTest` (opened from the console page, where one OK sends NOVA and asks once, the top bar only with the focus on it, also at Large, Back returns to its button) and `NovaOffByDefaultTest` (a default build has
no NOVA button and no cleartext). Screenshots: `docs/screenshots/nova-status.png`, `docs/screenshots/nova-pair-code.png`.

Putting NOVA on the console (docs/design.md "NOVA on the console") is tested against a made-up GitHub, FTP server, loader
and Bridge; nothing of it has run on a console:

| What | Test | Proves |
|---|---|---|
| Release | `NovaReleasesTest` | manifest, size, hash, type, version or address wrong: nothing kept; a newer release downloaded; the same version with another hash refused; a kept file tampered with refused; a stable build cannot reach any of it |
| Settings | `NovaConfigTest` | the connection cut at each FTP command leaves a whole file or a whole backup; another app writing in between, also in the 5 s after; values that are not the ones last saved asked about; keys kept; what is not schema 2 left alone |
| Sending | `NovaSetupTest`, `LoaderSessionTest` | every refusal sends nothing; two apps with one NOVA; a file that finds another running ends at once and says it; cancel before and after the console is touched; the code and the secrets in no log |
| Page | `NovaPanelTest`, `NovaViewModelTest` | the table of states and actions; one login each time, none after a refusal; the free space's timing; the switches; the notices' permission; the code's time and tries; one press sends to a PS4 and a PS5, asked the first time only, and nothing beside a NOVA that is there, nor beside one sent before that may run unseen, nor beside what does not say whether it is one, which is checked again, nor when the page is shown again or made anew |

To try on a console, a PS4 first (NOVA was tried on one from the PC, never on a PS5): connecting with no NOVA there, and
with the PC's running; the code on the console's screen, a wrong one and one left to run out; both choices turned on, and
the three steps until they work; the free space against the console's own; the test notice; an update after a restart;
Reconnect with no internet; the console switched off in the middle of each stage; the page from the sofa, with the remote
and with TalkBack.

The Store, to try on a console (nothing of it has run on one): an app on two consoles at once, one of them switched off halfway; the PS4 with the GoldHEN and nexHEN folders, under each of them and with the installer closed; what a PS5 with etaHEN's DPI v1 on shows when 9090 is asked; Remote Package Installer fetching the staged file from the
TV (parallel ranges over the console's FTP server, speed, whether it accepts the address); the same with a PS5's
nexHEN; DPI v2, Prospero Manager and a PS4's nexHEN installing from `/data/orbislink/staging`; `/user/app/<ID>/app.pkg` growing during a DPI v2 install; `SITE CHMOD 777` on each FTP
server; a catalogue app starting after the move, and its icon after a removal; uninstalling through Remote Package
Installer before an update; the console switched off in the middle of each stage; a nexHEN
install cancelled halfway, and how long its item stays in the list; an update of a catalogue app with files of the
user's, names with `..` inside and links among them (what each FTP server answers to RMD of a full folder and of a link, and renames across disks). Not checked either: reading PKG-Zone's
list with Android's own SQLite (the unit tests have no native SQLite; they start at the rows). Of the activity files: what each FTP server answers to a
rename over a file and to `SITE CHMOD 777` on the folder, whether its dates move at each write, how long the reading before a job takes, two devices that begin in the same second, and whether a reading every 5 s beside an upload slows it or is refused a connection.

### The Trophy Vault's logic (`:trophies`)

*Automated tests passed* only: every console here is made up in the test (`Fixtures.kt`: "PlayerOne", "Jogo de Exemplo",
`NPWR00000_00`), and no real trophy file is in the repository. Rules: docs/design.md, "Trophy Vault".

| What | Tests | How |
|---|---|---|
| Read-only | `TrophyFtpReadOnlyTest` | the FTP interface and its implementation have exactly five read operations and no name like a write; no trophy source calls any of the shared client's writes, which are all it offers beyond its seven reads; a loopback FTP server records every command of a whole PS4 and a whole PS5 read (availability, lists, pictures): no STOR, STOU, APPE, DELE, RNFR, RNTO, MKD, RMD, SITE, nor anything but login, listing, size and reads; Try again too |
| PS4 | `Ps4TrophiesTest` | users, progress, counts and the PC's grade mapping from a generated `trophy_local.db`; the temporary copy gone after a read, a damaged file, a console lost mid-download, and one left by a killed app; no room for the copy is an unread list, not a lost console; pictures from the loose PNGs, else the plain PNG entries of `TROPHY.TRP` (flagged encrypted, or not a PNG: never shown); a list not read asked for again, and no other user's |
| PS5 | `Ps5TrophiesTest` | sets, texts in the chosen language, earned and date; a damaged set skips only itself; a folder of sets the console refuses is an unread user, not a missing one; the PS4 games' folder refused is no game unread; the size limits; one read at a time; PS4 games on a PS5 are reported not supported and their files never asked for; Try again asks only for the games not read, once each, keeps the others as they were, and works or fails again; the console lost at each of its requests |
| Formats | `TrophyFormatsTest` | every truncation, 9000 mutated files (fixed seed), counts, sizes and offsets that overflow, JSON nested 200 000 deep: read as nothing, never an exception |
| Console lost | `Ps4TrophiesTest`, `Ps5TrophiesTest` | the console gone after each request in turn gives `ConsoleLost`, for lists and pictures |
| Availability | `TrophyAvailabilityTest` | the Payloads page's FTP not answering (NOVA alone included) is "no" with nothing sent; then the trophy folder decides |
| Privacy | `TrophyPrivacyTest` | no logging or printing call in the trophy sources; the types' `toString()` has no user name or ID |
| PS5 gate | `Ps5TrophiesGateTest` (`:app`), `Ps5TrophiesTest` | `BuildConfig.PS5_TROPHIES_ENABLED` is false by default and rides the two switches above; without it a PS5 is asked nothing. By hand: `ORBISLINKTV_KEYSTORE_FILE=/dev/null ./gradlew -PreleaseTag=v1.2.3 -PtransferInPrerelease=true help` must fail |

`:trophies` is the only module whose tests have Robolectric's native runtime (`nativeruntime-dist-compat`, 165 MB, needed
by the real SQLite; the owner's decision); the others exclude it. The CI keeps that one file in its cache,
under a key made from `gradle/libs.versions.toml`; it is checked against its SHA-1, which Gradle
compares with Maven Central's, and downloaded when it is not there or differs.

Its screens (`:app`, example data only):

| What | Tests | How |
|---|---|---|
| Focus and Back | `TrophiesScreenTest` | remote keys only: one user goes straight to the games; Back lands on the user, game or trophy left, also far down a list of 300; every state has a focused control; a long sheet opens at its name with Close in view, and scrolls to its end and back; the pivot never cuts a control that fits |
| Hidden | `TrophiesScreenTest` | the name and description are nowhere on screen and the picture is not asked for until Show it; hidden again once closed |
| States | `TrophiesScreenTest` | reading (user and game by number), empty, a user not read, one with some games unread (Try again), the users not listed, console lost, PS4 games on a PS5, PS5 test notice, PS5 not in this build; Try again keeps the list, and the focus on its game when more come before it, fails again, is left for the users or for a game |
| Reading | `TrophiesViewModelTest` | lost and tried again, leaving stops the read, a picture and its absence asked once, a lost picture asked twice, no name or ID logged or printed; Try again pressed twice is one read, keeps what was read when the console is lost, closes when it is no longer unlocked, and stops when the vault is left |
| Placement | `TrophiesAppTest`, `NoStoreAppTest` (Robolectric, whole app); `ConsolesViewModelTest`, `TrophyAvailabilityTest` | after the Store on an unlocked console's card only; Back returns to its button; a lost unlock ends on the card with one message; still unlocked, Try again; asked about only after the unlock's answer, never while the vault reads |
| Looks | `ScreenshotTest.trophies*` (opt-in, 2.5) | every screen and state in English and Portuguese at font scales 1.0 and 1.3, at the Medium and Large interface sizes, with no text cut but long ones on a card; a focused card and its ring whole under a two-line name, and a card whole under a page's four lines |

To check on a console, nothing of it seen yet: on a PS4, that `ICON0.PNG` and `TROPnnn.PNG` are loose in
`/user/trophy/conf/<set>`, else that the entries of `TROPHY.TRP` serve; on a PS5, that etaHEN's FTP (1337) and ftpsrv's
(2121) list `/user/trophy2/nobackup/conf`, `/user/home/<user>/trophy2/nobackup/data`,
the earned flag and date of a trophy really earned (one source only; the date is read at 0x20 of its record, or at 0x30 when that is zero), and whether `trophy/data/sce_trop` exists for a
user without PS4 games.

Not covered by any automated test (needs hardware): MediaCodec decoding, AudioTrack output (Bluetooth routing), real Opus parameters, rumble
strength on a real pad, which layout (Android or generic) a given TV's system gives a DualSense and whether the guess and the calibration read it right, and the whole session against a
console. The decoders were only compiled.

## 11. Seen on a real TV (reports from the owner)

A lower level than *Device verified*: the owner saw it on a real TV, without the evidence that level asks for
(`ro.build.version.*`, steps, photo or logcat). Everything not listed here stays *Build verified* or *Automated tests passed*.

| Date | What | TV | App build | Result |
|---|---|---|---|---|
| 2026-12-13 | Stream picture shifted right and down and cut off (fixed in `cd62872`) | Xiaomi Mi Box, 1080p | v0.1.0-dev.7, as the owner recalls it (not confirmed) | Fixed: seen on a real TV |
