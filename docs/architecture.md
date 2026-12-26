# Architecture — OrbisLink TV (proposal, Sprint 0)

> Status: **proposal for approval (Gate 0)**. None of this is implemented.
> Factual basis: `docs/audit.md` and the reports in `docs/audit/`.
> Decisions that require approval are marked **[DECISION]** and summarised in `docs/audit.md` §8.

> **Reference (user decision, 2026-12-06):** from Sprint 2 on, the only OrbisLink reference is its **`beta` branch** (commit `0877ee6` when adopted), which is more complete than `main`. The Sprint 0 audit was made against `main` (`919685e`); its OrbisLink file:line references may have moved in beta.

## 1. Goal

Android TV app (Kotlin + Jetpack Compose for TV) that does PS5 Remote Play on the local network using the
chiaki-ng C core (`chiaki-lib`) via JNI, with a DualSense controller, and its own updater
(GitHub Releases, Stable/Beta channels) that reproduces the behaviour of the OrbisLink desktop updater.

## 2. Modules (minimum necessary)

```text
OrbisLinkTV/
  third-party/chiaki-ng/        git submodule, pinned to the same commit as OrbisLink (a9a2805)  [DECISION D3]
  app/                          :app — single Activity, Compose for TV, navigation, ViewModels, wiring
  remoteplay/                   :remoteplay — Android library: CMake → chiaki-lib + own JNI,
                                  RemotePlayRepository (Kotlin), MediaCodec decoder, audio, input
  updater/                      :updater — Android library: Updater, ApkInstaller
  nova/                         :nova — client for the NOVA Bridge protocol
  trophies/                     :trophies — a console's trophies over its FTP, read-only
```

Why so few modules: the first three are the three boundaries that the project brief (§6.1) requires to be isolated (UI, Remote Play/JNI,
updater), and `:nova` and `:trophies` keep a protocol and a read-only rule apart. More modules (`:domain`, `:designsystem`, `:data`…) only when there is code to justify them;
within each module, the `ui/`, `domain/`, `data/` packages keep the layers.

Allowed dependencies:

```text
:app ──► :remoteplay   (only public interfaces/states)
:app ──► :updater      (only public interfaces/states)
:app ──► :nova
:app ──► :trophies ──► :remoteplay   (its read-only FTP over the Payloads page's client)
:remoteplay ✕ :updater (no dependency between them)
```

## 3. Layers and boundaries

| Layer | Where | Rule |
|---|---|---|
| UI (Composables) | `:app` `ui/` | receives immutable state, emits intents; no network, JNI or I/O |
| ViewModel | `:app` | coordinates use cases; exposes `StateFlow<UiState>`; `viewModelScope` |
| Domain | interfaces + types in `:remoteplay` / `:updater` | `RemotePlayRepository`, `Updater`, `ApkInstaller`, sealed states |
| Data/platform | implementations in `:remoteplay` / `:updater` | JNI, MediaCodec, AudioTrack, HTTP, PackageInstaller |
| Store | `:app` `store/` | the two stores' lists and their checks, the jobs on the console and its installers; writes only through `ConsoleFiles`, over the same `FtpClient`. Which jailbreak and which installer a console runs is one decision in `:remoteplay` (`UnlockDetect.detect`), from what answers (`docs/design.md`, "Unlocked") |
| Trophies | `:trophies` | reads a console's trophies through `TrophyFtp`, which has no write; the Payloads page's `FtpClient` underneath |
| Native | `:remoteplay/src/main/cpp` + `third-party/chiaki-ng/lib` | chiaki callbacks → JNI → `Flow`; never touch the UI |

## 4. Initial contracts

The contracts in the project brief (§6.2) are the starting point. Concrete adjustments are left for Sprint 1/2,
after being confirmed against the real chiaki-lib API (see `docs/audit/chiaki-ng.md`) and the updater
(see `docs/audit/updater.md`).

