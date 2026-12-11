# chiaki-ng audit and OrbisLink integration — Sprint 0 (Agent B)

- Date: 2026-12-06. Mode: read-only, no builds, no network.
- Audited submodule: `third-party/chiaki-ng` of the OrbisLink repository, commit `a9a2805` (v1.10.0; `git describe` gives `weekly-canary-release-b15d302…-3-ga9a2805`).
- Nested submodules (`git submodule status`): `third-party/nanopb` (nanopb-0.4.9.1, `pb.h:68`), `third-party/curl` (8.11.0-DEV, `include/curl/curlver.h:35`), `third-party/jerasure`, `third-party/gf-complete`, `android/app/src/main/cpp/oboe`, `test/munit`, `switch/borealis`, `third-party/cpp-steam-tools`. All have content at this moment. On a first `ls` they were empty; they were probably initialised in parallel.
- Paths relative to `chiaki-ng/` unless stated otherwise. `OL/` = the OrbisLink repository root.
- Legend: **[C]** confirmed in the code read; **[I]** inference or external knowledge, to be validated.

---

## 1. Map of chiaki-lib for a PS5 client

### 1.1 Build and `CHIAKI_*` options (root `CMakeLists.txt`)

| Option | Line | Note |
|---|---|---|
| `CHIAKI_ENABLE_ANDROID` | 15, 286 | When ON, adds `android/app` (the old JNI). It also turns off the libevent requirement in `lib/CMakeLists.txt:174` [C] |
| `CHIAKI_LIB_ENABLE_OPUS` | 19 | Enables `opusdecoder.c`/`opusencoder.c` (guards `#if CHIAKI_LIB_ENABLE_OPUS` in `src/opusdecoder.c:4`, `src/opusencoder.c:4`) [C] |
| `CHIAKI_ENABLE_RUDP` | 21 | Declared, but I found no other use: `holepunch.c` is always compiled (`lib/CMakeLists.txt:90-92`) [C] |
| `CHIAKI_ENABLE_FFMPEG_DECODER` / `_PI_DECODER` | 27-28, 158-191 | Optional. Android does not use them [C] |
| `CHIAKI_LIB_ENABLE_MBEDTLS` | 29 | Alternative to OpenSSL (the Switch uses it) [C] |
| `CHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT` / `_JSONC_` / `_MINIUPNPC_` | 31, 38-39; includes 127, 197, 201 | Download and build deps at configure time (see §1.3) [C] |
| `CHIAKI_USE_SYSTEM_NANOPB/JERASURE/CURL` | 35-37 | Android uses the submodules [C] |
| Python 3 | 114 | Mandatory (nanopb generator) [C] |

`lib/include/chiaki/config.h` is versioned (`git ls-files`) with `OPUS 1`. The generated one goes to `${CMAKE_CURRENT_BINARY_DIR}/include` (`lib/CMakeLists.txt:124-125`) and comes first in the include path (`:125` vs `:145`). A new JNI must keep this order, otherwise it picks up the wrong `config.h` [C].

### 1.2 Modules

