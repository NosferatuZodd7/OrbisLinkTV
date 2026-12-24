# Agent Progress

## Current phase
Sprint 1 — Foundation and build

## Status
In progress. Gate 0 approved by the user on 2026-12-06:
- D3: option B, ADR-0001 accepted;
- D4: AGPL-3.0-or-later, ADR-0002 accepted;
- D5: `io.github.nosferatuzodd7.orbislinktv`;
- D2: public repo;
- requirement "any reasonably recent Android TV";
- English is the main language (UI default strings, code, commits, docs); pt-PT is a secondary UI translation.

Sprint 2 decisions, by the user on 2026-12-06: D6 (OpenSSL 1.1.1w in the MVP, OpenSSL 3 before the public beta), D9 (Keystore + AES-GCM, no credential export), D9b (LAN only in v1), D10 (DualSense as DS4 + rumble).

> **Reference (user decision, 2026-12-06):** from Sprint 2 on, the only OrbisLink reference is its **`beta` branch** (commit `0877ee6` when adopted), which is more complete than `main`. The Sprint 0 audit was made against `main` (`919685e`); its OrbisLink file:line references may have moved in beta.

## Completed
### Sprint 0
- [x] Audit (B, C, D, E), baseline, `docs/audit.md`, architecture and ADRs. Details in the git history (`49ec1c7`)
- [x] OrbisLink baseline 27/27; chiaki-ng Android build OK, 16/16 JUnit, lint 0 errors

### Sprint 1
- [x] `LICENSE` (AGPL-3.0 + OpenSSL exception), README with license and trademark notice (`9cd7933`)
- [x] Gradle skeleton (`9cd7933`, `fd7dff2`):
  - wrapper 9.9.3 with official SHA-256, AGP 9.5.3, Kotlin Compose 2.5.0, Compose BOM 2026.12.00, tv-material 1.1.0;
  - modules `:app` and `:remoteplay`;
  - minSdk 28, compileSdk 37.1 (required by Compose 1.13), targetSdk 37;
  - backups disabled;
  - **Build verified**: `assembleDebug` OK; lint 2 warnings (icon, vector banner: waiting for design).
- [x] Submodule `third-party/chiaki-ng` @ `a9a2805`
- [x] CI `.github/workflows/ci.yml` (`15c6930`):
  - Android job (build, tests, lint, artifacts);
  - `chiaki-unit` job on the host;
  - read-only token and Actions pinned by SHA.
  - Locally, `chiaki-unit` passes **110/110** on the host.
  - First GitHub run green on `ae0b527` (both jobs). The Android job only fetches the submodules the build needs (`ae0b527`), and installs protoc and the SDK CMake (`edd3a77`).
- [x] Agent B: native build of chiaki-lib + minimal JNI in `:remoteplay` (`3e5e183`, `0340893`, merged in `a1d31fb`):
  - chiaki-ng `lib/` built by our own CMake, submodule untouched; json-c and miniupnpc as pinned submodules; OpenSSL 1.1.1w pinned by SHA-256;
  - **Build verified**: `libchiakijni.so` for `armeabi-v7a`, `arm64-v8a`, `x86_64`; LOAD segments aligned to 16 KB; only the JNI symbol exported; `:remoteplay` lint: no issues.
  - Integrated tree: `assembleDebug testDebugUnitTest lintDebug` BUILD SUCCESSFUL.
- [x] Project docs translated to English (`e7a6953`, merged in `e873932`).
- [x] License inventory: json-c (MIT), miniupnpc (BSD-3-Clause) and OpenSSL 1.1.1w verified from the sources the build uses.
- [x] Agent A: Compose for TV shell (`621a7f6`, merged in `30f35b6`):
  - tv-material tabs (Consoles, Settings, About) on navigation-compose 2.10.2; focusing a tab opens it; Back returns to Consoles, then leaves the app;
  - theme tokens with 48/27 dp overscan; English strings by default, pt-PT translation;
  - About: version, copyright, AGPL-3.0-or-later and no-warranty notice, source URL, Sony trademark note; the full license is the root `LICENSE` copied into the assets at build time and scrolled by D-pad;
  - **Automated tests passed**: 3 Robolectric Compose tests (D-pad navigation and Back, About, license scrolling) on API 37 with TV qualifiers. A test was seen failing when `focusRestorer` was removed.