```kotlin
interface RemotePlayRepository {
    fun observeSessionState(): Flow<SessionState>
    suspend fun discoverConsoles(): Result<List<Console>>
    suspend fun addConsole(address: String): Result<Console>
    suspend fun registerConsole(consoleId: String, pin: String): Result<Unit>
    suspend fun connect(consoleId: String, options: StreamOptions): Result<Unit>
    suspend fun disconnect(): Result<Unit>
    suspend fun sendControllerInput(input: ControllerInput)
}

interface UpdateRepository {
    fun observeUpdateState(): Flow<UpdateState>
    suspend fun checkForUpdates(channel: UpdateChannel, force: Boolean = false): Result<UpdateInfo?>
    suspend fun downloadUpdate(update: UpdateInfo): Result<VerifiedApk>
    suspend fun verifyUpdate(file: VerifiedApk): Result<VerifiedApk>
}

interface ApkInstaller {
    suspend fun requestInstall(apk: VerifiedApk): InstallRequestResult
}
```

## 5. State, threads and lifecycle

- Remote Play session and update modelled as `sealed interface` explicit states; errors as types, not strings.
- chiaki threads (session, takion, audio, video) call the JNI; the JNI only converts and publishes to a
  `Channel`/`MutableStateFlow` — no heavy work and no UI calls inside the callback.
- The video `Surface` belongs to the Activity: it is handed to the decoder when created and withdrawn in `surfaceDestroyed`
  before the Activity dies; the session is stopped in `onStop` (TV: leaving to the launcher ends the session).
- Singletons (repositories) only hold `applicationContext`.
- No I/O on the main thread; `Dispatchers.IO` for network/disk; the decoder has its own thread.

## 6. Sensitive data

Registration credentials (registration keys, PSN account ID) are secrets: encrypted storage with a key
in the Android Keystore, `allowBackup=false`, never in logs. Details and alternatives in `docs/security-review.md`.

## 7. Architecture decisions (all **proposed**, see `docs/decisions/`)

| ADR | Topic | Proposal |
|---|---|---|
| ADR-0001 | Remote Play integration | Option B: untouched chiaki-lib + own CMake + new JNI; port of the OrbisLink STL modules |
| ADR-0002 | License | AGPL-3.0-or-later; public source code before the first APK |
| ADR-0003 | Updater and releases | `stable`/`beta` channels (`-dev.N`), own public repo, fail-closed, package, certificate and `versionCode` verification, `PackageInstaller.Session` |
| ADR-0004 | Platform | `applicationId` to be decided, minSdk 28, `armeabi-v7a`+`arm64-v8a`, native deps pinned with hash, H.264 by default, DualSense as DS4 in the MVP |

## 8. Mandatory rules from the audit

- **Display sink always set** before `chiaki_session_start`. Without it there is a crash when the PS5 shows protected content (`ctrl.c:995/1005/1467`).
- **Never log keys:**
  - the native log goes through a filter that discards registration and session hexdumps (port of `OrbisLink/src/orbislink/stream/chiaki_log_bridge.cpp:81-112`);
  - there is no VERBOSE level in release.
- **Credentials** encrypted with a Keystore key, `allowBackup=false`, no export.
- **Updater fail-closed** and never active during a Remote Play session.

## 9. As built: session, controllers and stream UI (2026-12-11)

What exists now in the tree (JVM/Robolectric/host-tested only; **nothing here has run on a TV, console or controller**).

```text
:app
  ui/OrbisLinkTvApp.kt        routes consoles → consoles/stream (Play starts the session on the billboard); settings/controllers
  ui/LaunchLayer.kt           the tile growing into the window at Streaming, then the stream route under it
  ui/session/SessionScreens.kt StreamRoute (SurfaceView + Back overlay), ControllersScreen
  session/StreamInput.kt      while streaming: gamepad events → ControllerManager; TV remote never reaches the game
  session/StreamSettingsStore  SharedPreferences "stream_settings" (resolution, fps, bitrate, codec)
  RemotePlay.kt               RemotePlaySession: one SessionCoordinator + ControllerManager per process
:remoteplay
  input/   ControllerProfile (VID/PID), InputNormalizer (axes/keys → ControllerState), ControllerManager (devices, rumble)
  session/ SessionTypes (settings, typed errors, states), SessionCoordinator (state machine),
           RemotePlaySessionBackend + ChiakiSessionBackend (JNI)
  cpp/     session-jni.c (chiaki_session_*), video-decoder.c (AMediaCodec → Surface), audio-decoder.c (Opus → AudioTrack)
```