| Area | Files | Main symbols | Notes |
|---|---|---|---|
| Init/common | `include/chiaki/common.h`, `src/common.c` | `chiaki_lib_init`, `ChiakiTarget` (`common.h:74-80`), `ChiakiCodec` H264/H265/H265_HDR (`common.h:98-101`), `chiaki_aligned_alloc` (`common.c:68`, `__ANDROID__` branch) | [C] |
| Discovery | `include/chiaki/discovery.h`, `src/discovery.c` | PS4 port 987 and PS5 port 9302 (`discovery.h:24-29`); `chiaki_discovery_init/send/thread_start[_oneshot]` (`:89-106`); `chiaki_discovery_host_is_ps5` (`:76`); `chiaki_discovery_wakeup` (`:112`, `discovery.c:474-476`) | [C] |
| Discovery service | `include/chiaki/discoveryservice.h`, `src/discoveryservice.c` | `chiaki_discovery_service_init/fini` (`:51-52`). Pings both ports (`discoveryservice.c:214-258`) | [C] |
| Registration | `include/chiaki/regist.h`, `src/regist.c` | `ChiakiRegistInfo` (`regist.h:21-47`: target, host, broadcast, `psn_online_id`/`psn_account_id`, pin, `console_pin`, `holepunch_info`); `ChiakiRegisteredHost` (`:49-62`: `rp_regist_key`, `rp_key`, `server_mac`…); `chiaki_regist_start/stop/fini` (`:89-91`). TCP 9295 (`regist.c:26`) | [C] |
| Session | `include/chiaki/session.h`, `src/session.c` | `ChiakiConnectInfo` (`session.h:75-92`); `ChiakiEventType` with 17 types (`:156-174`); `ChiakiVideoSampleCallback` (`:208`, returns false to request a keyframe); API `chiaki_session_init/start/stop/join/fini`, `set_controller_state`, `set_login_pin`, `goto_bed`, `toggle/connect_microphone`, `keyboard_*`, `go_home` (`:283-301`); inline setters for event/video/audio/haptics/display sink (`:303-337`). Flow in `session_thread_func` (`session.c:430`): optional holepunch (`:450-470`, `:571-594`) → ctrl (`:522`) → senkusha (`:621-627`) → stream (`:682`) | [C] |
| Ctrl (TCP 9295) | `src/ctrl.c`, `include/chiaki/ctrl.h` | `SESSION_CTRL_PORT` (`ctrl.c:32`); `ctrl_enable_features` sends ENABLE_DUALSENSE_FEATURES if `enable_dualsense` (`:851-859`); reduces codec/resolution for PS4 (`:1440-1459`); calls `display_sink.cantdisplay_cb` **without checking for NULL** (`:995`, `:1005`, `:1467`) | Critical for the JNI, see §2.9 [C] |
| Senkusha (UDP 9297) | `src/senkusha.c:29` | MTU/RTT measurement | [C] |
| Takion/StreamConnection (UDP 9296) | `src/takion.c`, `src/streamconnection.c`, `src/gkcrypt.c`, `src/rpcrypt.c`, `src/ecdh.c`, `src/fec.c`, `src/frameprocessor.c`, `src/videoreceiver.c`, `lib/protobuf/takion.proto` (proto2, nanopb) | Port (`streamconnection.c:31`). Creates the audio, haptics and video receivers (`:182-208`). Dispatch of RUMBLE/PAD_INFO/TRIGGER_EFFECTS data (`:425-443`). AV packets: video, haptics or audio (`:1235-1241`). `controller_type` becomes DUALSENSE if `enable_dualsense`, otherwise DUALSHOCK4 (`:1129-1131`) | [C] |
| Controller state | `include/chiaki/controller.h`, `src/controller.c`, `feedbacksender.h`, `orientation.h` | `ChiakiControllerButton` with 16 bits (`controller.h:15-33`); analogue L2/R2 (`:37-42`); `ChiakiControllerState` (`:52-73`): int16 sticks, uint8 triggers, 2 touches, gyro/accel/orient; `chiaki_controller_state_*` (`:75-93`); `chiaki_feedback_sender_set_controller_state` (`feedbacksender.h:45`); `chiaki_session_set_controller_state` (`session.c:339-349`) | [C] |
| DualSense features | `session.h:135-148, 196`; `streamconnection.c:466-493, 598-640`; `audioreceiver.c:141-176` | Events `RUMBLE`, `TRIGGER_EFFECTS` (2×10 bytes + type), `HAPTIC_INTENSITY`, `TRIGGER_INTENSITY`, `LED_COLOR`, `PLAYER_INDEX`, `MOTION_RESET`. Haptics reach `haptics_sink.frame_cb` as undecoded bytes (`audioreceiver.c:158-176`) | [C]. The format (3 kHz PCM) is inferred from the GUI (`gui/src/streamsession.cpp:31`) [I] |
| Audio | `audioreceiver.h:16-28`, `opusdecoder.h`, `opusencoder.h`, `audio.h` | The sink receives Opus (`audioreceiver.h:20`). `chiaki_opus_decoder_*` delivers int16 PCM. The microphone uses `chiaki_opus_encoder_header/frame` | The decoder and the encoder only exist with `CHIAKI_LIB_ENABLE_OPUS` [C] |
| Video | `session.h:48-71`, `src/launchspec.c:78-82`, `include/chiaki/video.h`, `ffmpegdecoder.h:55-61` | Presets up to 1080p (`session.c:92-136`, which fixes `codec = H264` at `:94`). The launchspec asks for `"videoCodec":"hevc"` and `"dynamicRange":"HDR"` depending on the codec. I found no 1440p/4K presets, not even in the GUI (`gui/src/settings.cpp:451-459`) | [C] |
| Display sink | `ctrl.h:21-29` | `ChiakiCantDisplayCb`: the console is showing content that cannot be streamed (video apps) | Mandatory in practice (see above) [C] |
| Holepunch/remote PSN | `include/chiaki/remote/holepunch.h`, `src/remote/holepunch.c` (6329 lines), `rudp.c` | `chiaki_holepunch_list_devices` and `_session_init` need `psn_oauth2_token` (`holepunch.h:96-99, 193-194`). PSN endpoints (`holepunch.c:102-110`) and `wss://…/np/pushNotification` (`:2164`) via curl WS; UPnP via miniupnpc. On Android it uses `select()` instead of libevent (`:56-58`, `:4098`, `:4413`) | [C] |
| Threads | `src/thread.c` | Own timed join for Android, because Bionic has no `pthread_timedjoin_np` (`:16-25`, `:312+`) | Already designed with Android in mind [C] |

### 1.3 Native dependencies

