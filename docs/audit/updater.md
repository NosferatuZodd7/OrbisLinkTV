# Audit of the OrbisLink (desktop) updater and proposed contract for OrbisLink TV

Agent C (Updater / GitHub Actions) — Sprint 0, read-only.
Audited source: `/home/user/OrbisLink` (version `project(OrbisLink VERSION 1.4.3)`, `CMakeLists.txt:3`).
All `file:line` references are relative to `/home/user/OrbisLink` unless stated otherwise.
No network calls, builds or commits were made.

---

## 1. Exact location

### 1.1 Core (C++ without Qt, `orbislink_core`)

| File | Symbol | Lines | Role |
|---|---|---|---|
| `src/orbislink/update/update_checker.h` | `struct ReleaseInfo` | 13-35 | Release as GitHub describes it (tag, notes, page, `prerelease`, asset, size, `assetSha256`, `assetSha256Url`) |
| same | `enum class UpdateChannel { Stable, Testing }` | 37 | Channels |
| same | `updateChannelName` / `updateChannelFromName` | 39-40 | Name ↔ channel conversion |
| same | `struct UpdateCheckResult` | 42-48 | `ok`, `updateAvailable`, `message`, `release` |
| same | `class UpdateChecker` + `Config` | 55-97 (`Config` 58-73) | `repository` (64), `channel` (65), `currentVersion` (66), `assetSuffix` (70), `apiBase = "https://api.github.com"` (71), `timeoutMs = 15000` (72) |
| same | `platformAssetSuffix()` | 100 | Asset suffix per platform |
| `src/orbislink/update/update_checker.cpp` | `sha256FromNotes` (anonymous) | 21-48 | Extracts a 64-hex hash from the notes line that contains the asset name |
| same | `updateChannelName` | 52-55 | `"testing"` / `"stable"` |
| same | `updateChannelFromName` | 57-64 | Accepts `testes`/`testing`/`beta` → Testing; `estavel`/`stable` → Stable |
| same | `platformAssetSuffix` | 66-76 | Windows: `"-setup.exe"`; others: empty (page only) |
| same | `UpdateChecker::parseReleases` | 78-141 | JSON → `std::vector<ReleaseInfo>` |
| same | `UpdateChecker::pick` | 143-170 | Chooses the release to offer |
| same | `UpdateChecker::describeNothingNew` | 172-188 | "Nothing new" message (warns if the other channel has something) |
| same | `UpdateChecker::check` | 190-258 | HTTP request + error handling + `pick` |
| `src/orbislink/update/version.h` / `.cpp` | `struct Version`, `parseVersion`, `compareVersions`, `comparePreRelease` | h:14-30; cpp:29-64 (pre), 77-108 (parse), 110-130 (compare) | SemVer with `-dev.N` |
| `src/orbislink/update/sha256.h` / `.cpp` | `class Sha256`, `sha256Hex`, `sha256File` | h:16-37; cpp:143-163 (`sha256File`) | Own SHA-256 (no OpenSSL), returns empty if the read does not reach the end (cpp:159-161) |
| `src/orbislink/net/http_client.h` / `.cpp` | `HttpClient::fetch`, `HttpClient::download` | h:35-72; cpp:152-204 (fetch), 213-313 (download) | libcurl transport |
| `CMakeLists.txt` | updater sources in `orbislink_core` | 88-90 | Compilation |

### 1.2 Qt layer (orchestration, threads, UI state)

| File | Symbol | Lines |
|---|---|---|
| `src/orbislink/qt/app_controller.h` | `Q_PROPERTY updateState/updateMessage/updateVersion/updateNotes/updatePageUrl/updateCanInstall/updateProgress` | 125-133 |
| same | `checkForUpdatesNow`, `installUpdate`, `openUpdatePage`, `dismissUpdate`, `loadDemoUpdate`, getters | 396-414 |
| same | `saveUpdateSettings` | 486-487 |
| same | signals `updateChanged`, `updateAvailable` | 538-541 |
| same | members `updateState_ … updateBusy_` | 706-718 |
| `src/orbislink/qt/app_controller.cpp` | `AppController::version()` | 1390 |
| same | `setUpdateState` | 3722-3727 |
| same | `checkForUpdatesNow` | 3729-3777 |
| same | `openUpdatePage` | 3779-3783 |
| same | `dismissUpdate` | 3785-3789 |
| same | `loadDemoUpdate` (screenshots only, `--demo-update`) | 3791-3814 |
| same | `installUpdate` (download + SHA-256 + launch installer) | 3816-3922 |
| same | `settingsMap` (update fields) / `applySettings` | 3959-3961 / 4043-4045 |
| same | `saveUpdateSettings` | 4090-4097 |
| `src/orbislink/qt/main.cpp` | app version (strips leading `v`) | 76-83 |
| same | flag `--demo-update` | 181, 226-227, 455 |
| same | startup check (6 s) | 534-544 |

### 1.3 Settings (persistence)

| File | Symbol | Lines |
|---|---|---|
| `src/orbislink/settings/settings_store.h` | `checkForUpdates = true`, `updateRepository = ORBISLINK_REPOSITORY_STRING`, `updateChannel = "stable"` | 190-207 |
| same | `resolveUpdateRepository` (decl.) | 283-284 |
| `src/orbislink/settings/settings_store.cpp` | write `check_for_updates` | 177 |
| same | write `update_repository`, `update_repository_default`, `update_channel`, `stable_channel_defaulted` | 221-224 |
| same | read | 378, 446-453 |
| same | channel normalisation (migration `testes`→`testing`, invalid→`stable`, one-time reset to `stable`) | 477-483 |
| same | `resolveUpdateRepository` | 559-569 |
| same | `settings.json` path | 626 |

### 1.4 QML (UI)