**Session state machine** (`SessionCoordinator`, single consumer of a `Channel`, so every transition is serialised):

```text
Idle ──start──► Connecting ──connected──► Streaming ──lost (retryable)──► Reconnecting ──connected──► Streaming
                    │                         │                               │ (backoff 1 s..16 s, ±20 % jitter, 5 attempts)
                    └──error / timeout 20 s──►└──────── Failed(error) ◄───────┘
any ──stop──► Stopping ──► Disconnected(reason)      (UserStopped, ConsoleShutDown, AppBackgrounded)
```

- One session at a time; `start` while a session is live is ignored. A new `start` after `Disconnected`/`Failed` is allowed.
- Never retried: credential and console refusals (`NotRegistered`, `CredentialsUnavailable`, `SessionRefused`,
  `RegistrationUnknown`, `RemotePlayOff`, `InUse` except as below, `VersionMismatch`, `LoginPinRequired`, …). Retried:
  `Unreachable` (also a console that says nothing, or closes the connection without a word), `ConnectTimeout`,
  `ConnectionLost` (incl. a video stall of 15 s), and only after the stream had started.
- `DecoderUnavailable`: a video decoder that dies, or does not start, has one more session with a new one. When that one fails too
  before its picture has run for 60 s (`decoderProvenMs`), the session ends with it. No decoder at all is final at once.
- `InUse` while Reconnecting is retried like those, within the same attempts and backoff: it is almost always our own
  dropped session, which the console has not let go of yet. If the attempts run out the error is `InUse`; on a first
  connect it fails at once, except right after a session of ours that the same console had let in, streamed or not (Back, a wrong passcode): the
  console takes about 5 s to close it, and may take 30 s when it lost us instead, so for 40 s from that end (`ownSessionGraceMs`) `InUse` is retried the same way
  while the launch still shows "Connecting…", then fails as `InUse`. So is `Unreachable` after a stream, unless the
  console went to rest: it may close the connection without a word meanwhile.
- A console just woken from here says that it is ready some seconds before it takes a session: a start that waited for
  it (`after`) retries `Unreachable` and `SessionRefused` the same way before its first connection. Never `InUse`.
- chiaki's quit reasons map to `QuitReason` → `SessionError` in `SessionTypes.kt`, with the console's own refusal code
  beside them: chiaki has the same reason for a silence and for most refusals, and says the code only in its log, where
  `OltvRefusalLog` (`registration.c`) reads it.
- Release on stop: the controller is reset to idle, then `chiaki_session_stop/join/fini` run off the event loop with a
  5 s bound. `MainActivity.onStop` stops the session (TV sleep, Home), so a session never survives in the background.

**Native threads.** chiaki's threads call `NativeSessionEvents.onNativeEvent(type, a, b)`; each native thread is attached
once and detached by a pthread key destructor when it exits. Kotlin only forwards the event into the coordinator's
channel. Video samples go straight from chiaki's video receiver to `AMediaCodec` on the stream `Surface`. chiaki sends the
codec header (SPS/PPS, and VPS for HEVC) once, and the surface may come later (the launch opens the stream after the
session connects) or be recreated, so the decoder keeps the latest header and queues it first in every codec it starts;
before a codec starts mid-stream the session asks for a keyframe and chiaki skips P-frames until it arrives. A picture that
stands still for a second while the video goes on arriving asks for another, once a second (`ask_if_still`): chiaki asks only
once, after a failed repair. Audio goes
from the Opus receiver to `AMediaCodec` (`audio/opus`), whose output thread writes the PCM over JNI to `session.PcmSink`, an
`AudioTrack` (not AAudio or Oboe: the audio policy moves it to Bluetooth headphones and back by itself). On a Bluetooth
route its buffer is ~160 ms (or twice the minimum), as the link itself adds ~150-250 ms, and more than ~300 ms queued is
dropped down to ~180 ms; otherwise ~80 ms. An Opus decoder that dies is made again with the next sound, at most once a second. The track is never stopped; it is recreated on an error or a route change. The display
sink is always set (§8).