| Dep. | Used in | Mandatory for LAN? | How the chiaki-ng Android build obtains it | Version |
|---|---|---|---|---|
| OpenSSL (libcrypto) | `ecdh.c:11-15`, `gkcrypt.c:15-17`, `rpcrypt.c:9-10`, `random.c:10`, `aia_openssl.c` | Yes | `cmake/OpenSSLExternalProject.cmake:10-37`: downloads `openssl-1.1.1w.tar.gz` and builds per ABI | **1.1.1w, unsupported** (the EOL is [I]) |
| libcurl (HTTP_ONLY + WebSockets) | `aia.c:13`, `aia_openssl.c:4`, `holepunch.c:53` | Yes, because `holepunch.c` and `aia.c` are always compiled and `lib/CMakeLists.txt:188` links `CURL::libcurl` | Submodule `third-party/curl` (`third-party/CMakeLists.txt:58-91`) | 8.11.0-DEV |
| json-c | `holepunch.c:59-61` | Yes (link) | `cmake/JsoncExternalProject.cmake:11` (download) | 0.17 |
| miniupnpc | `holepunch.c:62-64` | Yes (link) | `cmake/MiniupnpcExternalProject.cmake:11` (download) | 2.2.8 |
| nanopb + Python 3 | `streamconnection.c:22-25`, `senkusha.c:14-17` | Yes | Submodule | 0.4.9.1 |
| jerasure + gf-complete (FEC) | `fec.c:5-6`, `frameprocessor.c:7`, `common.c:9` | Yes | Submodules, built without NEON (`third-party/CMakeLists.txt:35` "TODO: support NEON") | — |
| Opus | `opusdecoder.c`, `opusencoder.c` | No (can be disabled) | Disabled on Android (`android/app/build.gradle:42`) | — |
| libevent | `holepunch.c:57` | Not on Android (`lib/CMakeLists.txt:174`) | — | — |
| FFmpeg | `ffmpegdecoder.c` | No | Disabled (`build.gradle:40`) | — |

Conclusion [C]: even on LAN only, chiaki-lib always brings OpenSSL, curl, json-c, miniupnpc, nanopb and jerasure. The Android build downloads at configure time (OpenSSL, json-c and miniupnpc by URL), so it needs network or a cache.

### 1.4 Ports

987/UDP (PS4 discovery), 9302/UDP (PS5 discovery), 9295/TCP (ctrl and registration), 9296/UDP (stream), 9297/UDP (senkusha) [C]. Local 9303-9319 (`discovery.h:28-29`).

---

## 2. chiaki-ng Android app (`android/`)

### 2.1 Identity and toolchain [C]

| Item | Value | Source |
|---|---|---|
| applicationId / namespace | `com.metallic.chiaki` (inherited from the original Chiaki) | `app/build.gradle:23,28` |
| versionCode / versionName | 12 / extracted from CMake (1.10.0) | `:16-20, 31-32` |
| compileSdk / minSdk / targetSdk | 35 / 24 / 35 | `:24, 29-30` |
| NDK / CMake | 28.2.13676358 / 3.22.1 | `:25, 72` |
| AGP / Kotlin / KSP | 8.7.3 / 1.9.24 / 1.9.24-1.0.20 | `gradle/libs.versions.toml:2-4` |
| Gradle wrapper | 8.11.1 | `gradle/wrapper/gradle-wrapper.properties:5` |
| JDK | 17 | `app/build.gradle:60-67` |
| ABIs | No `abiFilters`, so all those of the NDK (armeabi-v7a, arm64-v8a, x86, x86_64) | Absence in `app/build.gradle`. Exact list [I] |
| STL | `c++_shared` | `:48` |
| 16 KB | `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` + `-z max-page-size=16384` | `:49-50` |
| Signing | Only if `local.properties` has `chiakiKeystore*`; otherwise "Signing not enabled" | `:77-104` |
| Release | R8 `minifyEnabled true`, `-dontobfuscate`, `-keep class com.metallic.chiaki.** { *; }` | `:81-86`, `proguard-rules.pro` |
| Deps | AppCompat, Material, ConstraintLayout, RecyclerView, Preference, Lifecycle (LiveData/ViewModel), Coroutines, Room 2.6.1 (KSP), Moshi, Oboe 1.10.0 (prefab) | `app/build.gradle:111-133`, `libs.versions.toml` |
| JNI CMake | `chiaki-jni` SHARED: `chiaki-jni.c`, `log.c`, `video-decoder.c`, `audio-decoder.c`, `audio-output.cpp`; links to `chiaki-lib`, `log`, `mediandk`, `android`, `oboe::oboe` | `app/CMakeLists.txt:6-25` |

The submodule `android/app/src/main/cpp/oboe` is declared in `.gitmodules`, but the build uses the Oboe prefab (`app/CMakeLists.txt:24`, `build.gradle:57,133`). It is a leftover [C].

### 2.2 Architecture [C]

- **UI:** Views/XML + ViewBinding (`build.gradle:55-56`, `res/layout/*.xml`, 15 layouts). **It does not use Compose.** Activities (`AndroidManifest.xml:39-71`): `main.MainActivity` (launcher with `LEANBACK_LAUNCHER`, `:42-46`), `stream.StreamActivity`, `settings.SettingsActivity`, `regist.RegistActivity`, `regist.RegistExecuteActivity`, `manualconsole.EditManualConsoleActivity`.
- **Android TV:** `android.software.leanback` and `touchscreen` with `required=false` (`:5-10`), `isGame` and `banner` (`:21-22`). There is no D-pad navigation designed for TV beyond this (I did not analyse the layouts in detail).
- **ViewModels:** `MainViewModel`, `StreamViewModel` (`stream/StreamViewModel.kt:14`), `RegistViewModel`, `RegistExecuteViewModel`, `EditManualConsoleViewModel`, `Settings*ViewModel`.
- **Persistence:** Room v2 with `RegisteredHost` and `ManualHost`, migration 1→2 (`common/AppDatabase.kt:11-49`). DAOs with `Flow`/`suspend` (`common/RegisteredHost.kt:81-97`). Preferences in SharedPreferences (`common/Preferences.kt`). The keys (`rp_regist_key`, `rp_key`) stay in plain text in SQLite (`AppDatabase.kt:28`).
- **Recent modernisation:** commits "Android Phase 0–4" (AGP 8.7, Kotlin 1.9, RxJava2→Coroutines/Flow, kapt→KSP, targetSdk 35, edge-to-edge, 16 KB, Oboe 1.10.0), integrated via PR #791 (`git log -- android`).