| File | Lines | What |
|---|---|---|
| `qml/orbislink/Main.qml` | 583-587 | `UpdateDialog` opened on `onUpdateAvailable` |
| same | 615-621 | Demo mode timer |
| `qml/orbislink/UpdateDialog.qml` | 1-231 | "Version X available" dialog: "View on GitHub", "Later", "Install now"/"Open the page", plain-text notes (142-173), progress bar (175-206), UAC notice (208-229). Screenshot: `docs/images/10-update.png` |
| `qml/orbislink/SettingsDialog.qml` | 190-192, 233-235 | Loads/saves `checkForUpdates`, `updateRepository`, `updateChannel` |
| same | 253-262 | `checkUpdatesNow()`: saves the 3 settings and calls `app.checkForUpdatesNow(false)` |
| same | 599-609, 621-635 | "Update check" entry in the rail + status message |
| same | 1479-1523 | "Updates" group: switch, "Repository" field (`owner/name`), "Channel" combo = `["Stable", "Testing (branch builds)"]` (1505), "Check now" button |
| same | 1540-1543 | `AboutPage { onCheckUpdates: … }` |
| `qml/orbislink/AboutPage.qml` | 17, 24-25, 113-155 | Channel tag, "Check for updates", "Source code"/"Releases" links (`https://github.com/<repo>`) |

### 1.5 Who calls what

- `main.cpp:538-543` → `AppController::checkForUpdatesNow(true)` 6 s after startup, if `settings.checkForUpdates` and outside screenshot/diagnostic/selftest modes.
- `SettingsDialog.qml:256-262` and `AboutPage` (via `SettingsDialog.qml:1542`) → `saveUpdateSettings` + `checkForUpdatesNow(false)`.
- `UpdateDialog.qml:63/69/77` → `openUpdatePage` / `dismissUpdate` / `installUpdate`.
- `checkForUpdatesNow` (`app_controller.cpp:3742-3743`) → detached thread → `UpdateChecker(config).check()`.
- `installUpdate` (`app_controller.cpp:3837-3921`) → detached thread → `HttpClient::fetch` (`.sha256`) → `HttpClient::download` → `sha256File` → `QProcess::startDetached`.
- `sha256File` is also used by `store_controller.cpp:1286,1307` (unrelated to the updater).

### 1.6 Documentation

- `README.md:21-25` (channels), `README.md:334-358` (release types, branches, "SHA-256 checked before the installer runs").
- `docs/app-guide.md:1157-1163` (General/About section).
- `docs/status.md:180-182, 199` (status of the updater features).
- `docs/architecture.md`, `docs/specification.md`, `docs/validation.md`: **nothing found** about update/release.

---

## 2. Observed flow, step by step

### 2.1 When it checks

- **Startup**: once, 6000 ms after creating the window, silent if there is nothing new (`main.cpp:534-544`). Conditioned by `checkForUpdates` (default `true`, `settings_store.h:195`).
- **Manual**: "Check now" (Settings → General → Updates), "Update check" in the rail, "Check for updates" in About (`SettingsDialog.qml:256-262, 602-609, 1516-1522`; `AboutPage.qml:124-130`). Works even with `checkForUpdates = false` (`SettingsDialog.qml:1487-1488`).
- **Periodic**: **not found**. There is no recurring timer nor a record of the last check.
- **Mutual exclusion**: `updateBusy_` (`std::atomic<bool>`) prevents a check and a download at the same time (`app_controller.cpp:3731-3732, 3825-3826`); the UI also disables buttons in `checking`/`downloading`.

### 2.2 Check endpoint and transport

- URL: `GET {apiBase}/repos/{repository}/releases?per_page=20` with `apiBase = "https://api.github.com"` (`update_checker.h:71`; `update_checker.cpp:200-201`).
- `repository` = the `updateRepository` setting (`app_controller.cpp:3735`), whose default value is `ORBISLINK_REPOSITORY_STRING`, injected by CMake (`CMakeLists.txt:12-22, 162-163`) from `-DORBISLINK_REPOSITORY="${GITHUB_REPOSITORY}"` in the CI (`release.yml:281`, `scripts/build-*.sh`). Local build: empty → `check()` returns "The update repository is not set" without network (`update_checker.cpp:193-198`). Concrete owner/name: **not in the code** (they come from the CI).
- Headers: `Accept: application/vnd.github+json`, `X-GitHub-Api-Version: 2022-11-28` (`update_checker.cpp:204-205`), `User-Agent: OrbisLink` (`http_client.cpp:177`).
- Authentication: **none** (public repository assumed, `update_checker.h:50-54`).
- Timeout: 15 000 ms total and for connection (`update_checker.h:72`; `http_client.cpp:174-175`). Follows up to 5 redirects (`http_client.cpp:178-179`, useful for a renamed repository). TLS with peer and host verification (`http_client.cpp:182-183`). `fetch()` does not force `CURLOPT_PROXY=""` (unlike `perform()`, `http_client.cpp:48`), so libcurl's default proxy behaviour applies.
- Rate limiting: 403 or 429 → message "GitHub asked to wait (rate limit)" (`update_checker.cpp:223-228`). It does not read `X-RateLimit-*` or `Retry-After`.
- ETag/cache: **not found** (neither `If-None-Match`, nor a local cache).
- Other errors: transport → "Could not reach GitHub: …" (208-213); 404 → "private or wrong name" (214-222); other non-2xx → "GitHub responded with an error: N" (229-234); empty list → "No releases have been published yet." with `ok=true` (237-242).

### 2.3 Parsing and release selection

