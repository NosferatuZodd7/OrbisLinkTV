# ADR-0004 — Platform baseline: package, SDKs, ABIs, toolchain, native deps

- Status: **Partially accepted** (2026-12-06): the user decided the compatibility requirement, `applicationId` = `io.github.nosferatuzodd7.orbislinktv`, the TLS library for the MVP and DualSense handling. The remaining rows are still proposals
- Date: 2026-12-06
- Evidence: `docs/audit/chiaki-ng.md` §1.3, §5; `docs/baseline.md`; AAR manifests on Google's Maven (read by the lead)

## Requirement (user, 2026-12-06)

> The app must work on **any reasonably recent Android TV**, regardless of model and brand. (translated from Portuguese)

Engineering consequences:

- No manufacturer-specific logic as the main path. Codecs, audio and input are detected at runtime (`MediaCodecList`, `InputDevice`, `AudioManager`). Per-SoC heuristics only come in as a documented fallback.
- H.264 by default, because every Android TV decoder supports it. HEVC is only used if a decoder exists.
- The manifest must serve any TV launcher:
  - `LEANBACK_LAUNCHER` + `android:banner`;
  - `uses-feature android.hardware.touchscreen required=false`;
  - `android.software.leanback required=false`.
- Input accepts any HID gamepad (the DualSense is one case, not the only one). The UI is always navigable with just the TV remote (D-pad).

### Reference device (the user's, "About" screenshot)

| Field | Value |
|---|---|
| Model | `MITV-AFKR0` (Xiaomi) |
| Android TV OS | 11 (API 30) |
| Security patch | 2023-09-05 |
| Kernel | `5.4.210-android12-9-gf43fb24e1fd8-ab737` (GKI 5.4 → 64-bit kernel; userspace ABI to be confirmed) |
| Build | `RTT0.211222.001.737 release-keys` |

It is the physical validation device (`Device verified`), but it does not define the target: the target is any Android TV ≥ minSdk.

## Proposed decisions

| Topic | Proposal | Why | Irreversible? |
|---|---|---|---|
| `applicationId` | **[DECISION by the user]** e.g. `io.github.nosferatuzodd7.orbislinktv` | It cannot be `com.metallic.chiaki`. After the first distributed build it can no longer change: users would have to reinstall | **Yes** |
| minSdk | **28 (Android TV 9, 2018+)** | "Reasonably recent". The technical floor would be 24, because Compose 1.13.1 (BOM 2026.12.00) declares `minSdkVersion=24` and `tv-material` 1.1.0 declares 23. 28 brings `GET_SIGNING_CERTIFICATES` for the updater and `AMediaCodec_setAsyncNotifyCallback` in the NDK. The reference device is API 30 | No: it can be lowered down to 24, with fallbacks in the updater and the decoder |
| targetSdk / compileSdk | the latest supported by the stable AGP in Sprint 1 | Android requirement, no impact on the device | No |
| ABIs | `armeabi-v7a` + `arm64-v8a` + `x86_64` (universal APK) | Any brand: there are TVs and boxes with 32-bit-only userspace, so `armeabi-v7a` is mandatory. `x86_64` covers emulators and the rare Intel TVs. `x86` is left out (no relevant TV devices; reassess if someone asks for it) | No |
| Controller rumble | `InputDevice.getVibratorManager()` (API 31+) with fallback to `InputDevice.getVibrator()` (API 16+) | The reference device is API 30, below 31 | No |
| Toolchain (Sprint 1) | Gradle 9.x, stable AGP 9.5.x, Kotlin 2.5.x, Compose BOM 2026.12.00, `androidx.tv:tv-material` 1.1.0, NDK 28.2.13676358, CMake 3.22.1+, JDK 21 | Current stable versions (checked on Google's Maven and the Gradle portal on 2026-12-06) | No |
| Native deps | **Pinned and verified** sources: git submodules for json-c and miniupnpc, OpenSSL and Opus by release tarball with `URL_HASH` | Today json-c and miniupnpc are downloaded without a hash (supply chain). This session's proxy blocks `codeload.github.com` | No |
| chiaki-lib TLS/crypto | **Decided by the user (2026-12-06, D6):** OpenSSL 1.1.1w in the MVP; migrating to OpenSSL 3.x is mandatory before the public beta. **Now OpenSSL 3.5** (`remoteplay/src/main/cpp/openssl.cmake`), static, one version for the three ABIs and CI's host tests | 3.5 is the LTS branch, supported until 2030-04-08; 1.1.1w no longer receives security fixes. The host tests show the same bytes as 1.1.1w; a real console has still to be tried, and no stable release comes out before that (D6) | No |
| Default codec | H.264 until there are measurements on the box; HEVC as an option | The OrbisLink desktop uses H.264 and is validated on a real console; HEVC latency on Amlogic is yet to be measured | No |
| DualSense (MVP) | **Decided by the user (2026-12-06, D10):** present as DS4 (`enable_dualsense=false`) + rumble (see the "Controller rumble" row); haptics and adaptive triggers are research after the MVP | No public API for haptics and adaptive triggers over Bluetooth (inference) | No |