- [x] `abiFilters` in `:app`: the APK carries `armeabi-v7a`, `arm64-v8a` and `x86_64` only, each with `libchiakijni.so`.

### Sprint 2
- [x] Discovery contract `Console` / `RemotePlayRepository` (`fa198d1`)
- [x] Agent B: LAN discovery and filtered native log (`2ce2ef1`, merged in `ed720c8`):
  - `probe` (PS4 987, PS5 9302) and `scan` (broadcast on every interface, plus each host of private networks up to /23), from `NetworkInterface`, so Ethernet and Wi-Fi alike; `ChiakiRemotePlayRepository(context)`;
  - log bridge: hexdumps and raw hex lines dropped, secrets redacted, VERBOSE/DEBUG only in debug builds (SEC-01, SEC-04);
  - **Automated tests passed**: JVM 14/14; host tests for the log filter and discovery against a fake console (CI `chiaki-unit` job); `.so` still 16 KB aligned, only `Java_*` exported.
- [x] Agent B: registration and wake-up (`cd2231b`, merged in `6688c32`):
  - `registerConsole(console, pin, accountId)` through `chiaki_regist`; the account ID is accepted in decimal (easiest with a TV remote), hex or base64; `registrations`, `forgetConsole`, `forgetAllRegistrations`, `wakeConsole`;
  - keys go straight from native into the encrypted store and are wiped from memory after use; the PIN is never stored; the store is checked before registering, so keys are never lost to a store that cannot save;
  - **Automated tests passed**: JVM 39 in `:remoteplay`; host tests against a fake console (refusal reason, timeout, wake-up packet). The successful registration path needs a real PS4/PS5: **not PS5 verified**.
- [x] Agent A: console list (`1a09534`, merged and wired to the real discovery):
  - discovery when the app opens and on "Search again"; add by IPv4 address or hostname; a console found twice is listed once; typed errors;
  - gamepad: Cross = select, Circle = Back, L1/R1 = previous/next tab, left stick = D-pad (the platform converts it);
  - **Automated tests passed**: 21 Robolectric/JVM tests in `:app`.
- [x] Credential store (D9): AES-256-GCM under an Android Keystore key, atomic writes, unreadable file reported (never treated as empty), keys redacted from `toString` (`bea1efe`). **Automated tests passed** 5/5 with a software key; the Keystore key itself is only exercisable on a device.