### 2.3 JNI API [C]

Prefix `Java_com_metallic_chiaki_lib_ChiakiNative_` and Kotlin classes accessed by `FindClass` in `com/metallic/chiaki/lib` (`cpp/chiaki-jni.h:8-9`). Kotlin declarations in `lib/Chiaki.kt:75-103`.

| Native | `chiaki-jni.c` | Does |
|---|---|---|
| `JNI_OnLoad` | 78-87 | Global log + `chiaki_lib_init` |
| `errorCodeToString` / `quitReasonToString` / `quitReasonIsError` | 103-116 | Utilities |
| `videoProfilePreset` | 118-125 | Lib preset + chosen codec |
| `sessionCreate` | 209-366 | Reads `ConnectInfo` by reflection, creates the video and audio decoders and Oboe, calls `chiaki_session_init`, sets the event, video and audio callbacks |
| `sessionFree/Start/Stop/Join` | 368-405 | Lifecycle |
| `sessionSetSurface` | 407-411 | Connects the `Surface` to MediaCodec |
| `sessionSetControllerState` | 413-454 | Copies `ControllerState` field by field (via `GetFieldID`) |
| `sessionSetLoginPin` | 456-462 | PIN |
| `discoveryServiceCreate/Free/Wakeup` | 572-666 | Discovery service and wake-up |
| `registStart/Stop/Free` | 747-836 | Registration |

Native→Kotlin callbacks: `Session.eventConnected/eventLoginPinRequest/eventQuit/eventRumble` (`chiaki-jni.c:319-322`, `Chiaki.kt:360-378`), `DiscoveryService.hostsUpdated` (`:604`, `Chiaki.kt:456`), `Regist.event` (`:761`, `Chiaki.kt:530`) and the log callback (`log.c:105-116`). There is a small inconsistency: `discoveryServiceWakeup` returns `jint` (`chiaki-jni.c:659`), but Kotlin declares it as `Unit` (`Chiaki.kt:98`).

### 2.4 Video pipeline [C]

Synchronous NDK `AMediaCodec` (`cpp/video-decoder.c`):
- The MIME is `video/hevc` or `video/avc` (`:90`). It uses `createDecoderByType`, that is, the first available decoder, with no HW/SW choice (`:93`).
- The `AMediaFormat` only carries MIME, width and height (`:100-103`). **There are no low-latency flags** (`KEY_LOW_LATENCY`, vendor keys, priority, operating rate), no colour/HDR, and no `max-input-size`.
- Input: `dequeueInputBuffer` with a 10 ms timeout, on chiaki's video thread and with the mutex held (`:13`, `:154-181`). PTS goes up by +1 per sample (`:173`).
- Output: a thread that does `releaseOutputBuffer(render=true)` as soon as the frame comes out, without pacing (`:188-221`).
- Surface: `SurfaceView` (`StreamActivity.kt:119`, `StreamSession.kt:96-114`). Surface swap via `AMediaCodec_setOutputSurface` (`video-decoder.c:76-81`).
- The decoder only uses the H265 codec if it is a PS5 (`chiaki-jni.c:283-284`).

### 2.5 Audio [C]

- Opus is decoded by `AMediaCodec "audio/opus"`, not by libopus (`cpp/audio-decoder.c:107-122`). `configure`/`start` do not check the result ("TODO: check result"). The OpusHead and the CSD are sent as normal frames (`:134-160`).
- Output via Oboe (`cpp/audio-output.cpp:61-75`): `LowLatency`, `Exclusive`, I16, old `setCallback` API + `openManagedStream`. Ring buffer of 32×1024 B (`:12-15`), with zero-fill on underflow (`:107-111`).
- The error callbacks only log (`:116-124`). They **do not reopen the stream** when the audio device changes (HDMI/BT).
- **No microphone:** Opus is off, so there is no encoder, and the JNI does not expose `connect_microphone`.

### 2.6 Input [C]

- `session/StreamInput.kt` combines 4 sources: sensors, keys, axes and touch (`:17-44`).
- Keys (`:123-174`): `KEYCODE_BUTTON_A/B/X/Y`→Cross/Moon/Box/Pyramid, with a `swapCrossMoon` option; L1/R1/THUMBL/THUMBR/SELECT/START; `BUTTON_C` and `BUTTON_MODE`→PS (`:158-159`); digital L2/R2 (`:131-138`).
- Axes (`:176-205`): `AXIS_X/Y`, `AXIS_Z/RZ` for the right stick, `AXIS_LTRIGGER/RTRIGGER`, D-pad via `AXIS_HAT_X/Y`.
- **No DualSense detection** (not even vendor/product ID). The controller's physical touchpad **is not read**: there is only an on-screen touchpad, with 1920×942 (`Chiaki.kt:199-200`), whereas the DualSense has 1919×1079 according to the GUI (`gui/src/streamsession.cpp:35`).
- Motion comes from the **Android device's sensors**, not from the controller (`StreamInput.kt:58-110`). A TV box has no sensors [I].
- Rumble goes to the **device's** `Vibrator`, not to the controller's (`StreamActivity.kt:123-136`). On a box this does nothing [I].

