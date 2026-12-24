# Agent progress

Where the app stands, the decisions that hold, and what is open. How each part works and looks is in
[design.md](design.md), how it is tested (and what to try on a console) in [testing.md](testing.md), how it is released
in [release-process.md](release-process.md). The day-by-day log of the first sprints is in this file's git history.

## Where it stands (2026-12-24)

Stable **v0.1.1** (from `main`), beta `v0.1.2-dev.N` (from `beta`). The [README](../README.md#status) says feature by
feature what was verified on a real console: Remote Play was played on an Android TV box with a PS4. A PS5 was never
tried from a TV, and nothing of the Store or the Trophy Vault has run on a console.

Built, each with its automated tests:

- **Remote Play** (`:remoteplay`): chiaki-ng's library, unmodified (submodule), under our own CMake build and JNI (ADR-0001);
  discovery, registration, wake-up, session with video, sound, microphone (off by default), controllers and rumble;
  reconnection, login passcode, rest mode. Registration keys are encrypted under an Android Keystore key.
- **The interface** (`:app`): Consoles, Settings and About, for the remote, the D-pad or a gamepad, in English and
  European Portuguese, at three interface sizes; the Orbit, Aurora, Gradient and Solid backgrounds.
- **On an unlocked console's card**: Payloads (runs or starts at boot what is already on the console), the **Store**
  (what the PC app's store lists, with the same checks, installed by the console) and the **Trophy Vault** (read-only;
  PS5 games in test builds only).
- **Updates** from this repository's Releases (`:updater`, ADR-0003); only a signed release build updates itself.
- **Experimental**, off unless a build asks for them, never in a stable release: receiving a registration from the PC,
  and the NOVA page (`:nova`, checked in CI against NOVA-SDK's mock Bridge at a pinned commit). The page
  connects, reconnects, updates and pairs NOVA, and shows its free space, choices and permissions; all of it is tested
  against made-up servers, and nothing of it has run on a console (what to try there: testing.md §10).
- **CI**: build, unit tests and lint, again as a `-dev.N` pre-release; chiaki-ng's own tests and our native ones on the
  host, with the APK's OpenSSL; the NOVA interop; no attribution in commit messages. Read-only token.

## Decisions that hold

The maintainer's, unless a document is named. A request beyond them goes to the maintainer first.

- **Scope:** design.md, "Scope". Out: game files and saves, captures, a file manager, converters, building or signing
  games, keys, internet play.
- **Languages:** English for the default interface, code, commits and docs; pt-PT as the complete second interface.
- **Licence:** AGPL-3.0-or-later with the OpenSSL permission (ADR-0002). **Platform:** Android 9 and later, three ABIs
  (ADR-0004). LAN only. A DualSense is presented to the console as a DS4 with rumble.
- **Payloads:** the Payloads page only runs payloads already on the console; it never sends or downloads one. The one
  exception in the app, decided by the maintainer: in test builds (`-dev.N`) the TV may connect, reconnect and update
  NOVA, with NOVA-HEN's official release only (design.md, "NOVA on the console").
- **Trophies:** read over FTP only; nothing on the console is written, deleted or unlocked.
- **Login passcode:** one typed on the TV is sent to the console and never saved. One received from the PC is kept, tried
  first once a session, and can be forgotten in Settings > PSN accounts.
- **Registration from the PC:** experimental until it has been tested on a real TV and console and an independent review
  has no open points. A `-dev.N` pre-release carries it only when the repository variable `ORBISLINKTV_TRANSFER_IN_DEV`
  is `true`. The account's name the PC sends may be kept, encrypted; it is never logged.
- **Reference:** what the PC app does is read from OrbisLink's `beta` branch.
- **Examples:** made-up data only (addresses in 192.0.2.x, "PlayerOne", "Jogo de Exemplo", PPSA00000).

## Open

- **To try on a console:** the lists in testing.md §4, §5 and §10 (§11 is what the owner has seen on a TV); design.md
  marks **por confirmar** what nobody has seen yet.
- **Reference box** (Android TV 11): its ABI, codecs and how it sees a DualSense were never measured with adb (D11 in
  [audit.md](audit.md) §10).
- **OpenSSL 3.5** in place of 1.1.1w has only run in host tests: it goes out alone in a `-dev` test build, and no stable
  release comes out before the owner has tried that build on the PS4 (D6 in [audit.md](audit.md) §10; testing.md §10).
- **Store:** an app removed is kept on the console, in `/data/orbislink/removed`; whether to delete it is the
  maintainer's to decide.
- **Remote Play:** one registration per console is assumed; Opus's pre-skip is not given to the decoder (at most 80 ms
  of sound at the start); a frame larger than one MediaCodec input buffer is split.
- **Adaptive triggers** need raw HID output, which Android does not give apps over Bluetooth; over USB it is not studied.
- Smaller known limits are in the code, after `shortcut:`.
