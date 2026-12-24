# Audit — Sprint 0 (integrated report)

> Lead Engineer, 2026-12-06. This document summarises and cross-references the detailed reports:
> `docs/audit/chiaki-ng.md` (Agent B), `docs/audit/updater.md` (Agent C), `docs/testing.md` (Agent D),
> `docs/licenses.md` and `docs/security-review.md` (Agent E), `docs/baseline.md` (lead).
> The agents' critical claims were verified by the lead in the code (marked ✔).

## 0. Documentation gap

`PLAN_OrbisLink_TV.md` **does not exist** in any of the repositories or in the environment. The requirements, phases and
acceptance criteria used here come only from the project brief, which is not in the repository either.
**Action:** the maintainer must provide the plan, or approve using the project brief as the plan.

## 1. Repositories inspected

| Repo | Branch / commit | Visibility / license | Contents |
|---|---|---|---|
| `NosferatuZodd7/OrbisLinkTV` | `claude/serene-lamport-2cajw9` @ `a41ea36` (= `main`) | private during the audit; **public since 2026-12-06** (confirmed in the GitHub API); still no license | only `README.md` |
| `NosferatuZodd7/OrbisLink` | `claude/serene-lamport-2cajw9` @ `919685e` | public, AGPL-3.0 | Qt 6/C++17 desktop app: pkg installation, FTP, Remote Play (chiaki-ng), updater. Latest stable `v1.4.3`, latest dev `v1.4.4-dev.148` |
| `streetpea/chiaki-ng` (submodule `OrbisLink/third-party/chiaki-ng`) | `a9a2805` (`v1.10.0-85`) | AGPL-3.0-only + OpenSSL exception | `lib/` (C core), `android/` (Kotlin app + JNI), `gui/` (Qt), `third-party/` (nanopb, curl, jerasure, gf-complete…) |

No LFS and no uncommitted local changes. OrbisLink has 2 workflows (`ci.yml`, `release.yml`).
OrbisLinkTV has none.

## 2. Relevant structure

```text
OrbisLink/
  src/orbislink/update/      updater (C++ core without Qt)
  src/orbislink/stream/      C++ wrapper of chiaki-lib (discovery, registration, session, credentials)
  src/orbislink/qt/          Qt layer (app_controller, stream_controller, video_bridge, audio_*, gamepad)
  cmake/ChiakiLib.cmake      builds chiaki-lib without changing the submodule
  tests/                     27 ctest tests + integration with mock console
  tools/mock-console/        fake PS4/PS5 console (discovery, FTP, RPI…)
  .github/workflows/         ci.yml, release.yml
OrbisLink/third-party/chiaki-ng/
  lib/                       chiaki-lib: discovery, regist, session, ctrl, takion, FEC, controller, holepunch
  android/                   old Android app (com.metallic.chiaki), View/XML, JNI in app/src/main/cpp
```

## 3. OrbisLink updater — exact location

| Piece | Location |
|---|---|
| Release check / selection | `src/orbislink/update/update_checker.cpp`: `parseReleases` 78-141, `pick` 143-170, `check` 190-258 |
| SemVer with `-dev.N` | `src/orbislink/update/version.cpp`: `parseVersion` 77-108, `compareVersions` 110-130 |
| Own SHA-256 | `src/orbislink/update/sha256.cpp`: `sha256File` 143-163 |
| Transport | `src/orbislink/net/http_client.cpp`: `fetch` 152-204, `download` 213-313 |
| Qt orchestration | `src/orbislink/qt/app_controller.cpp`: `checkForUpdatesNow` 3729-3777, `installUpdate` 3816-3922 |
| Startup | `src/orbislink/qt/main.cpp:534-544` (checks 6 s after startup) |
| UI | `qml/…/UpdateDialog.qml`, `SettingsDialog.qml:1479-1523` |
| Tests | `tests/test_update.cpp` |
| Publishing | `.github/workflows/release.yml` |

Full details: `docs/audit/updater.md` §1.

## 4. Observed update flow

1. Checks at startup (6 s later, if `check_for_updates` is on) or manually. There is no periodic check.
2. Does `GET https://api.github.com/repos/{repo}/releases?per_page=20`, without authentication and without ETag. The `{repo}` is injected by the CI and the user can edit it in the UI.
3. Channels:
   - **Stable** ignores releases marked `prerelease`.
   - **Testing** accepts all.
   - Offers the release with the highest semver version, only if it is greater than the installed one. `release.yml` publishes `vX.Y.Z` (stable, by dispatch or tag) and `vX.Y.Z-dev.N` (prerelease, on each push to `beta`).
4. Chosen asset:
   - Windows: the `*-setup.exe` asset. Downloads to `%TEMP%`, no resume.
   - Linux: only opens the release page.
5. Verifies the SHA-256, taken from the release notes or from `<asset>.sha256`. ✔ **Fail-open:** without a hash, it installs anyway and only leaves a warning in the log (`app_controller.cpp:3897-3903`).
6. Launches the NSIS installer and the app closes. There is no rollback.