### Session, controllers and stream UI (2026-12-11)
Verification level of everything here: **Automated tests passed** (JVM, Robolectric, host native) at most. Nothing ran on a TV, controller or console.
- [x] Controllers (`:remoteplay` `input/`): profiles by VID/PID (DS4 v1/v2, DualSense, Edge, generic), `InputNormalizer` to chiaki's controller state (triggers from LTRIGGER/RTRIGGER, BRAKE/GAS or Z/RZ by motion range, radial dead zone), `ControllerManager` (merge, disconnect releases all, rumble through `VibratorManager`). The TV remote never drives the game. Touchpad click is not mapped (no verified key layout).
- [x] `SessionCoordinator` state machine (Idle, Connecting, Streaming, Reconnecting, Stopping, Disconnected, Failed): timeouts, typed errors, bounded backoff with jitter, no retry on refusals, single session, release on stop, `onStop` ends the session.
- [x] Native session (`session-jni.c`, `video-decoder.c`, `audio-decoder.c`, adapted from chiaki-ng's Android code, upstream licence kept): stored keys, display sink before start, H.264 (HEVC only for a PS5 with a decoder) to the stream `Surface`, Opus to AAudio, controller state, rumble, stats, quit reasons. **Build verified** for the three ABIs; only `Java_*` exported; not run.
- [x] Stream UI: pre-session screen (settings persisted), full-screen stream with a Back / Options+Share overlay (resolution, measured fps, bitrate, packet loss, latency where chiaki exposes them, controller, Resume, Disconnect), Controllers screen. Registered consoles now have **Connect** as their primary (focused) action.
- [x] Branding: adaptive launcher icon and TV banner from the maintainer's logo; README logo. The two lint warnings (icon, vector banner) are gone. Replaced on 2026-12-13 by the "aurora" logo (controller shapes drawn for the project, not the PlayStation logo); `docs/licenses.md` §8 has the trademark note.
- [x] Privacy: example IPs moved to 192.0.2.x; local paths removed from the docs.
- [x] Rest mode from the stream menu: confirmation (D-pad/gamepad, Cancel focused, Back cancels), `chiaki_session_goto_bed`, then the session stops. Tests: 2 coordinator tests, 1 Robolectric navigation test. Not run against a console.
- [x] Review pass of the session code (2026-12-11). Fixed: the keyframe request on a new surface now holds chiaki's `feedback_sender_mutex` and checks `feedback_sender_active`, as OrbisLink does (takion closes before the QUIT event, so a connected flag is not enough); the native session struct, which holds chiaki's copy of the registration keys, is wiped before it is freed. Checked with no change needed: display sink set before start; JNI global ref released only after chiaki's threads are joined; chiaki threads attached once and detached at exit; no lock held across stop/join, so surface changes never wait for a disconnect (the main thread waits at most for a codec start/stop); stale events ignored by generation; keys wiped in Kotlin after `sessionCreate`. Open: one registration per console is assumed; Opus pre-skip is not passed as `csd-1` (at most 80 ms of start-up audio); frames larger than one MediaCodec input buffer are split.
- [x] Mute in the stream menu: audio is still decoded but not played; the choice stays for reconnects and later sessions in the same app run. Tests: 1 coordinator test, 1 Robolectric test.
- [x] Updates in Settings (`:updater` wired into `:app`): channel Stable/Beta (persisted; until chosen, Beta on a -dev.N pre-release and Stable otherwise), Check for updates, then up to date / version found / downloading / verifying / Android's install permission / waiting for Android's confirmation / failed, with one plain sentence per `Failure`. Nothing downloads or installs unless the user presses the button; no background checks. `BuildConfig.UPDATER_ENABLED` is true only for a release build that has both `-PreleaseTag` and the release keystore; other builds show one line and no buttons. Tests: 5 ViewModel tests with a fake updater, 1 Robolectric D-pad test. Never run against a real GitHub release or installer.

### Autonomous pass (2026-12-13)
Verification level of everything here: **build verified / host tests only**. Nothing ran on a TV or console.
- [x] Payloads and nexHEN: `/data/nexHEN/payloads` is listed on both consoles beside the GoldHEN/etaHEN folders. The
  activator is read off the folders that exist (nexHEN wins over a leftover GoldHEN/etaHEN folder; since 2026-12-23 the enabler that answers decides first) and sets each
  file's loader port: nexHEN sends `.elf` to 9021 and `.bin` to 9090 on a PS4 only (on a PS5, 9090 is its package
  server: never used); GoldHEN keeps 9090 for `.bin`/`.elf`; a PS4 with no known activator sends only ELF (9021). On a
  PS5 the FTP server is tried on 1337 (etaHEN), then 2121 (nexHEN). The menu shows which rules apply, why a file has
  no Run, and the port that did not answer. Tests: routing rules, activator detection, catalog, FTP fallback.
  Screenshots in `docs/screenshots/payloads-*.png` (Robolectric, opt-in `ScreenshotTest`, see `docs/testing.md` §2.5).
- [x] Session login PIN (finishing `b519243`). Maintainer decision (2026-12-13): no "remember" on the keypad. A
  passcode typed there is sent to the console and never saved, accepted or refused (as REGISTRATION_TRANSFER.md §8.3
  says for the TV); the session backend has no way to save one. A passcode already stored (received from the PC when
  it included one) is still tried first, at most once per session. Tests: coordinator (stored one once, typed one
  sent, refused typed one fails without looping) and a Robolectric test of the prompt (opens on "1", digits masked,
  no Remember control, digits sent).
