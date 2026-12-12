<p align="center"><img src="docs/branding/orbislinktv-logo-512.png" alt="OrbisLinkTV logo" width="256"></p>

# OrbisLink TV

Remote Play for PS4 and PS5 on Android TV, built on the [chiaki-ng](https://github.com/streetpea/chiaki-ng) core
library. It is the TV member of the NOVA ecosystem: the companion of [OrbisLink](https://github.com/NosferatuZodd7/OrbisLink)
(desktop), with a client for the Bridge of the [NOVA Runtime](https://github.com/NosferatuZodd7/NOVA-HEN), the
services payload for a console that is already in homebrew state ([NOVA-SDK](https://github.com/NosferatuZodd7/NOVA-SDK)
holds the protocol).

> Status: in development, version 0.1.0, no release published yet. Everything below is built and covered by automated
> tests (JVM, Robolectric and host native tests). **Nothing has run on a TV, a controller or a console yet.**

## What is in it

| Module | What it does |
|---|---|
| `:app` | The TV interface: Consoles, Settings and About tabs, driven by the D-pad, the TV remote or a gamepad. Stream settings before a session, and a full-screen stream with an overlay (resolution, fps, bitrate, packet loss, latency), mute, rest mode and disconnect. English, with a pt-PT translation. |
| `:remoteplay` | Remote Play through chiaki-ng: finds PS4 and PS5 consoles on the local network (or by address), registers the TV with the console's PIN and the PSN Account ID, wakes a console from rest mode, and streams (H.264; HEVC on a PS5 when the TV can decode it) with sound, controllers (DualShock 4, DualSense, generic gamepads) and rumble. Registration keys are kept encrypted under an Android Keystore key. |
| `:updater` | Updates from this repository's GitHub Releases, Stable or Beta channel, chosen in Settings. Nothing is downloaded or installed until you press the button; the APK is installed only if its hash, size, package, signing certificate and version all check out, and Android always asks for the final confirmation. On only in release builds. |
| `:nova` | Kotlin client for the NOVA Bridge protocol: pairing, login, signed requests, events, and the NOVA console provider. Credentials are kept encrypted under an Android Keystore key. Checked against NOVA-SDK's crypto test vectors and its mock Bridge; **not used by the app yet**. |

Local network only: Remote Play over the internet (PSN) is not supported.

## Requirements

- Any reasonably recent Android TV / Google TV device: Android 9 (API 28) or newer, ARM (32- or 64-bit) or x86_64.
- A PS4 or PS5 on the same local network, with Remote Play enabled.

## Building

```sh
git clone --recursive https://github.com/NosferatuZodd7/OrbisLinkTV.git
cd OrbisLinkTV
./gradlew assembleDebug
```

Needs JDK 17 or newer (CI uses 21), the Android SDK (`local.properties` with `sdk.dir`, or `ANDROID_HOME`) with
NDK 28.2.13676358 and CMake 3.22.1, and `protoc` with Python's `protobuf` module (chiaki-ng's nanopb generator).
`.github/workflows/ci.yml` has the exact steps.

## Documentation

`docs/` holds the audit, the architecture, the decision records (`docs/decisions/`), the test plan, the release
process ([docs/release-process.md](docs/release-process.md)), how the apps fit together
([docs/ECOSYSTEM.md](docs/ECOSYSTEM.md)) and the progress log. Start with `docs/agent-progress.md`.

## License

OrbisLink TV is free software: you can redistribute it and/or modify it under the terms of the
GNU Affero General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version, with the additional permission to link
with OpenSSL stated at the end of [LICENSE](LICENSE). chiaki-ng is AGPL-3.0-only with the same
OpenSSL permission.

This program is distributed WITHOUT ANY WARRANTY; see [LICENSE](LICENSE).

## Trademarks

"PlayStation", "PS4", "PS5", "DualShock", "DualSense" and "Remote Play" are trademarks of Sony Interactive
Entertainment. OrbisLink TV is not affiliated with or endorsed by Sony.