## 5. Reusable chiaki-ng components

| Component | Reuse? | How |
|---|---|---|
| `chiaki-lib` (`lib/`: discovery, regist, session, ctrl, takion, FEC, controller, optional Opus) | **Yes, unmodified** | Built by `:remoteplay`'s own CMake (pattern `OrbisLink/cmake/ChiakiLib.cmake:144-145`) |
| chiaki-ng `third-party/` (nanopb, curl, jerasure, gf-complete) | Yes | They are already submodules pinned by commit |
| `cmake/*ExternalProject.cmake` (OpenSSL, json-c, miniupnpc) | As a reference | json-c and miniupnpc are downloaded **without a hash**. See ADR-0004 |
| `android/app/src/main/cpp/chiaki-jni.c`, `video-decoder.c`, `audio-*.c/cpp` | **Reference only** | Confirmed defects: ✔ display sink never set, which crashes with protected content (`ctrl.c:995/1005/1467`); deadlock in `set_surface(NULL)`; `return` with the mutex locked in the audio decoder |
| Kotlin Android app (`com.metallic.chiaki`, View/XML, Room) | No | UI incompatible with Compose for TV. The package is fixed in the JNI names. No CI. ✔ The TV D-pad is commented out in the stream input (`session/StreamInput.kt:143-147`) |
| OrbisLink `stream/` (discovery, registration, account_id, log bridge) | Yes, by port | They only use STL/POSIX |
| OrbisLink `stream/session.cpp` | Lessons only | Depends on FFmpeg (`AVFrame` in the API). Lessons to keep: display sink, microphone with 480 samples, retry after `RP_IN_USE`, reentrant `stop()` |

Recommendation: **ADR-0001 (option B)**.

## 6. Dependencies and licenses

See `docs/licenses.md`. Summary:

- chiaki-lib is `AGPL-3.0-only` with an OpenSSL exception. OrbisLink is AGPL-3.0.
- By linking chiaki-lib in the same APK, **OrbisLink TV must be distributed under AGPL-3.0** and the source code corresponding to each APK must be available to whoever receives it.
- "PlayStation", "PS5", "DualSense" and "Remote Play" are Sony trademarks. They must not appear in the app's name or icon.

See ADR-0002.

## 7. Build status (baseline)

Details in `docs/baseline.md`.

- OrbisLink (CI Linux job): build OK, **27/27 tests pass**.
- chiaki-ng Android app: **debug build OK**, with NDK 28.2 and 4 ABIs; the `.so` files are 16 KB aligned. 16/16 JUnit tests pass. Lint gives 0 errors and 152 warnings.
  - To build in this session, the OpenSSL, json-c and miniupnpc sources had to be supplied locally, because the proxy blocks `codeload.github.com`. The OpenSSL hash was verified.
- OrbisLinkTV: nothing to build.

## 8. Android compatibility

| | Known (code) | Unknown (needs ADB / hardware) |
|---|---|---|
| OS | chiaki-ng Android uses minSdk 24, target/compile 35, NDK 28.2 and 16 KB page size flags. **Requirement:** any reasonably recent Android TV → minSdk 28 (ADR-0004). **Reference device:** `MITV-AFKR0`, Android TV 11 (API 30), GKI kernel 5.4.210 | The reference device's `ro.product.cpu.abilist`; behaviour on other brands (emulators only in the CI) |
| Video | chiaki-lib has presets only up to 1080p; the desktop always uses H.264; the old JNI does not use low-latency flags | The box's HEVC/AVC decoders, `FEATURE_LowLatency`, real latency |
| Audio | The old Oboe does not recover from errors or device changes | MMAP/exclusive on the box, HDMI/BT latency |
| Input | chiaki presents the controller as DS4 if `enable_dualsense=false` | DualSense mapping in the box's kernel, controller vibrator (API 31+), haptics over BT probably impossible |
| Network | Broadcast discovery on ports 987/9302; registration and ctrl on 9295; stream on 9296-9297 | Whether the box or the networks filter broadcast; Wi-Fi vs Ethernet |
| Hardware | Reference device identified by the user ("About" screenshot) | **Nothing was tested on a device**: no ADB connected to the session, no PS5 |

## 9. Technical risks (by severity)