### 2.7 PS5/HEVC/HDR [C]

- PS5 registration is supported (`regist/RegistActivity.kt:54-132`, `Target.PS5_1`). Discovery identifies a PS5 by protocol `00030010` (`Chiaki.kt:415`).
- HEVC is the default codec (`Preferences.kt:48`), with a maximum resolution of 1080p (`:24-27`), bitrate between 2000 and 50000 (`:116`).
- **HDR is not exposed**: `Preferences.Codec` only has H264 and H265 (`:36-40`) and the decoder does not configure HDR.

### 2.8 What the core supports and the JNI does not expose [C]

Comparison between the `ConnectInfo` fields filled in (`chiaki-jni.c:231-273`), the events handled (`:172-204`) and the sinks defined (`:349-354`):

| Core feature | Exposed in the JNI? |
|---|---|
| Display sink (`cantdisplay_cb`) | **No**, see §2.9 |
| `enable_dualsense`, haptics sink, TRIGGER_EFFECTS, LED, PLAYER_INDEX, intensities | No (`enable_dualsense` stays at 0) |
| Microphone (`connect_microphone`, `toggle_microphone`, encoder) | No |
| Keyboard (`enable_keyboard`, `keyboard_*`) | No |
| `go_home`, `goto_bed`, `request_idr` | No |
| `packet_loss_max`, `enable_idr_on_fec_failure` | No (stay at 0/false) |
| Remote PSN (holepunch), `auto_regist`, `console_pin` | No |
| Events NICKNAME, HOLEPUNCH, REGIST, KEYBOARD_*, VIDEO_FEC_FAILURE | Ignored |

### 2.9 Defects observed in the Android code [C]

1. **Probable crash with protected content.** The JNI never calls `chiaki_session_ctrl_set_display_sink`. `chiaki_session_init` does `memset(session,0)` (`session.c:177`), so `cantdisplay_cb` is NULL and is called in `ctrl.c:995/1005/1467`. OrbisLink documents the same crash: "a PS5 does as soon as it is showing YouTube" (`OL/src/orbislink/stream/session.cpp:213-215`).
2. `android_chiaki_video_decoder_set_surface(NULL)` locks `codec_mutex` (non-recursive, `video-decoder.c:26,62`) and then calls `kill_decoder`, which locks it again (`:31`). It also does `return` without unlock (`:64-72`). Deadlock risk when destroying the surface.
3. `android_chiaki_audio_decoder_frame` does `return` with the mutex locked when there is no input buffer (`audio-decoder.c:183-187`).
4. Oboe does not recover from errors or from a device change (`audio-output.cpp:116-124`).
5. `DetachCurrentThread` is called unconditionally after each callback (`chiaki-jni.c:206, 524, 733`; `log.c:115`). That costs an attach/detach per event [I] and is illegal if the callback runs on a Java thread [I: depends on where chiaki logs].
6. The session ends on every `onPause` (`StreamActivity.kt:163-167` → `StreamSession.kt:50-53`). Any system overlay on the TV forces a reconnect [I].

### 2.10 Maintenance status [C]

- There is no Android workflow in `.github/workflows/`.
- `docs/updates/planned.md:3` still says "Add Android port to `chiaki-ng`", that is, the app is not a product published by chiaki-ng.
- The toolchain was updated in 2026 (§2.2), but the JNI and the media pipeline seem to be from the original Chiaki (package `com.metallic.chiaki`). The core moved on (DualSense, mic, holepunch, display sink, FEC/IDR) and the JNI did not keep up.
- The UI is View/XML.

---

## 3. How the OrbisLink desktop uses chiaki-lib

### 3.1 Build [C]

- `OL/CMakeLists.txt:28`: `ORBISLINK_ENABLE_STREAM`. `:52-53` includes `cmake/ChiakiLib.cmake`. `:93-106` creates the lib `orbislink_stream` (static).
- `OL/cmake/ChiakiLib.cmake` **does not use chiaki-ng's root CMake** (`:3-15`). It calls `third-party/` and `lib/` directly (`:144-145`), with fixed version and options (`:33-58`): system curl, no external projects, Opus ON, FFmpeg mandatory (`:62-71`), deps checked by pkg-config (`:77-115`).
- Project rule: "without changing a line of chiaki-ng" (`:3-5`; `OL/docs/architecture.md:121`).

### 3.2 C++ wrapper (`OL/src/orbislink/stream/`) [C]

