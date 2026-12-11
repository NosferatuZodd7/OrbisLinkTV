<p align="center"><img src="docs/branding/orbislinktv-logo-512.png" alt="OrbisLinkTV logo" width="256"></p>

# OrbisLink TV

PS5 Remote Play for Android TV, built on the [chiaki-ng](https://github.com/streetpea/chiaki-ng) core library.
Companion of [OrbisLink](https://github.com/NosferatuZodd7/OrbisLink) (desktop).

> Status: early development (Sprint 1). Nothing here is ready for use yet.

## Requirements

- Any reasonably recent Android TV / Google TV device: Android 9 (API 28) or newer.
- A PlayStation 5 on the same local network.

## Building

```sh
git clone --recursive https://github.com/NosferatuZodd7/OrbisLinkTV.git
cd OrbisLinkTV
./gradlew assembleDebug
```

Needs JDK 17+ and the Android SDK (`local.properties` with `sdk.dir`, or `ANDROID_HOME`).

## Documentation

`docs/` holds the audit, the architecture, the decision records (`docs/decisions/`) and the progress log.
Start with `docs/agent-progress.md`.

## License

OrbisLink TV is free software: you can redistribute it and/or modify it under the terms of the
GNU Affero General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version, with the additional permission to link
with OpenSSL stated at the end of [LICENSE](LICENSE). chiaki-ng is AGPL-3.0-only with the same
OpenSSL permission.

This program is distributed WITHOUT ANY WARRANTY; see [LICENSE](LICENSE).

## Trademarks

"PlayStation", "PS5", "DualSense" and "Remote Play" are trademarks of Sony Interactive
Entertainment. OrbisLink TV is not affiliated with or endorsed by Sony.