- [x] Forget a saved passcode (maintainer decision 2026-12-13: stored passcodes are kept, not deleted or migrated
  automatically). Settings → PSN accounts shows "Forget the saved passcode" / "Esquecer o código guardado" per
  registration (console + account), only when that registration holds a passcode; the row never shows the digits or
  their length. A confirmation (Cancel focused) comes first, then a short result line. `CredentialStore.clearPasscode`
  removes only the passcode; the registration stays. Tests (host only): store (only that passcode removed, other
  fields and the other account unchanged, missing registration is a no-op with no rewrite, the encrypted file never
  holds the digits) and a Robolectric D-pad test (hidden without a passcode; Cancel keeps it; Forget removes it).
  Build verified / host tests only.
- [x] NOVA client aligned with NOVA-SDK `127d6fb` (no protocol or crypto change; no pairing UI, `:nova` is still not
  used by `:app`): the unsolicited `"id":null` SESSION_EXPIRED / UNAUTHENTICATED ends the session at once and keeps
  the stored credential (L2); `unpair()` revokes the device's own id and deletes the credential only after the Bridge
  confirms; a capability whose `permission_required` is an unknown scope is skipped (§9); an HTTP 503 on the upgrade
  is "Bridge full", retryable with its `Retry-After`, and maps to `unreachable`, as does SESSION_EXPIRED (PROVIDER.md
  §6.4). `crypto-v1.json` is byte-identical at 127d6fb. The interop job pin moves to 127d6fb and gains session-expiry,
  self-revoke and 503 tests against the mock Bridge (run locally against a mock built from 127d6fb: 5/5).
- [x] Registration transfer PC → TV (orbislink-transfer/1): gated, not changed. It is now experimental and off by
  default: only a debug build made with `-PexperimentalTransfer=true` shows "Receive registration from PC", the
  recommended button on an unregistered console, the "TV name for PC transfer" setting and their routes; a release
  build is always off and a tagged build refuses the flag. Without it an unregistered console opens on the registration
  form. In the release APK R8 removes the receiver: its dex holds none of the receiver's protocol strings (checked with
  `strings` on the unsigned release build, with and without the flag: only the debug build type reads it). Step 2 (save) now says the registration is shared with the PC (REGISTRATION_TRANSFER.md §10.3); screenshot
  `docs/screenshots/receive-save-step-shared-warning.png`. Audit: vectors byte-identical to NOVA-SDK 127d6fb, SAS from
  HKDF over the ECDH secret, the TV only sends TV_COMMIT/TV_REVEAL/TV_RESULT/ABORT, a passcode is only stored when the
  PC sent one, and the registration goes to the Keystore-encrypted `CredentialStore`.
- [x] Transfer receiver review fixes (no protocol or crypto change): a peer ABORT or disconnect with the dialog open
  gets no answer at all (no TV_RESULT), and a stray frame then is a `protocol` failure (ABORT 0x03); Cancelar's ABORT
  write runs off the main thread; the interface list failing no longer crashes the announcer; the window opens once per
  screen even if the screen is recreated; Cancelar while waiting says "not saved", not "time ran out"; step 2 shows
  console, account and PC each on its own clipped line (§7); `\u` escapes take ASCII hex digits only. Tests: loopback
  dialog tests (abort, disconnect, stray frame: what the TV writes), start-once. Screenshot refreshed.
- [x] Maintainer decisions (2026-12-13) on the transfer. It stays experimental (debug build type only) until it has
  been tested on a real TV and console and an independent review has no open points. The TV may keep the account label
  the PC sent (`account.name`): audited, no change needed. It is stored only in the Keystore-encrypted PSN account
  store (`psn-accounts.bin`, no-backup dir, AES-GCM under the app's Keystore key; `PsnAccountStoreTest` checks the file
  holds no plain ID or name), `PsnAccount.toString()` redacts it, and the app has no `Log`/Timber/println call and no
  log file, so it reaches no log or crash text. The TV name is the only transfer value in plain prefs, and it is the
  user's neutral TV name, not an account label.
- [x] Later decision by the maintainer: a `vX.Y.Z-dev.N` pre-release may carry the receiver, still experimental, when
  the repository variable `ORBISLINKTV_TRANSFER_IN_DEV` is `true` (`-PtransferInPrerelease`, refused by the build on a
  stable tag or none); its release notes say it is not yet tested with a real TV and console. **Build verified** with a
  throwaway key and a fake `-dev.99` tag: with the flag R8 keeps `ReceiveTransferViewModel`, `ReceiveState`,
  `TvNameStore` and `RegistrationReceiver`'s classes, without it none of them; a stable tag with the flag fails.

