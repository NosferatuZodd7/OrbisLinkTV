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
  updater/                      :updater — Android library: UpdateRepository, ApkInstaller
```

Why only three modules: they are the three boundaries that `CLAUDE.md` §6.1 requires to be isolated (UI, Remote Play/JNI,
updater). More modules (`:domain`, `:designsystem`, `:data`…) only when there is code to justify them;
within each module, the `ui/`, `domain/`, `data/` packages keep the layers.

Allowed dependencies:

```text
:app ──► :remoteplay   (only public interfaces/states)
:app ──► :updater      (only public interfaces/states)
:remoteplay ✕ :updater (no dependency between them)
```

## 3. Layers and boundaries

| Layer | Where | Rule |
|---|---|---|
| UI (Composables) | `:app` `ui/` | receives immutable state, emits intents; no network, JNI or I/O |
| ViewModel | `:app` | coordinates use cases; exposes `StateFlow<UiState>`; `viewModelScope` |
| Domain | interfaces + types in `:remoteplay` / `:updater` | `RemotePlayRepository`, `UpdateRepository`, `ApkInstaller`, sealed states |
| Data/platform | implementations in `:remoteplay` / `:updater` | JNI, MediaCodec, AudioTrack/Oboe, HTTP, PackageInstaller |
| Native | `:remoteplay/src/main/cpp` + `third-party/chiaki-ng/lib` | chiaki callbacks → JNI → `Flow`; never touch the UI |

## 4. Initial contracts

The contracts in `CLAUDE.md` §6.2 are the starting point. Concrete adjustments are left for Sprint 1/2,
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