| Sev. | Risk | Proposed mitigation |
|---|---|---|
| ~~Blocker~~ resolved | ~~The OrbisLinkTV repo is private~~ → made public by the user on 2026-12-06. The `LICENSE` file is missing (D4) | Add the AGPL `LICENSE` before any code comes in |
| Critical | Crash with protected content if the display sink is not set (bug inheritable from the old JNI) | The new JNI always sets it, with a test |
| Critical | ✔ SEC-01: registration writes the decrypted payload (`RP-RegistKey`/`RP-Key`) in a VERBOSE hexdump (`regist.c:808-809`). The old app logs at ALL level and lets the log be shared | Port OrbisLink's filter (`chiaki_log_bridge.cpp:81-112`); no VERBOSE and no native logcat in release |
| Critical | Fail-open updater without authenticity (desktop) | TV: fail-closed + package, certificate and versionCode verification (ADR-0003) |
| Major | OpenSSL 1.1.1w (EOL) in the Android chiaki-lib | Decision D6: replaced by 3.5 (LTS until 2030-04-08) |
| Major | Decoder latency on Amlogic SoCs | Measure on the box; H.264 by default; asynchronous MediaCodec with low-latency keys |
| Major | Hardware variety ("any Android TV" requirement): 32-bit userspace, different decoders per SoC, no HEVC or no low-latency mode | `armeabi-v7a` mandatory; H.264 by default; runtime detection; TV emulators of several APIs in the CI |
| Major | Native dependencies downloaded without a hash (json-c, miniupnpc) | Submodules or `URL_HASH` |
| Major | Remote Play credentials in plain text (Room in chiaki-ng, JSON in the desktop); ✔ `allowBackup="true"` in chiaki-ng; key export in plain-text JSON (SEC-02/03) | AES-GCM with a Keystore key, `allowBackup=false` + `dataExtractionRules`, no credential export |
| Major | Signing and CI: in chiaki-ng the debug build is signed with the release key; in OrbisLink's CI `contents: write` applies to all jobs (SEC-06) | Keystore only in secrets or in a protected Environment; per-job permissions |
| Minor | DualSense haptics and triggers unavailable over BT | MVP as DS4 + rumble via VibratorManager |
| Minor | No `PLAN_OrbisLink_TV.md` | Decision D1 |

## 10. Decisions requiring approval (Gate 0)

| # | Decision | Lead's recommendation | Urgency |
|---|---|---|---|
| D1 | Source of requirements: `PLAN_OrbisLink_TV.md` is missing | Provide the plan; until then, the project brief serves as the plan | before Sprint 1 |
| D2 | ✅ **Resolved (2026-12-06):** `OrbisLinkTV` repo public; the TV releases live in that repo | — | — |
| D3 | ✅ **Decided (2026-12-06):** option B (new app + untouched chiaki-lib + own JNI), ADR-0001 accepted | — | — |
| D4 | ✅ **Decided (2026-12-06):** AGPL-3.0-or-later with the OpenSSL permission; `LICENSE` added; ADR-0002 accepted | — | — |
| D5 | ✅ **Decided (2026-12-06):** `applicationId` = `io.github.nosferatuzodd7.orbislinktv` | — | — |
| D6 | ✅ **Decided by the user (2026-12-06):** MVP with OpenSSL 1.1.1w; migrating to OpenSSL 3 is a mandatory task before the public beta.<br>**Still holds, with exceptions:** the versions already published and the test build from `97521c8` carry 1.1.1w. The move to 3.5 comes out alone, in a `-dev` test build, after review. No stable release comes out before the owner has tried that build on the PS4 with the registration already saved | The owner's test: update the TV, open Remote Play with the saved registration, play a few minutes, rest mode and wake; only then forget the console and register it again | before the next stable |
| D7 | ✅ **User requirement:** any reasonably recent Android TV, of any brand. Proposal: minSdk 28, ABIs `armeabi-v7a`+`arm64-v8a`+`x86_64`, universal APK, runtime codec and input detection (ADR-0004) | Accept | Sprint 1 |
| D8 | ✅ **Decided by the user (2026-12-06):** ADR-0003 accepted: `stable`/`beta` channels with `-dev.N`, `versionCode` formula, fail-closed, manifest, repo fixed in `BuildConfig`; the app updates itself from the channel chosen in Settings, like OrbisLink | — | — |
| D9 | ✅ **Decided by the user (2026-12-06):** credentials encrypted with AES-GCM under an Android Keystore key (no new dependency); `allowBackup=false`; no credential export | — | — |
| D9b | ✅ **Decided by the user (2026-12-06):** v1 is LAN only; remote PSN, holepunch and UPnP stay out (chiaki-lib still compiles them; the app does not use them) | — | — |
| D9c | ✅ **Decided by the user (2026-12-06):** the release key is a secret of GitHub Environments, generated by the user on their own machine (it never passes through the session), with an offline backup kept by the user. Beta pre-releases are published automatically on each push to `beta`; Stable releases wait for the user's approval in the `stable` Environment. Signed manifest: still to decide before the public beta | — | — |
| D10 | ✅ **Decided by the user (2026-12-06):** DualSense presented as DS4 + rumble in the MVP; haptics and adaptive triggers are research after the MVP | — | — |
| D11 | Partial: the model and version are already known (`MITV-AFKR0`, Android TV 11). To install and measure, ADB is needed (computer connected to the session via Remote Control, or run the commands in `docs/testing.md` §5 and paste the result) | Needed from the end of Sprint 1 | Sprint 1 |
| D12 | Harden the desktop updater (fail-open, publishing race) | Open a task in the OrbisLink repo; out of scope for the TV | whenever you want |