## In progress
- [ ] About screen: notices of the dependencies (Apache-2.0 for AndroidX, etc.), required by ADR-0002 §3 before any distribution
- [ ] Back from the full license puts focus on the About tab, not on the "Full license" button (minor)

## Blocked
- [ ] ADB data from the reference device `MITV-AFKR0` (Android TV 11): ABI, codecs, DualSense (D11)
- [ ] `PLAN_OrbisLink_TV.md` does not exist (D1). Until it is provided, the project brief serves as the plan.

## Decisions required
See `docs/audit.md` §10. Still open:
- D1;
- D8 (updater contract, ADR-0003: approve before Sprint 4);
- D9c (release signing, Sprint 4);
- D11 (ADB access to the reference device);
- D12.

minSdk 28 and the ABIs in ADR-0004 stand as a conservative proposal (reversible).

## Latest builds/tests
| Command | Result | Environment |
|---|---|---|
| OrbisLinkTV: `./gradlew assembleDebug lintDebug` (skeleton) | ✅ build; lint 0 errors, 2 warnings | Linux container, JDK 21, SDK 37.1 |
| OrbisLinkTV: `./gradlew assembleDebug testDebugUnitTest lintDebug` (skeleton + native) | ✅ BUILD SUCCESSFUL | Linux container, NDK 28.2, CMake 3.22.1 |
| GitHub CI on `ae0b527` | ✅ Android job + `chiaki-unit` job | GitHub Actions `ubuntu-latest` |
| OrbisLinkTV: `./gradlew assembleDebug testDebugUnitTest lintDebug` (shell + native) | ✅ BUILD SUCCESSFUL; 3/3 tests; lint `:app` 0 errors, 2 warnings (banner, icon: waiting for design); `:remoteplay` no issues | Linux container |
| chiaki-ng: `cmake -DCHIAKI_ENABLE_TESTS=ON … && ctest` (host) | ✅ 110/110 munit tests | GCC 13.3, system OpenSSL 3.0.13 |
| OrbisLinkTV 2026-12-11: `./gradlew --max-workers=1 assembleDebug testDebugUnitTest lintDebug assembleRelease` (3 ABIs) | ✅ BUILD SUCCESSFUL; JVM `:app` 47/47, `:remoteplay` 76/76; lint `:app` and `:remoteplay` no issues | Linux container, NDK 28.2 |
| Host: `chiaki-unit` + `:remoteplay` native host tests | ✅ 110/110 munit; 3/3 | GCC, system OpenSSL 3 |
| Device / PS5 | ❌ not tested (no hardware connected) | — |

## Active agent tasks
| Agent | Task | Branch/worktree | Status | Deliverable |
|---|---|---|---|---|
| — | none active | — | — | — |

## Backlog: user requests (2026-12-06)
Bring over what makes sense from OrbisLink, organised in tabs usable with a DualSense/DualShock (or any HID gamepad) and/or the TV remote.