**Controllers.** `ControllerProfile.detect(vendorId, productId)` names DS4 v1/v2, DualSense and DualSense Edge (Sony
0x054C); every other gamepad is `Generic`. All of them map through the same `InputNormalizer` (Android's standard
gamepad keycodes and axes; triggers from LTRIGGER/RTRIGGER, BRAKE/GAS or Z/RZ chosen from the reported motion ranges and dead zones;
radial dead zone 10 %). Key codes go through one table, `padButton(keyCode, ButtonLayout)`, used by the stream, the
navigation and the controller test: `Android` (AOSP's Sony key layouts, Cross = BUTTON_A; every non-Sony pad) or
`Generic` (Generic.kl when no Sony key layout applies, e.g. a DualSense on Android 9: Square = BUTTON_A, Cross =
BUTTON_B, Circle = BUTTON_C, touchpad click = THUMBL, triggers on RX/RY, right stick on Z/RZ). A Sony pad's layout is
the user's choice (Android when never chosen), or in Automatic its calibration (Cross then Circle, kept by device descriptor in private
preferences) or, until then, a guess from `hasKeys(BUTTON_C)`. DualSense is sent as a DS4 (D10, `enable_dualsense=false`); rumble goes to the controller's own
vibrator (`VibratorManager` on API 31+). Adaptive triggers and haptics are not available. The touchpad
click is: in the generic layout as a key; from the touchpad's own input device (hid-playstation: vendor 054c, a touchpad
or mouse source, BUTTON_PRIMARY), taken only from that device and only during a stream or the controller test; with
any driver as Create held, then Options (`TouchpadCombo`: both held send the touchpad alone, the one still held after
is kept back until released); and as the stream menu's Touchpad left and right buttons (150 ms clicks). A click
always carries one finger (`ControllerState.touch`, chiaki's `touches`, one id while held): where it is on the Sony
touchpad device (its motion ranges mapped onto 1920 x 942), else the right half. Android 14 turns that touchpad into a
mouse with a cursor, so the stream and the controller test hold pointer capture (`session.CapturePointer`, asked again
when the window regains focus): the cursor goes and the touchpad sends the finger's absolute position as
SOURCE_TOUCHPAD, which goes to the console as it slides, clicked or not (one finger, the first); no other screen captures. Without capture the cursor's position is used. PS2 classics on the PS4 read
the left half as Select and the right as Start, and ignore a click without a finger. A disconnecting
controller releases everything it held. The stream menu opens with Back on the TV remote or, on a gamepad, Options held
then Create.

**Rest mode.** The stream menu has *Rest mode* while streaming. After a confirmation (Cancel focused), the coordinator
calls `chiaki_session_goto_bed` through `BackendSession.gotoBed()` (same lock and "not closed" check as every other call on
the native pointer; native also requires the session to be connected), then stops the session with `EndReason.RestMode`.
chiaki only queues the request; its ctrl thread sends queued messages before it honours a stop, so stopping at once is
safe (as in the OrbisLink desktop app). If the request cannot be queued the session keeps running and the menu says so.

**Mute.** `SessionCoordinator.setMuted` keeps the choice (`muted` StateFlow) and applies it to every session it opens; natively the Opus output thread keeps decoding but drops the PCM instead of writing it to the AudioTrack.

**Microphone (Settings → Microphone in Remote Play, off by default).** `MicrophoneSetting` (`:app`) asks for `RECORD_AUDIO` only when the option is turned on, and before a stream only if it was revoked; Play then calls `SessionCoordinator.setMicrophone`, which applies it once the session is Streaming (and again after each reconnect). `MicCapture` reads `AudioRecord` (`VOICE_COMMUNICATION`, 48 kHz mono 16-bit) on its own thread in 10 ms frames; `sessionMicFrame` makes them stereo and hands them to chiaki's `opusencoder.c` (libopus 1.5.2, 480 samples, 40-byte packets, as chiaki-ng's GUI does in `streamsession.cpp`), whose `audiosender` sends them over Takion only while the feedback sender is up. The connect and on/off control messages (`0x30`, `0x36`) are queued for chiaki's ctrl thread with `chiaki_ctrl_send_message`, not sent from the caller's thread. A failed read ends the capture and tells the console the microphone is off; the next reconnect or stream starts a fresh recorder. Turning the option off in Settings stops a running stream's microphone at once. Every way out of the session (stop, loss, failure, the app going to the background) closes it: `AudioRecord.stop()` ends a blocking read and the close waits at most 500 ms for the capture thread, which releases the recorder; chiaki's close always runs. Silent (all-zero) frames are not encoded. Logs say only started, stopped or no microphone; the audio is never written anywhere.