- `parseReleases` (`update_checker.cpp:78-141`): accepts a list or a single object (83-91); ignores `draft == true` (97-99) and entries without `tag_name` (101-103); reads `name`, `body`, `html_url`, `prerelease` (104-107).
- **Asset**: the last asset whose name ends (case-insensitive) in `assetSuffix` (`-setup.exe` on Windows) is chosen (125-130); it keeps `browser_download_url` and `size`. `*.sha256` assets go into a map (120-124) and only `<assetName>.sha256` is associated (131-136). The hash in the notes is extracted by `sha256FromNotes` (137; 21-48).
- Releases without a platform asset are **not discarded** (test `tests/test_update.cpp:265-273`): on Linux only the page is offered.
- **Channel** (`pick`, 143-170): `Stable` ignores releases with `prerelease == true` (GitHub's flag, not the semver suffix) (151-153); `Testing` considers all. It chooses the highest valid version (`parseVersion(tag)`), and only offers it if it is strictly greater than the installed one; an invalid local version counts as the oldest (164-168).
- **SemVer** (`version.cpp`): removes `v`/`V` (84-85), ignores `+build` (89-91), splits the pre-release after the first `-` (93-96); `major.minor.patch` with missing components = 0; pre-release compared by identifiers (numeric by value, numeric < alphanumeric, alphanumerics with `toLower`) (29-64); no pre-release > with pre-release (31-37). Hence `1.0.1-dev.5 < 1.0.1 < 1.0.2-dev.1`.
- Installed version = `QCoreApplication::applicationVersion()` (`app_controller.cpp:1390`), set from `ORBISLINK_VERSION_STRING` without the `v` (`main.cpp:80-83`; `CMakeLists.txt:9-10, 248-249`).
- **Nothing new** on Stable but there is a more recent test build → a message that says so (`describeNothingNew`, 172-188).

### 2.4 Download

- Only on the "Install now" click (`UpdateDialog.qml:71-78` → `installUpdate`). No asset → opens the release page in the browser (`app_controller.cpp:3818-3824`).
- Destination: `QDir::tempPath()/<assetName>` (or `orbislink-update.exe`) (`app_controller.cpp:3828-3829`). Writes directly to the final name (no `.part`), mode `"wb"` (`http_client.cpp:233`).
- Transport: `HttpClient(20000)` → 20 s connection, no total timeout, aborts if < 1 B/s for 60 s (`http_client.cpp:257-261`); `Accept: application/octet-stream` (249); `User-Agent: OrbisLink` (263); up to 10 redirects, necessary because the assets live on another domain (264-265); TLS verified (266-267).
- Resume: **no** (uses the overload without `DownloadOptions`, `resume=false`; `app_controller.cpp:3860`; `http_client.h:60-69`). On error the file is deleted (`http_client.cpp:297-310`).
- Progress: callback → `updateProgress_` → `updateChanged` (`app_controller.cpp:3862-3872`). Cancellation: **no** (the callback always returns `true`, 3871).

### 2.5 Validation

1. Expected hash = the release notes' hash, if there is one (`app_controller.cpp:3843`).
2. Otherwise, if there is a `<asset>.sha256`, it is downloaded **before** the binary; accepts the first word if it has 64 characters (`app_controller.cpp:3844-3858`). Failure of that request is silently ignored.
3. After the download, `sha256File(destination)` is compared; mismatch → deletes the file, state `error`, "I will not install it." (`app_controller.cpp:3877-3886`).
4. **No expected hash → installs anyway**, only with `logWarning` "only HTTPS vouched for the file" (`app_controller.cpp:3897-3903`).
- Size: `assetSize` is read (`update_checker.cpp:129`) and stored (`app_controller.cpp:3771`) but **never compared**.
- Signature (Authenticode, GPG, minisign…): **not found**, neither in the app nor in the scripts/workflows.

### 2.6 Installation, rollback, errors

- `QProcess::startDetached(destination)` without arguments (interactive NSIS installer); the app exits 500 ms later (`app_controller.cpp:3908-3919`).
- The installer asks for elevation (`RequestExecutionLevel admin`, `packaging/windows/orbislink.nsi:40`) and refuses to continue while `gui\orbislink-gui.exe` is locked (`orbislink.nsi:102-117, 121`).
- Failure to launch → state `error` "I could not open the installer at …" (`app_controller.cpp:3912-3917`).
- Rollback: **not found** (neither in the app nor in the NSIS). The downloaded file is not cleaned up afterwards.

### 2.7 State and UI

- States (string): `idle`, `checking`, `available`, `downloading`, `ready`, `up-to-date`, `error` (`app_controller.h:125-126, 707`).
- `available` emits `updateAvailable(version)` **even on the silent check** (`app_controller.cpp:3773-3774`), which opens the dialog (`Main.qml:587`). The comment in `app_controller.h:539-540` ("when the check was not silent") does not match the code.
- "Later" (`dismissUpdate`) only sets `available` again; it persists nothing (`app_controller.cpp:3785-3789`).
- Notes shown as plain text (markdown not rendered) (`UpdateDialog.qml:142-171`).

### 2.8 Persisted preferences (`settings.json`, `settings_store.cpp:626`)

| JSON key | Field | Default | Refs |
|---|---|---|---|
| `check_for_updates` | `checkForUpdates` | `true` | h:195; cpp:177, 378 |
| `update_repository` | `updateRepository` | `ORBISLINK_REPOSITORY_STRING` | h:200; cpp:221, 447-451 |
| `update_repository_default` | (value compiled in at save time) | — | cpp:222, 448-449; rule in 559-569 (if the user never changed it, it follows the new build's repository) |
| `update_channel` | `updateChannel` | `"stable"` | h:203; cpp:223, 453, 477-481 |
| `stable_channel_defaulted` | 1.4.0 migration marker | — | cpp:224, 482-483 |

"Skip this version", date of the last check, ETag: **not found**.

### 2.9 Tests (`tests/test_update.cpp`, registered in `tests/CMakeLists.txt:15`)

Covered: SHA-256 vectors (13-30), file hash and missing file → empty (32-47), version parsing (49-71), semver order incl. `dev.9 < dev.10` (73-88), unreadable version never wins (90-96), GitHub response parsing and draft exclusion (143-164), hash belongs to the right file (166-202), Stable ignores prereleases (204-219), does not offer the installed one nor downgrade (221-236), test-build notice on Stable (238-254), unreadable response (256-263), release without asset (265-273), badly set repository (275-284), channel names (286-292). `resolveUpdateRepository`: `tests/test_settings.cpp:181-190`.
**Not covered**: `check()` against real/simulated HTTP, `installUpdate` (including the fail-open path without a hash), notes vs `.sha256` conflict, size.

---

## 3. Current release contract (desktop)

### 3.1 Workflows

`.github/workflows/release.yml`:
- Triggers (`release.yml:19-35`): `push` to branch `beta` and tags `v*` (ignoring `docs/**` and `**.md`); `workflow_dispatch` with input `version` (empty = test build).
- Concurrency: `release-${{ github.ref }}`, cancels only branch pushes (40-42).
- Permissions: `contents: write` at workflow level (49-50), inherited by all jobs except `appimage` (`contents: read`, 544-545); `release` redeclares `contents: write` (586-587).
- Secrets referenced: only `github.token` (as `GH_TOKEN`, 656, 683, 772). No `secrets.*`.
- Third-party actions (pinned by tag, not by SHA): `actions/checkout@v4`, `actions/cache@v4`, `actions/upload-artifact@v4`, `actions/download-artifact@v4`, `jurplel/install-qt-action@v4` (126), `ilammy/msvc-dev-cmd@v1` (209), `softprops/action-gh-release@v2` (620, 707). FFmpeg downloaded from `BtbN/FFmpeg-Builds/releases/download/latest/…` without a checksum (174-184). (Positive contrast: `scripts/build-appimage.sh:75-88` pins linuxdeploy by tag + SHA-256.)

Jobs:
| Job | Lines | Output |
|---|---|---|
| `version` | 64-109 | `version` (`vX.Y.Z` or `vX.Y.Z-dev.N`), `testing` |
| `windows-gui` | 111-454 | artifact `orbislink-gui-windows-x64` (MSVC GUI with `-DORBISLINK_VERSION_NAME` and `-DORBISLINK_REPOSITORY`, 280-281) + `.pdb` (449-454) |
| `windows` | 456-507 | `scripts/build-windows.sh` → `dist/OrbisLink-<ver>-setup.exe` (artifact `orbislink-windows-x64`) |
| `linux` | 509-533 | `scripts/build-linux.sh` → `orbislink-<ver>-linux-x86_64.tar.gz` |
| `appimage` | 535-578 | `OrbisLink-<ver>-x86_64.AppImage` (`continue-on-error`) |
| `release` | 580-784 | `.sha256` per file (609-617); publishes; prunes; appends SHA-256 to the notes (770-784) |

`.github/workflows/ci.yml`: runs on all pushes/PRs/dispatch and on the 1st of each month (3-14); does not publish releases; the Windows CI build uses `ORBISLINK_VERSION_NAME="0.0.0-ci-${GITHUB_SHA}"` (296) and does not pass `ORBISLINK_REPOSITORY` → updater "not configured" in those builds. No `permissions` block (the repository default applies).

### 3.2 Version rules

- Source: `project(OrbisLink VERSION X.Y.Z)` in `CMakeLists.txt:3`, read by `sed` in `release.yml:78`.
- **Stable** (tag push or dispatch with a version): the tag without `v` must equal the CMake version, otherwise it fails (`release.yml:97-105`). Final tag `vX.Y.Z`. Semver pre-releases on stable tags (e.g. `-rc.1`) fail this check.
- **Test** (push to `beta` or dispatch without a version): `vX.Y.Z-dev.$GITHUB_RUN_NUMBER`; if `vX.Y.Z` already exists as a remote tag, it bumps the patch and emits a warning (`release.yml:87-96`).
- `ORBISLINK_VERSION_NAME` receives the version **with** `v` (`release.yml:116, 280`); the scripts remove it (`build-windows.sh:25`, `build-linux.sh:11`, `build-appimage.sh:19`) and the GUI does too (`main.cpp:80-83`).
- Branches: `main` official, stable ones published "by hand" from it; `beta` publishes one dev per push (`release.yml:21-24`; `README.md:342-353`). **There is no check** that a stable dispatch runs on `main` (`target_commitish: ${{ github.sha }}` of the chosen ref, 713).

### 3.3 Asset names and checksums

| Asset | Origin |
|---|---|
| `OrbisLink-<X.Y.Z[-dev.N]>-setup.exe` | `scripts/build-windows.sh:143` (NSIS) — the only one the updater installs |
| `orbislink-<ver>-linux-x86_64.tar.gz` | `scripts/build-linux.sh:40-42` |
| `OrbisLink-<ver>-x86_64.AppImage` | `scripts/build-appimage.sh:128` |
| `<each file above>.sha256` | `release.yml:609-617` (`sha256sum` format: `<hash>  <name>`) |

Hashes are also attached to the notes, one per line: `` `<hash>`  <name> `` under `### SHA-256` (`release.yml:770-784`). There is no portable zip (`build-windows.sh:17-20`). No code signing.

### 3.4 Publishing and notes

- Test: `softprops/action-gh-release@v2`, `prerelease: true`, `make_latest: false`, name `OrbisLink <ver> (testing)`, fixed body with the commit (`release.yml:618-642`). Pruning: keeps the 5 most recent devs whose commit is an ancestor of the current one, deletes the rest with `--cleanup-tag` (647-675).
- Stable: deletes devs with base ≤ stable (680-700); **if the tag already exists, deletes the release and the tag and publishes again** (701-704); publishes with `generate_release_notes: true` + fixed body (705-766).
- In both cases, the release is created already published (not draft), the files are uploaded afterwards, and the notes with SHA-256 are edited in a following step (770-784).

---

## 4. Security / robustness gaps (desktop)

| # | Severity | Gap | Evidence |
|---|---|---|---|
| S1 | **Critical** | **Fail-open verification**: without a published hash, or if the `.sha256` request fails (network, 404, unexpected body), the installer is run with elevation with only a warning in the log. The UI promises the opposite (`shield-check` icon and comment "only opens after the SHA-256 matches"; README "SHA-256 checked before the installer runs"). | `app_controller.cpp:3843-3858, 3877, 3897-3903, 3912`; `UpdateDialog.qml:4-5, 208-229`; `README.md:357-358` |
| S2 | **Critical** | **No authenticity beyond TLS + GitHub account**: the hash lives in the same release as the binary (same trust domain, editable by whoever has `contents: write`); no Authenticode, no pinned publisher key. Whoever manages to publish a release with a higher version (CI token, compromised third-party action, account) makes all clients run an installer as administrator. | `update_checker.cpp:109-137`; `release.yml:49-50, 609-617`; absence of signing in `scripts/` and workflows |
| S3 | Major | **Publishing race**: the release becomes visible before the `.sha256` is uploaded and before the hash enters the notes; a client that checks in that window falls into S1. The assets' `state` field is also not checked. | `release.yml:618-633, 705-719, 770-784`; `update_checker.cpp:113-130` |
| S4 | Major | **TOCTOU / elevation**: the installer is written to `%TEMP%` (user-writable), verified, and only then run elevated; a process of the same user can replace it between the verification and the UAC. | `app_controller.cpp:3828-3829, 3879, 3912` |
| S5 | Major | **User-configurable repository** without publisher pinning: social engineering or tampering with `settings.json` points the updater to another repository, whose installer runs elevated. | `SettingsDialog.qml:1490-1499`; `app_controller.cpp:4090-4097`; `settings_store.cpp:221, 447-451` |
| S6 | Major | **CI supply chain**: workflow-level `contents: write` for build jobs that run third-party code; actions pinned by tag, not by SHA; FFmpeg `latest` without checksum; `checkout` with persisted credentials by default in the build jobs. | `release.yml:49-50, 121-124, 126, 174-184, 209, 463, 516, 620, 707` |
| S7 | Minor | Mutable releases: a republished stable deletes and recreates the same tag; the same version number may correspond to different binaries. | `release.yml:701-704` |
| S8 | Minor | Asset size never validated. | `update_checker.cpp:129`; `app_controller.cpp:3771` |
| S9 | Minor | Channel decided only by GitHub's `prerelease` flag: a `-dev.N` tag mistakenly marked as non-prerelease reaches Stable. Invalid local version → any release is offered (possible downgrade on badly versioned builds). | `update_checker.cpp:151-153, 164-168` |
| S10 | Minor | No ETag/cache, no reading of `X-RateLimit-Reset`/`Retry-After`, no minimum interval between checks. | `update_checker.cpp:200-206, 223-228` |
| S11 | Minor | Redirects without protocol restriction (libcurl's default behaviour allows schemes other than HTTPS). | `http_client.cpp:178-179, 264-265` (no `CURLOPT_REDIR_PROTOCOLS*` in `src/`) |
| S12 | Minor | Download not cancellable, no resume, no `.part`, file not cleaned up after installing; no rollback. | `app_controller.cpp:3860-3872`; `http_client.cpp:233` |
| S13 | Minor | Dialog also opens on the silent check (outdated signal comment) and without checking whether a Remote Play session is active; "Later" does not persist. | `app_controller.cpp:3773-3774, 3785-3789`; `app_controller.h:539-540`; `Main.qml:587` |
| S14 | Minor | Several assets with the same suffix → the last one wins; alphanumeric pre-release comparison with `toLower` (SemVer requires case-sensitive ASCII). | `update_checker.cpp:125-130`; `version.cpp:56-59` |
| S15 | Minor | Stable dispatch not restricted to `main`; a dev of a base lower than the latest stable (e.g. `beta` with CMake 1.2.x after publishing 1.3.0) never reaches anyone (the rule only bumps the patch if the exact tag exists). | `release.yml:87-96, 713` |

No Blocker for the desktop as it stands (it works), but S1+S2 would be Blockers if copied to the TV.

---

## 5. Proposed contract for OrbisLink TV (Android)

### 5.1 What stays the same

- Two channels, same internal value names: `stable` and `beta`. When reading preferences also accept `testing`/`testes` → beta and `estavel` → stable (parity with `update_checker.cpp:57-64`). UI label: "Stable" / "Beta (test builds)".
- Tags: `vX.Y.Z` (stable, normal release, `make_latest: true`) and `vX.Y.Z-dev.N` (beta, `prerelease: true`, `make_latest: false`), N = `GITHUB_RUN_NUMBER` of the TV's release workflow.
- SemVer with the same order (`version.cpp`), including `-dev.N < X.Y.Z`. Stable never receives dev; beta receives dev and stable; a version ≤ the installed one is never offered.
- Branches `main` (stable ones by dispatch with a version) and `beta` (one dev per push); pruning of devs keeping the 5 most recent; rule "if `vX.Y.Z` already exists, the dev bumps the patch".
- Tag ↔ version equality check in the build file (analogous to `release.yml:97-105`), with `versionName` read from a single place (proposal: `gradle.properties` → `VERSION_NAME=X.Y.Z`).
- Repository injected by the CI (`${{ github.repository }}` → `BuildConfig.UPDATE_REPOSITORY`); empty in local builds → state `NotConfigured` without network (parity with `CMakeLists.txt:12-22`, `update_checker.cpp:193-198`).
- Message "there is no newer stable, but there is beta X" (parity with `describeNothingNew`).
- `.sha256` per file in `sha256sum` format.

### 5.2 What changes

| Topic | Desktop | TV (proposal) |
|---|---|---|
| Artifact | `OrbisLink-<ver>-setup.exe` | `OrbisLinkTV-<versionName>.apk` (universal) + `OrbisLinkTV-<versionName>.apk.sha256` + `update-manifest.json` |
| Missing hash | installs anyway | **fail-closed**: no hash → `Available(installable=false)` |
| Authenticity | none beyond TLS | `packageName` and signing certificate of the downloaded APK equal to those of the installed app (PackageManager), before opening the PackageInstaller session; Android itself refuses updates from another signer |
| Ordering | semver | semver **and** monotonic `versionCode` (source of truth for Android, which refuses downgrades) |
| Installation | `startDetached` + exit | `PackageInstaller.Session` + system confirmation; atomic (failure leaves the old version intact) |
| Download location | `%TEMP%` | `context.cacheDir/updates/` (app-private) → mitigates S4 |
| Repository editable in the UI | yes | **no** (fixed in `BuildConfig`; typing on a TV is painful and it removes S5) — to be confirmed |
| Fallback without asset | open page in the browser | on TV there is usually no browser: show a message (optionally a QR code for the page) |
| Publishing | release published before the files | **draft → upload everything → verify → publish** (closes S3) |
| CI permissions | global `contents: write` | global `contents: read`; `contents: write` only in the publishing job; actions pinned by SHA; `persist-credentials: false` |

### 5.3 Monotonic `versionCode` derived from the version

```
versionCode = MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + S
S = 9999           for stable X.Y.Z
S = N              for X.Y.Z-dev.N, with 0 ≤ N ≤ 9998
Limits: MAJOR ≤ 20, MINOR ≤ 99, PATCH ≤ 99  → maximum 2 099 999 999 < 2 100 000 000 (Android/Play limit)
```

Examples: `0.1.0-dev.7` → 1 000 007; `0.1.0` → 1 009 999; `0.1.1-dev.8` → 1 010 008; `1.4.3` → 104 039 999.
Properties: within the same base it grows with N; any dev < the stable of the same base (N ≤ 9998 < 9999); stable `X.Y.Z` < any dev of `X.Y.(Z+1)` (difference ≥ 1); PATCH/MINOR carry without overlap. It matches the semver order for the supported subset.
CI rules: fail if the version has a pre-release other than `dev.N`, if any limit is exceeded (including `GITHUB_RUN_NUMBER > 9998`), or if the APK's `aapt2 dump badging` does not show the expected `versionCode`/`versionName`. The same function exists in Gradle and in a unit test that verifies monotonicity on a sample.
Known risk: `GITHUB_RUN_NUMBER` does not reset; if one day it passes 9998, swap N for a per-base counter (future decision, not now).

### 5.4 Asset names and JSON manifest (optional but recommended)

Per release:
- `OrbisLinkTV-<versionName>.apk` (e.g.: `OrbisLinkTV-0.2.0-dev.41.apk`)
- `OrbisLinkTV-<versionName>.apk.sha256`
- `update-manifest.json` (fixed name, so that `https://github.com/<owner>/<repo>/releases/latest/download/update-manifest.json` serves the stable channel without spending API rate limit)

```json
{
  "schemaVersion": 1,
  "packageName": "<applicationId>",
  "versionName": "0.2.0-dev.41",
  "versionCode": 2000041,
  "channel": "beta",
  "minSdk": 23,
  "apk": {
    "name": "OrbisLinkTV-0.2.0-dev.41.apk",
    "size": 12345678,
    "sha256": "<64 lowercase hex>"
  },
  "signingCertSha256": ["<64 hex>"],
  "commit": "<git sha>",
  "publishedAt": "2026-12-06T12:00:00Z"
}
```

Client rules: the download URL comes from the `browser_download_url` of the API asset whose `name == apk.name` (the manifest carries no URLs); `signingCertSha256` is informational (the client pins itself to the **installed** certificate, never to the manifest's); hash priority: manifest → `.sha256` → (never the notes, so as not to depend on editable text); `minSdk` > `Build.VERSION.SDK_INT` → `IncompatibleSdk`. Real `minSdk`: to be decided with the build agent (the value above is illustrative).

### 5.5 Checks before installing (in order)

1. Download to `cacheDir/updates/<name>.part`, SHA-256 computed while streaming; size == `apk.size`/`asset.size`; hash == expected; rename to `.apk`. Any failure → delete.
2. `PackageManager.getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)` (API 28+; `GET_SIGNATURES` below 28):
   - `packageName == context.packageName`;
   - `longVersionCode == manifest.versionCode` and `> PackageInfo.longVersionCode` installed;
   - `applicationInfo.minSdkVersion ≤ SDK_INT` (API 24+);
   - SHA-256 set of the archive's current signer certificates == set of the installed package (`getPackageInfo(packageName, GET_SIGNING_CERTIFICATES).signingInfo`); if the archive has rotation history (v3), accept only if the history contains the installed signer.
   - Note: extracting signatures from non-installed archives varies between Android versions/manufacturers; validate on target devices and, if necessary, use `com.android.tools.build:apksig` (dependency decision).
3. In the PackageInstaller session, compute the SHA-256 again over the bytes actually written in `session.openWrite(...)` and abort (`session.abandon()`) if it diverges — closes the TOCTOU.

### 5.6 Permission and "unknown sources" flow on Android TV

- `AndroidManifest.xml`: `INTERNET`, `REQUEST_INSTALL_PACKAGES`. No external storage.
- API 26+: if `packageManager.canRequestPackageInstalls() == false`, return `NeedsUnknownSourcesPermission` with `Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))`; on several Android TV builds this activity may not exist (`ActivityNotFoundException`) → instructions screen navigable by D-pad (the exact path in Settings varies by manufacturer; to be confirmed on the target devices).
- API < 26: depends on the global "Unknown sources" setting.
- If the app is ever distributed on the Play Store, `REQUEST_INSTALL_PACKAGES` is subject to restricted policy → the updater must exist only in a "github" flavor (decision).
- Stable and Beta **must be signed with the same release key** and the same `applicationId`; otherwise the channel change fails (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Debug builds (another key) must disable the updater or show a clear `SignerMismatch`.

### 5.7 FileProvider vs PackageInstaller.Session

| | `FileProvider` + `ACTION_VIEW`/`ACTION_INSTALL_PACKAGE` | `PackageInstaller.Session` (recommended) |
|---|---|---|
| State/errors | no result callback | `STATUS_PENDING_USER_ACTION`, `STATUS_SUCCESS`, `STATUS_FAILURE_*` via `IntentSender` |
| Installed bytes | the installer re-reads the file through the URI | the app writes the bytes it verified (TOCTOU closed) |
| Future | `ACTION_INSTALL_PACKAGE` deprecated since API 29 | supported API; API 31+ `setRequireUserAction(USER_ACTION_NOT_REQUIRED)` only has an effect when the app is the registered installer (generally it is not, after sideloading) — count on user confirmation |
| Requirements | `REQUEST_INSTALL_PACKAGES` + unknown sources | same; `PendingIntent` with `FLAG_MUTABLE` (API 31+) for the system to fill in the extras |

Proposal: `PackageInstaller.Session` as the only path; `FileProvider` only as a fallback if the session systematically fails on a target device (decision after testing). After success the process is terminated by the system; `ACTION_MY_PACKAGE_REPLACED` can show "updated to X".

### 5.8 Verification, network and behaviour

- Endpoint: `GET https://api.github.com/repos/{owner}/{repo}/releases?per_page=20`, same headers as the desktop + `User-Agent: OrbisLinkTV/<versionName>` + `If-None-Match` (ETag stored per channel). 304 → reuse the last cached list. Respect `X-RateLimit-Remaining`/`X-RateLimit-Reset`/`Retry-After` → `RateLimited(resetAt)`. No authentication.
- When: at startup (after the first screen, with the same courtesy delay) if `autoCheck`, with a minimum interval between automatic checks (proposal 6 h; `force=true` ignores it); manual in Settings. Periodic in the background: no (parity) — to be confirmed.
- Never show the dialog or download during an active Remote Play session; defer to the end of the session.
- The Stable channel filters by `prerelease == false` **and** no semver pre-release (fixes S9).
- Cancellable download (coroutine cancellation), timeouts: connection 15-20 s, read 60 s (parity with `LOW_SPEED_TIME`), optional resume via `Range`.

### 5.9 Releases repository and TV workflow

- **Recommendation (to be confirmed)**: releases in the `OrbisLinkTV` repository itself (the local `origin` of `/home/user/OrbisLinkTV` points to `github.com/NosferatuZodd7/OrbisLinkTV`), separate from `OrbisLink`. Concrete reason: the desktop updater considers **any** release of its repository, even without a platform asset (`update_checker.cpp:78-141`; `tests/test_update.cpp:265-273`), so TV releases with `vX.Y.Z` tags in the desktop repository would be offered to desktop users; besides, the version lines are independent.
- Outline of the TV's `release.yml` (to be implemented in another sprint): `version` (decides `vX.Y.Z[-dev.N]`, validates tag ↔ `VERSION_NAME`, computes `versionCode`) → `build` (`contents: read`; signs with a keystore in a protected environment) → `publish` (`contents: write`; creates a **draft** release, uploads APK + `.sha256` + manifest, confirms with `apksigner verify --print-certs` that the certificate is the expected one (repository variable with the certificate's SHA-256), then publishes) → pruning of devs (5).
- Proposed secrets (they do not exist yet; names only): `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Variable (non-secret): `RELEASE_CERT_SHA256`.

---

## 6. Sketch of Kotlin interfaces (types and states; no implementation)

```kotlin
// ---- Channel and version --------------------------------------------------

enum class UpdateChannel(val key: String) {
    STABLE("stable"),
    BETA("beta");

    companion object {
        /** "beta"/"testing"/"testes" → BETA; "stable"/"estavel" → STABLE; anything else → fallback. */
        fun fromKey(key: String?, fallback: UpdateChannel = STABLE): UpdateChannel = TODO()
    }
}

/** X.Y.Z or X.Y.Z-dev.N; accepts a leading "v", ignores "+meta". Order = semver = versionCode. */
data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val devBuild: Int?,            // null = stable
) : Comparable<AppVersion> {
    val versionName: String get() = TODO()
    /** MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + (devBuild ?: 9999) — see §5.3. */
    val versionCode: Long get() = TODO()
    override fun compareTo(other: AppVersion): Int = TODO()

    companion object {
        fun parse(text: String): AppVersion? = TODO()
    }
}

// ---- Release and asset ----------------------------------------------------

data class ApkAsset(
    val name: String,              // OrbisLinkTV-<versionName>.apk
    val downloadUrl: String,       // browser_download_url from the API
    val sizeBytes: Long,
    val sha256: String?,           // from the manifest
    val sha256Url: String?,        // "<name>.sha256"
)

data class UpdateInfo(
    val tag: String,               // "v0.2.0-dev.41"
    val version: AppVersion,
    val versionCode: Long,         // from the manifest; must match version.versionCode
    val channel: UpdateChannel,    // channel through which it was chosen
    val prerelease: Boolean,
    val title: String,
    val notes: String,             // markdown, shown as text
    val releasePageUrl: String,
    val publishedAt: java.time.Instant?,
    val minSdk: Int?,
    val apk: ApkAsset?,            // null → not installable (informational only)
) {
    val installable: Boolean get() = apk != null && (apk.sha256 != null || apk.sha256Url != null)
}

// ---- Verification ---------------------------------------------------------

enum class VerificationCheck { SIZE, SHA256, PACKAGE_NAME, SIGNING_CERT, VERSION_CODE_NEWER, MIN_SDK }

/** Result of downloadUpdate (SIZE+SHA256) and of verifyUpdate (the rest). */
data class VerifiedApk(
    val update: UpdateInfo,
    val file: java.io.File,        // cacheDir/updates/…  (private)
    val sizeBytes: Long,
    val sha256: String,
    val packageName: String? = null,
    val versionCode: Long? = null,
    val signerCertSha256: Set<String> = emptySet(),
    val passed: Set<VerificationCheck>,
) {
    val readyToInstall: Boolean get() = passed.containsAll(VerificationCheck.entries)
}

// ---- Errors and states ----------------------------------------------------

sealed interface UpdateError {
    data object NotConfigured : UpdateError                       // BuildConfig.UPDATE_REPOSITORY empty
    data class Offline(val cause: Throwable?) : UpdateError
    data class RepositoryUnavailable(val httpStatus: Int) : UpdateError   // 404
    data class RateLimited(val resetAt: java.time.Instant?) : UpdateError // 403/429
    data class HttpError(val httpStatus: Int) : UpdateError
    data object MalformedResponse : UpdateError
    data object NoApkAsset : UpdateError
    data object ChecksumUnavailable : UpdateError                  // fail-closed
    data class ChecksumMismatch(val expected: String, val actual: String) : UpdateError
    data class SizeMismatch(val expected: Long, val actual: Long) : UpdateError
    data class PackageMismatch(val expected: String, val actual: String?) : UpdateError
    data object SignerMismatch : UpdateError
    data class NotNewer(val installedVersionCode: Long, val offeredVersionCode: Long) : UpdateError
    data class IncompatibleSdk(val required: Int, val device: Int) : UpdateError
    data class Storage(val cause: Throwable?) : UpdateError
    data object Cancelled : UpdateError
}

class UpdateException(val error: UpdateError) : Exception()       // carried in Result.failure

/** Equivalence with the desktop: idle, checking, up-to-date, available, downloading, ready, error. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val channel: UpdateChannel, val newerOnOtherChannel: UpdateInfo?) : UpdateState
    data class Available(val update: UpdateInfo) : UpdateState
    data class Downloading(val update: UpdateInfo, val bytes: Long, val totalBytes: Long) : UpdateState
    data class Verifying(val update: UpdateInfo) : UpdateState
    data class ReadyToInstall(val apk: VerifiedApk) : UpdateState
    data class AwaitingUserAction(val apk: VerifiedApk, val reason: UserActionReason) : UpdateState
    data class Installing(val apk: VerifiedApk) : UpdateState
    data class Failed(val error: UpdateError, val update: UpdateInfo?) : UpdateState
}

enum class UserActionReason { ENABLE_UNKNOWN_SOURCES, CONFIRM_INSTALL }

// ---- Preferences ----------------------------------------------------------

data class UpdatePreferences(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoCheck: Boolean = true,
    val lastCheckEpochMs: Long = 0,
    val etagByChannel: Map<UpdateChannel, String> = emptyMap(),
    val skippedVersionCode: Long? = null,   // only if the user approves "skip this version"
)

// ---- Requested contracts --------------------------------------------------

interface UpdateRepository {
    fun observeUpdateState(): kotlinx.coroutines.flow.Flow<UpdateState>
    /** success(null) = nothing new; failure(UpdateException). force ignores the minimum interval and ETag. */
    suspend fun checkForUpdates(channel: UpdateChannel, force: Boolean = false): Result<UpdateInfo?>
    /** Downloads, validates SIZE and SHA256; fail-closed without a hash. */
    suspend fun downloadUpdate(update: UpdateInfo): Result<VerifiedApk>
    /** PACKAGE_NAME, SIGNING_CERT, VERSION_CODE_NEWER, MIN_SDK against the installed app. */
    suspend fun verifyUpdate(file: VerifiedApk): Result<VerifiedApk>
}

sealed interface InstallRequestResult {
    data class Committed(val sessionId: Int) : InstallRequestResult
    data class PendingUserAction(val confirmIntent: android.content.Intent) : InstallRequestResult
    data class NeedsUnknownSourcesPermission(val settingsIntent: android.content.Intent?) : InstallRequestResult
    data class Rejected(val error: UpdateError) : InstallRequestResult   // e.g.: !apk.readyToInstall
    data class Failed(val status: Int, val message: String?) : InstallRequestResult // STATUS_FAILURE_*
}

interface ApkInstaller {
    /** Rejects (Rejected) if !apk.readyToInstall; computes the SHA-256 again when writing to the session. */
    suspend fun requestInstall(apk: VerifiedApk): InstallRequestResult
}
```

---

Status: done

## Decisions for the user

1. **TV releases repository**: confirm releases in the `OrbisLinkTV` repository itself (recommended; prevents the desktop updater from offering TV releases).
2. **`versionCode` formula** (§5.3) and limits (MAJOR ≤ 20, PATCH/MINOR ≤ 99, N ≤ 9998): approve or adjust. Initial TV version (e.g. `0.1.0`) independent of the desktop?
3. **Beta channel name**: key `beta` with label "Beta", and keep the `-dev.N` suffix (parity) or change to `-beta.N`?
4. **Universal APK vs per-ABI split** (armeabi-v7a/arm64-v8a, because of chiaki's native libs): start with universal?
5. **Repository editable in the TV UI**: proposal is no (fixed in `BuildConfig`).
6. **Fail-closed without a hash** on the TV (proposed) — deliberate divergence from the desktop.
7. **`update-manifest.json` manifest**: adopt now (recommended) or stay with only `.sha256`? Signing the manifest (e.g. Ed25519, like the homebrew.page catalog in `store_catalog.h:75`) remains as an optional extra defence.
8. **Play Store distribution** in the future? If so, the updater goes in a separate flavor.
9. **Periodic check** in the background (WorkManager) or only at startup + manual (parity)? Proposed minimum interval: 6 h.
10. **"Skip this version"**: does not exist on the desktop; add it on the TV?
11. **`apksig` dependency** if `getPackageArchiveInfo` does not return reliable signatures on the target devices.
12. **Hardening the desktop** (S1-S6) is out of scope for this sprint; open a task in the OrbisLink repository?