| Class/file | Role | Dependencies |
|---|---|---|
| `StreamSession` (`session.h:37-142`, `session.cpp`) | pImpl around `ChiakiSession`. `std::function` callbacks for frame (`AVFrame*`), state, PIN, PCM audio, rumble and display (`session.h:50-63`). `start()` (`session.cpp:387-579`), `stop()` with its own mutex against concurrent stops (`:581-630`). Controller with dedupe (`:726-753`), touch (`:342-381`), microphone (`:645-724`) | chiaki-lib, **FFmpeg** (`session.cpp:11,17-19`; `chiaki_ffmpeg_decoder_init` at `:446-471`; `AVFrame` in the public API, `session.h:10,50`), `common/log`, `common/tr` |
| `StreamDiscovery` (`discovery.h:70-93`) | static `probe`/`peek`/`scan`/`wakeup`. `scan` sends SRCH to the PS4 and PS5 ports for each broadcast/host (`discovery.cpp:222-282`) | chiaki-lib, `net/lan_scan`, `net/net_utils` (POSIX/Winsock sockets) |
| `StreamRegistration` (`registration.h:116-142`) | PIN + base64 Account ID → `StreamCredentials` (`registration.cpp:195-213`) | chiaki-lib |
| `CredentialStore` (`credentials.h:161-190`) | JSON in a file, in plain text: `registered-consoles.json` (`credentials.cpp:84-93`) | `common/json`, `settings/settings_store` |
| `account_id`, `chiaki_log_bridge`, `stream_trace`, `stream_types` | Account ID validation, log bridge, diagnostic trace, types | STL |

`ConnectInfo` configuration on the desktop (`session.cpp:431-510`): the preset fixes **H.264 always**, because `chiaki_connect_video_profile_preset` sets `codec=H264` (`lib/src/session.c:94`) and OrbisLink does not change it. Also `enable_dualsense=false` (`:507`), `packet_loss_max=0.05` and `enable_idr_on_fec_failure=true` (`:509-510`). The display sink is connected (`:524-527`). It does not use haptics or trigger effects (grep in `OL/src`). `OL/docs/status.md:120` says "the DualSense adaptive triggers are for later" and `:125` records that remote PSN was refused by decision.

**Threads:** the callbacks arrive on chiaki's threads. The Qt side uses `QMetaObject::invokeMethod(..., Qt::QueuedConnection)` (`OL/docs/architecture.md:149-151`) and detached `std::thread`s (`stream_controller.cpp:544, 569, 649, 700, 779, 1039, 1160, 1211`).

### 3.3 Portability to Android

| Piece | Portable? | Reason |
|---|---|---|
| `stream/discovery`, `registration`, `account_id`, `chiaki_log_bridge`, `stream_trace`, `stream_types` | **Yes, almost directly** [C: only STL, chiaki and POSIX; `common/tr.h` is a no-op macro]. Compilation on the NDK was not tested [I] | Needs `common/log`, `common/util`, `net/*` (STL/POSIX) |
| `stream/credentials` | Logic yes, storage no | Plain-text JSON file; on Android it should go to Keystore/EncryptedFile or DataStore [I] |
| `stream/session` | **Partial** | Coupled to FFmpeg (decoder, `AVFrame` in the API). It would have to be refactored to inject a video sample sink (MediaCodec), which touches the desktop |
| `qt/stream_controller` | No | QObject/QML, Qt timers. The one-click, wake and `RP_IN_USE` retry logic (`stream_controller.cpp:941-968, 1024-1180`) serves as a reference |
| `qt/video_bridge` | No | `AVFrame`→`QVideoFrame` (`video_bridge.h:4-8`) |
| `qt/audio_output`, `audio_input` | No | `QAudioSink`/`QAudioSource`/`QMediaDevices` |
| `qt/gamepad` | No | SDL2 (`gamepad.cpp:74-119, 148-154`). Rumble via `SDL_GameControllerRumble` (`:119`) |
| `qt/input_map` | No | Qt keys, `QHash`/`QSet` |

OrbisLink lessons already solved in the code, to carry over to the TV [C]:
- Mandatory display sink (`session.cpp:213-229`).
- Inverted semantics of `chiaki_session_toggle_microphone` (`:634-641`).
- The microphone frame must have exactly 480 samples (`:710-718`).
- Retry after `RP_IN_USE` (`stream_controller.cpp:941-968`).
- Reentrant `stop()` (`session.cpp:583-589`).
- Cleanup of the previous session after QUIT (`:390-406`).

---

## 4. Recommendation