**Which microphone (`MicRoute`).** Only microphones apps can record from are offered: built-in, wired or USB headset, USB microphone, Bluetooth headset (SCO, or BLE on 31+), in that order of preference from the Bluetooth ones down; a voice remote's, tuner, telephony, bus and virtual inputs never are (`FEATURE_MICROPHONE` alone no longer counts: voice remotes declare it). A Bluetooth headset's microphone only works in its call profile: on API 28-30 (the Mi Box S runs 9) the route sets `MODE_IN_COMMUNICATION`, `startBluetoothSco` and `setBluetoothScoOn(true)`, and the capture thread waits for `ACTION_SCO_AUDIO_STATE_UPDATED` = `SCO_AUDIO_STATE_CONNECTED`, for at most `SCO_WAIT_MS` (4 s), before it even builds the recorder: until SCO is up, `setBluetoothScoOn` is only stored and the platform has no input for the headset, so a recorder built earlier finds none on a TV with no other microphone. Only a state announced after `startBluetoothSco` counts (a registered receiver); the sticky one from before (maybe a just-ended session's, still going down) counts only once nothing new came for `SCO_SETTLE_MS` (1 s), the case of SCO already up; on API 31+ the headset becomes the communication device (`setCommunicationDevice`). The recorder prefers the picked input (`setPreferredDevice`). A headset whose SCO never connects, or drops mid-capture (checked every 250 ms), ends the capture like a failed read, with the reason (`MicProblem`) for the words in Settings. Stop, a failure and the session's close all undo the route (`stopBluetoothSco` or `clearCommunicationDevice`, the mode as it was). Needs `MODIFY_AUDIO_SETTINGS` (normal); on 31+ the app also asks for `BLUETOOTH_CONNECT` with `RECORD_AUDIO`, and needs it only when the picked microphone is a Bluetooth headset's. Turning the option on checks a plain recorder only for a non-Bluetooth microphone (a headset's has no input until routed); the stream and Test microphone report a headset that fails. Test microphone says the microphone gives nothing if no frame comes within `FIRST_FRAME_MS` (past the SCO wait). Logs name the kind and product name of the input, never audio. Settings → Test microphone runs the same `MicCapture` and `MicRoute` with each frame's peak instead of a console.

**Updates (Settings → Updates).** `UpdatesViewModel` drives `:updater` through the small `Updates` interface
(`AndroidUpdates` = `Updater` + `ApkInstaller` + `InstallResultReceiver.events`). Each step runs only on a button press:
check (feed of `BuildConfig.UPDATER_REPOSITORY` for the chosen channel), download and verify (`Updater.prepare`, which
reports when the download ends so the UI can show "verifying"), then `ApkInstaller.install`, which hands over to Android's
own confirmation. Only installer answers to an install started from the screen count (the receiver's state is process-wide).
