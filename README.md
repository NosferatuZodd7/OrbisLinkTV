<p align="center"><img src="docs/branding/orbislinktv-logo-512.png" alt="OrbisLink TV logo" width="160"></p>

# OrbisLink TV

Remote Play for a PS4 or PS5 on Android TV and Google TV, built on the [chiaki-ng](https://github.com/streetpea/chiaki-ng)
core library and driven by the TV remote, the D-pad or a controller.

> **Status:** stable **v0.1.1**, beta `v0.1.2-dev.N`. Remote Play has been played by the maintainer on an Android TV
> box with a PS4: discovery, registration, video, sound (TV speakers and Bluetooth headphones) and a DualSense
> controller, touchpad included. A PS5 has not been tried from a TV yet. The Store and the Trophy Vault have not run
> on a console yet. Everything else is covered by
> automated tests (JVM, Robolectric and host native tests), as [Status](#status) says.

**NOVA ecosystem:** [OrbisLink](https://github.com/NosferatuZodd7/OrbisLink) (desktop app),
[OrbisLink TV](https://github.com/NosferatuZodd7/OrbisLinkTV) (Android TV app),
[NOVA Runtime](https://github.com/NosferatuZodd7/NOVA-HEN) (console services payload, repository `NOVA-HEN`) and
[NOVA-SDK](https://github.com/NosferatuZodd7/NOVA-SDK) (Bridge protocol and client SDK).
How they fit together: [docs/ECOSYSTEM.md](docs/ECOSYSTEM.md).

<p align="center"><img src="docs/screenshots/consoles-previews-medium-1080p.png" alt="The Consoles page: a console with its last screen played and its running game" width="720"></p>

## Status

Two versions: the **stable** one (from `main`, `vX.Y.Z`) and the **beta** (from the `beta` branch, `vX.Y.Z-dev.N`),
where new work lands first. Choose the channel in **Settings → Updates**.

| Mark | Means |
|---|---|
| ✅ | Verified on a real console (or needs none) |
| 🧪 | Built and covered by automated tests; not yet confirmed on a real console |
| 🚧 | In development |
| — | Does not apply |

| Feature | PS4 | PS5 |
|---|---|---|
| Finding consoles on the local network | ✅ | 🧪 |
| Adding a console by address | 🧪 | 🧪 |
| Registering the TV with the console's PIN and a PSN Account ID; saved accounts offered again | ✅ | 🧪 |
| Waking a console from rest mode | 🧪 | 🧪 |
| Streaming: video (H.264; HEVC on a PS5 when the TV decodes it), sound, stream settings in a console's ⋯ sheet | ✅ | 🧪 |
| Sound through Bluetooth headphones, with a shorter buffer | ✅ | 🧪 |
| A DualSense, its touchpad included: the left or right half from the finger (Select or Start in PS2 classics) | ✅ | 🧪 |
| A DualShock 4 and generic gamepads; rumble | 🧪 | 🧪 |
| Stream menu: resolution, fps, bitrate, packet loss, latency; mute, rest mode, disconnect, touchpad clicks | 🧪 | 🧪 |
| Console previews: the last screen played (kept on the TV), and the running game's icon on an unlocked console | 🧪 | 🧪 |
| Payloads: a GoldHEN, etaHEN, nexHEN or OnionHEN console's payloads, run or started at boot, each after a confirmation | 🧪 | 🧪 |
| Store: the apps of OrbisLink's own store (prosperostore.net and PKG-Zone), checked and installed on an unlocked console, each after a confirmation | 🧪 | 🧪 |
| Trophy Vault: an unlocked console's trophies, read-only; PS5 games in some test builds only, as an experiment | 🧪 | 🚧 |
| Updates from this repository's Releases, Stable or Beta channel | 🧪 | 🧪 |
| NOVA (`:nova`): a console's NOVA page, which connects, reconnects, updates and pairs it and shows its free space; beta builds with the experimental switch only | 🧪 | 🧪 |

## Features

| Module | What it does |
|---|---|
| `:app` | The TV interface: Consoles, Settings and About, for the D-pad, the TV remote or a gamepad. A console page with its picture, state and actions, where Play connects in place and grows into the stream; stream settings in its ⋯ sheet; a full-screen stream with its menu; Settings in two panes (size, controllers and their test, microphone, look, PSN accounts, updates, what was left on the consoles); About with the credits and the licences. On an unlocked console's card, its Payloads, the Store and its trophies. English, with a pt-PT translation. |
| `:remoteplay` | Remote Play through chiaki-ng: discovery, registration, waking, streaming with sound, controllers and rumble. Registration keys are kept encrypted under an Android Keystore key. |
| `:updater` | Updates from this repository's GitHub Releases. Nothing is downloaded or installed until you press the button; the APK is installed only if its hash, size, package, signing certificate and version all check out, and Android always asks for the final confirmation. On only in release builds. |
| `:nova` | Kotlin client for the NOVA Bridge protocol: pairing, login, signed requests, events. Credentials are kept encrypted under an Android Keystore key. Checked against NOVA-SDK's crypto test vectors and its mock Bridge. |
| `:trophies` | A console's trophies read over its FTP, read-only: nothing is written, unlocked or decrypted. Its screens are in `:app` (`ui/trophies`), opened from an unlocked console's card. PS4 consoles; PS5 games in test builds only. |

Local network only: Remote Play over the internet (PSN) is not supported.

### Screenshots

Rendered by the test suite at 1080p, most in the app's pt-PT translation, with sample consoles and accounts
([`docs/screenshots/`](docs/screenshots/) has every screen at every size).

| | |
|---|---|
| <img src="docs/screenshots/consoles-row-medium-1080p.png" alt="A console not registered yet, and the row of consoles" width="420"> | <img src="docs/screenshots/register-pin-medium-1080p.png" alt="Registering the TV: the console's 8-digit PIN" width="420"> |
| A console not registered yet, and the row of consoles | Registering the TV: the console's 8-digit PIN |
| <img src="docs/screenshots/stream-menu-stats-medium-1080p.png" alt="The stream menu with the stream's figures" width="420"> | <img src="docs/screenshots/settings-controllers-medium-1080p.png" alt="Settings: controllers, the PlayStation buttons and the controller test" width="420"> |
| The stream menu with the stream's figures | Settings: controllers, the PlayStation buttons and the controller test |
| <img src="docs/screenshots/settings-psn-accounts-medium-1080p.png" alt="Settings: saved PSN accounts and saved console codes" width="420"> | <img src="docs/screenshots/payloads-grouped.png" alt="Payloads on a console, grouped by folder" width="420"> |
| Settings: saved PSN accounts and saved console codes | Payloads on a console, grouped by folder |

## Requirements

- An Android TV or Google TV device with Android 9 (API 28) or newer, ARM (32- or 64-bit) or x86_64.
- A PS4 or PS5 on the same local network, with Remote Play enabled.
- For Payloads, the Store, the trophies and the game icons: a console in homebrew state with its FTP server on
  (GoldHEN, etaHEN, nexHEN or OnionHEN). Packages from the Store also need the console's package installer open or turned on:
  Remote Package Installer (GoldHEN), DPI v2 (etaHEN) or nexHEN's own; on a PS5, also Prospero Manager, whatever the jailbreak. OnionHEN has none of its own that the app can use. The Store says when none answers, and what to do.

## Download

From this repository's [Releases](https://github.com/NosferatuZodd7/OrbisLinkTV/releases): `OrbisLinkTV-<version>.apk`,
with its `.sha256` and `update-manifest.json`. Every APK is signed with the same release key.

- **Stable**: `vX.Y.Z`, published from `main` after the maintainer approves it.
- **Beta**: `vX.Y.Z-dev.N`, published as a pre-release on every push to `beta`.

Only the three most recent betas and the latest stable stay published. Install the first APK by hand (from a USB
drive or a file manager); from then on the app updates itself in **Settings → Updates**.

## Usage

1. Open **Consoles**: the consoles on the network show by themselves. Not there? **Add by IP**.
2. Pick a console and **Register**: on the console, Settings → Remote Play Connection Settings → Add Device shows an
   8-digit PIN; enter it with your PSN Account ID.
3. **Play**. Options held then Create opens the stream menu; Create held then Options is a touchpad click.
4. An unlocked console has **Store** and **Trophies** on its card. They are gone when it restarts without its jailbreak.

## Safety and privacy

- Local network only; nothing goes to a cloud service. The app reaches the internet for two things: GitHub when you
  check for updates, and, once you open the Store, prosperostore.net (or its old address, homebrew.page) and PKG-Zone
  for their lists, pictures and the apps you install (and GitHub for the official tools, in test builds that have them).
- The Store hosts nothing and shows what those two list. An app is checked against its store's own signature or hash,
  goes to the console only after you confirm, and replaces the installed one only once it is whole there.
- The Trophy Vault writes nothing on the console and keeps no copy; user names stay on the screen.
- Registration keys and NOVA credentials are kept encrypted under an Android Keystore key, never in clear text and
  never in logs.
- The microphone is off by default. Turned on in **Settings → Microphone in Remote Play**, the app asks for permission
  then (on Android 12 and later also Nearby devices, for Bluetooth headphones), and the microphone goes only to the
  console during Remote Play (voice chat); it is never saved or logged. **Test microphone**, next to it, shows which
  microphone is used and its level, and records nothing. With Bluetooth headphones Android switches them to call mode
  while the microphone is on, so game sound in them drops to call quality.
- Payloads are run or set to start at boot only after a confirmation on screen. No exploits, no signature or DRM
  bypass, no console keys.

## Building

```sh
git clone --recursive https://github.com/NosferatuZodd7/OrbisLinkTV.git
cd OrbisLinkTV
./gradlew assembleDebug
```

Needs JDK 17 or newer (CI uses 21), the Android SDK (`local.properties` with `sdk.dir`, or `ANDROID_HOME`) with
NDK 28.2.13676358 and CMake 3.22.1, and `protoc` with Python's `protobuf` module (chiaki-ng's nanopb generator).
`.github/workflows/ci.yml` has the exact steps. Tests: `./gradlew testDebugUnitTest lintDebug`.

## Documentation

- [`docs/design.md`](docs/design.md): every screen, its focus order and its screenshots
  ([`docs/screenshots/`](docs/screenshots/))
- [`docs/architecture.md`](docs/architecture.md), and the decision records in [`docs/decisions/`](docs/decisions/)
- [`docs/release-process.md`](docs/release-process.md): channels, signing and the one-time setup
- [`docs/testing.md`](docs/testing.md), [`docs/security-review.md`](docs/security-review.md), [`docs/audit.md`](docs/audit.md)
- [`docs/agent-progress.md`](docs/agent-progress.md): where the app stands, the decisions that hold and what is open

## License

OrbisLink TV is free software: you can redistribute it and/or modify it under the terms of the
GNU Affero General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version, with the additional permission to link
with OpenSSL stated at the end of [LICENSE](LICENSE). chiaki-ng is AGPL-3.0-only with the same
OpenSSL permission.

This program is distributed WITHOUT ANY WARRANTY; see [LICENSE](LICENSE).

## Trademarks

"PlayStation", "PS4", "PS5", "DualShock", "DualSense" and "Remote Play" are trademarks of Sony Interactive
Entertainment. This project is not affiliated with or endorsed by Sony.