| | A: adapt the chiaki-ng Android app | B: new Compose app + chiaki-lib + new JNI inspired by `chiaki-jni.c` | C: OrbisLink C++ core via JNI |
|---|---|---|---|
| Pros | A build baseline already exists (NDK, OpenSSL/json-c/miniupnpc, 16 KB, Oboe). Discovery, registration and session already work on LAN [I: not run] | Compose for TV from the start. Own package and architecture. Untouched submodule (same rule as OrbisLink). Fixes the defects of §2.9 by design. Can reuse the native files as a reference and the `cmake/*ExternalProject.cmake` modules | Reuses code already validated against real PS4/PS5 (discovery, registration, mic, PIN, retries) and shares the logic with the desktop |
| Cons | XML UI: for Compose for TV it is an almost total rewrite. Package `com.metallic.chiaki` tied to the JNI by `FindClass`/`JNI_FCN` (`chiaki-jni.h:8-9`). Requires forking the submodule or a copy. Inherits the bugs and gaps of §2.8 and §2.9 | More initial work on the JNI and media. Native build to assemble by hand (as in `ChiakiLib.cmake`) | `session.cpp` depends on FFmpeg and exposes `AVFrame`, so it forces refactoring desktop code. Drags in `orbislink_core` (json, settings, net). Brings no media, input or Android UI, which remain to be done anyway |
| Effort [I, rough estimate, 1 dev] | 3-5 weeks until usable on TV, almost all in UI and fixes | 4-7 weeks until LAN parity: native build ~1 wk; JNI+session+discovery+registration ~1-2; low-latency MediaCodec and Oboe ~1-2; input/DualSense ~1; the Compose UI advances in parallel | 3-6 weeks, plus the risk of regressions on the desktop |
| Risk | High (debt, fork) | Medium (new work, but controlled) | Medium-high (desktop↔TV coupling) |

**Recommendation: B, selectively reusing pieces of C.**

- New Compose for TV app and new JNI in C/C++, written from scratch but copying the useful patterns of `chiaki-jni.c` (`CreateResult`, `GlobalRef` of classes and methods, thread attach). Fixes from the start: display sink, persistent per-thread attach, mutexes, asynchronous MediaCodec (`AMediaCodec_setAsyncNotifyCallback`, API 28 [I]) with low-latency flags, Oboe with `AudioStreamDataCallback` and reopening in `onErrorAfterClose`, session independent of `onPause`.
- chiaki-lib **unmodified**, built by our own CMake that calls `lib/` and `third-party/`, like `OL/cmake/ChiakiLib.cmake:144-145`. This avoids the root CMake's `add_subdirectory(android/app)` (`CMakeLists.txt:286`). Define `CHIAKI_ENABLE_ANDROID=ON` as a variable, so as not to require libevent (`lib/CMakeLists.txt:174`). Reuse `cmake/OpenSSLExternalProject.cmake`, `JsoncExternalProject.cmake` and `MiniupnpcExternalProject.cmake`, or pre-built and versioned dependencies.
- Copy or port to the JNI the OrbisLink modules that only use STL (discovery, registration, account_id, log bridge) and rewrite the session without FFmpeg, keeping the lessons of §3.3. Making `session.cpp` shareable (abstracting the decoder) is a separate decision, because it affects the desktop.
- Enable `enable_dualsense` and the haptics/trigger sink only when there is a way to deliver them to the controller (see §5). Until then, the controller presents itself as DS4 (`streamconnection.c:1129-1131`).

---

## 5. Risks and incompatibilities for Android TV (Xiaomi box, unknown model)