| Feature | OrbisLink reference | Needs | Sprint |
|---|---|---|---|
| Gamepad navigation: D-pad/left stick move, Cross select, Circle back, L1/R1 switch tabs | `qt/gamepad.cpp`, `qt/input_map.cpp` | — | 2 (Agent A, in progress) |
| Stream settings: resolution (360p/540p/720p/1080p), FPS (30/60), bitrate (auto/custom), codec (H.264; HEVC only if the TV has a decoder) | `stream/session.h` `SessionSettings` | session (Sprint 2) | 2 |
| Stream overlay: resolution, measured FPS, bitrate/speed, packet loss, latency; mute; disconnect | `qt/stream_controller.h` | session | 2 |
| DualSense haptics played as rumble (the PS5's haptic audio turned into motor strength; works through Android's rumble API). Adaptive triggers need raw HID output, which Android apps cannot send over Bluetooth (USB only, to be researched) | OrbisLink beta `stream/dualsense.{h,cpp}` | session | 2 |
| Wake from rest mode, login PIN/passcode prompts, several PSN accounts, console found again after an IP change | `stream/discovery.h` `wakeup`, `stream_controller` | registration (D9) | 2 |
| Captures tab: console screenshots/clips over FTP, view full screen, save to the TV. On a PS5 only the previews are readable (the originals are encrypted) | `qt/captures_controller.{h,cpp}`, `ftp/ftp_client.cpp` | console with FTP (PS4 GoldHEN, PS5 etaHEN/ftpsrv) | 3 |
| Payloads tab: list the payloads/plugins already on the console, choose what starts at boot, run one now through the console's loader. **Decided by the user (2026-12-06): the TV only runs payloads that already exist on the console**; nothing is downloaded or uploaded | `qt/payloads_controller.{h,cpp}` | jailbroken console with FTP and a loader | 3 |
| Trophy vault: a PS4 user's trophies read over FTP from `/user/home/<user>/trophy/db/trophy_local.db` (SQLite, read with Android's own SQLite), each game with icon, progress and trophies; trophy files copied to the TV. **Read only (user decision, 2026-12-06): nothing is unlocked, written or deleted on the console.** PS5 not supported yet (it stores trophies another way) | OrbisLink **beta** (`0877ee6`): `qt/trophies_controller.{h,cpp}`, `qml/orbislink/TrophiesView.qml` (🧪 there: mock console only) | console with FTP (PS4 GoldHEN) | 3 |

Not wanted: game install, file manager. Not planned for the TV: PS1/PS2 converter, homebrew store, cheats, microphone.

**Scope (owner rule, 2026-12-21; docs/design.md "Scope"):** the TV keeps Remote Play, the microphone, controllers, the
Payloads page (run what is already on the console, QR of official pages), the registration transfer, NOVA
(since 2026-12-24 also connecting, reconnecting and updating it, below), and gets the Store (what the PC's store lists, installed by the console, with the same checks) and the Trophy
Vault (read-only). Captures and the rest stay out. No signing, building
or converting games on the TV, no keys.

**2026-12-23:** the Store and the Trophy Vault are in one tree, both opened from an unlocked console's card. Verified in
build only: nothing of either has run on a console (docs/testing.md has what to try, docs/design.md what is **por
confirmar**). PS5 trophies are an experiment of the test builds that carry the owner's switch.

**2026-12-24, scope change:** the TV may connect, reconnect and update NOVA on the console, in test builds, with the PC
app's rules (docs/design.md "NOVA on the console"). It is the one file the TV ever sends to a loader, always NOVA-HEN's
official release; everything else on the Payloads page still only runs what is on the console. The logic is done and
tested against made-up servers; its screens are next, and nothing of it has run on a console.

Open points:
- Store: deleting a removed app instead of keeping it in `/data/orbislink/removed` (the owner's; one line).
- Trophy Vault: a PS5 user with some games unread has no Try again on the games page.
- CI: the 165 MB native runtime of the trophy tests comes from Maven Central on every run; a cache would spare a 429.
- FTP client: port OrbisLink's own client to Kotlin (no new dependency) or use Apache Commons Net (Apache-2.0); decide at the start of the Captures work.
- Payloads: decided, only those already on the console (no community list, no upload from the TV).

## Backlog: next update (user request, 2026-12-14)
- The red "Delete"/"Forget" text (#FF8A95 on a 26% panel) may miss 7:1 over bright Orbit frames: add it to the
  contrast test.
- The NOVA interop test `sessionExpiryEndsTheSessionKeepsTheCredentialAndLoginWorksAgain` races its 1.5 s TTL in CI:
  give it a more generous TTL.

## Risks
See `docs/audit.md` §9. The main ones:
- display sink crash (Sprint 2);
- registration keys in logs (Sprint 2);
- decoder latency and hardware variety;
- OpenSSL at EOL.

## Next actions
1. Sprint 2 (Remote Play core): JNI for discovery, registration and session, with the display sink and the log filter (SEC-01) from the start.
2. Agent D: extend the D-pad focus tests over the integrated shell.
3. Android TV emulator in CI (decide whether it is justified now).
4. Install on the reference device once ADB is available.