| # | Risk | Evidence | Impact | Mitigation / validation |
|---|---|---|---|---|
| 1 | **HEVC decoder latency and buffering on Amlogic SoCs** | [C] the current JNI does not use low-latency flags (`video-decoder.c:100-103`) and chooses the decoder by type (`:93`). [I] Amlogic decoders tend to hold several frames without a low-latency mode; `KEY_LOW_LATENCY` support (API 30) varies by vendor | High input lag | Measure on the box. Test `low-latency`, vendor keys (Moonlight-android has per-SoC heuristics, to be studied), H.264 versus HEVC, `operating-rate`. Choose the decoder via `MediaCodecList` |
| 2 | **32-bit ABI** | [C] no `abiFilters`. [I] Several Xiaomi/Amlogic boxes have `armeabi-v7a`-only userspace, despite a 64-bit CPU | An APK without the right ABI does not install or does not start | `adb shell getprop ro.product.cpu.abilist`. Build armeabi-v7a and arm64-v8a. Jerasure without NEON (`third-party/CMakeLists.txt:35`), with a CPU cost [I] |
| 3 | **DualSense over Bluetooth without haptics or adaptive triggers** | [C] The desktop GUI only does haptics through the USB audio device "DualSense", 4 channels (`gui/src/streamsession.cpp:43, 1825-1843`), and triggers/LED through `SDL_GameControllerSendEffect` (`gui/src/controllermanager.cpp:836-850`). [I] Android has no public API for arbitrary HID output reports over BT. Controller rumble via `InputDevice.getVibratorManager()`, LED via `getLightsManager()`, sensors via `getSensorManager()`, all API 31+. DualSense mapping depends on the kernel (`hid-playstation`, Linux 5.12+) | No haptics or triggers. Possible weak or absent rumble. Wrong axis mapping on old kernels | Detect the DualSense (VID 054C, PID 0CE6/0DF2 [I]). Rumble via the controller's vibrator. Present as DS4 and keep `enable_dualsense=false` until there is a path. Over USB, evaluate `UsbManager` (raw HID and 4-channel audio) [I, risky] |
| 4 | **Crash with protected content** (NULL display sink) | [C] §2.9.1 | Crash when opening YouTube or video apps on the PS5 | Always set `chiaki_session_ctrl_set_display_sink` |
| 5 | **Oboe/AAudio on TV** | [C] no error recovery (`audio-output.cpp:116-124`); asks for Exclusive/LowLatency (`:62-63`). [I] MMAP/exclusive is often unavailable on TV SoCs; HDMI/ARC and BT add latency; switching output closes the stream | Audio dies or lags | Error callback with reopening; accept Shared; limited buffer (OrbisLink limits it to ~0.5 s, `OL/docs/architecture.md:141`); measure |
| 6 | **OpenSSL 1.1.1w** | [C] version (`cmake/OpenSSLExternalProject.cmake:36`). [I] EOL since 2023 | Security and maintenance | Evaluate OpenSSL 3.x or mbedTLS (`CHIAKI_LIB_ENABLE_MBEDTLS`, already supported by the lib) |
| 7 | **Native build needs network and Python** | [C] URLs in `cmake/*ExternalProject.cmake`; `find_package(PythonInterp 3 REQUIRED)` (`CMakeLists.txt:114`) | CI and offline builds fail | Pre-download or version the tarballs, or pre-built deps |
| 8 | **16 KB page size** | [C] flags in `build.gradle:49-50`. [I] Only mandatory on Google Play for Android 15+; the Oboe prefab 1.10.0 and the NDK r28 `libc++_shared` should be aligned; current boxes probably have ≤ Android 14 | Rejection on the Play Store (if applicable) | Keep the flags; verify with `zipalign -P 16`/`llvm-readelf` in the CI |
| 9 | **HDR** | [C] the lib asks for `dynamicRange:HDR` (`launchspec.c:81-82`); the Android decoder does not configure HDR and the UI does not expose it | Wrong colours if enabled without support | Later phase: `Display.getHdrCapabilities`, colour keys in MediaCodec |
| 10 | **Maximum resolution 1080p** | [C] presets (`session.c:92-136`) | 4K on the TV only by upscaling | Accept; custom width/height was not tested [I] |
| 11 | **Lifecycle and TV overlays** | [C] the session dies on `onPause` (§2.9.6) | Reconnections | Session in a `ViewModel`/service, decoupled from `onPause`; stop on `onStop` |
| 12 | **Broadcast discovery** | [C] `255.255.255.255` (`DiscoveryManager.kt:86`); the service sends to both ports; no `MulticastLock` (grep). [I] Unicast responses do not need a lock; some networks or boxes filter broadcast | Console does not appear | Manual IP (OrbisLink already supports it), direct `probe`, subnet sweep (`OL/.../discovery.cpp:222-282`) |
| 13 | **License** | [C] chiaki-lib: `LicenseRef-AGPL-3.0-only-OpenSSL` (`LICENSES/`); OrbisLink: AGPL-3.0-or-later | The TV app must be AGPL-3.0 (effectively "only") with source code available | Legal decision for the lead |
| 14 | **Remote PSN** | [C] needs PSN OAuth (`holepunch.h:88`); OrbisLink refused it (`OL/docs/status.md:125`) | Out of scope | Keep LAN only; holepunch is still compiled because the lib requires it |
| 15 | **Back-pressure on the video thread** | [C] 10 ms `dequeueInputBuffer` with a mutex in chiaki's callback (`video-decoder.c:156`) | Delays or loss leading to IDR requests | Asynchronous mode with its own queue |

Data to collect from the box (all [I], to close risks 1, 2, 3, 5 and 8): `ro.product.model`, `ro.build.version.sdk`, `ro.product.cpu.abilist`, `ro.board.platform`, `uname -r`, `getconf PAGE_SIZE`, the `MediaCodecList` listing (HEVC/AVC decoders and `FEATURE_LowLatency`), `aaudio.mmap_policy`, and the DualSense's `InputDevice` (VID/PID, axes, `getVibratorManager`).

---

## Status: done

Sections 1 to 5 complete, with file and line references. What was deliberately not done: builds and Gradle, execution on a device, network. Not found: use of `CHIAKI_ENABLE_RUDP` outside the declaration; Android CI workflow; presets above 1080p.

## Questions and decisions for the lead

1. **Option B (recommended) or another?** And: should OrbisLink's `session.cpp` get an abstracted decoder so it can be shared with the TV (touches the desktop), or does the TV keep its own copy or port?
2. **Submodule policy:** keep OrbisLink's rule "zero changes to chiaki-ng" and assemble our own CMake (recommended), or accept a fork?
3. **Native deps:** build them in the build via ExternalProject (needs network) or version pre-built ones per ABI? Keep OpenSSL 1.1.1w or migrate (OpenSSL 3 or mbedTLS)?
4. **ABIs:** confirm the box model. Proposal: `armeabi-v7a` + `arm64-v8a`.
5. **DualSense:** accept for the MVP "present as DS4 + rumble via `VibratorManager` (API 31+)" and leave haptics/triggers as research (USB)?
6. **Default codec on the TV:** HEVC (the chiaki-ng Android one) or H.264 (the OrbisLink desktop one), until there are latency measurements on the box?
7. **minSdk** of the TV app. Proposal [I]: 28 or higher, because of the asynchronous MediaCodec in the NDK; 31 or higher if we want `InputDevice` vibrator, lights and sensors without fallback.
8. **Credential storage:** Keystore/EncryptedFile (recommended) or a plain-text file as in the desktop and in chiaki-ng's Room?
9. **License:** confirm that OrbisLink TV is AGPL-3.0 and how the source code is published.
