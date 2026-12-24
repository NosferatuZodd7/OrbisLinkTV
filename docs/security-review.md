# Initial security review — OrbisLink TV (Sprint 0)

> Status: **complete for Sprint 0**, with limitations (section 9). Code reading only; no network, no builds, no dynamic testing.
> Agent E (Security / Licensing). Date: 2026-12-06.
> OrbisLink TV does not have code yet. The findings describe **inherited** risks if the reference code is ported as is, and **requirements** for the first release.
> This review does **not** guarantee the absence of vulnerabilities. It reduces known risks; it does not eliminate them.

References read:
- `chiaki-ng/` = `third-party/chiaki-ng` of the OrbisLink repository (commit `a9a2805`).
- `OrbisLink/` = the OrbisLink repository root (commit `919685e`).
- chiaki-ng Kotlin: `chiaki-ng/android/app/src/main/java/com/metallic/chiaki/` (abbreviated `…/chiaki/`).

---

## 1. Severity scale

| Severity | Meaning in this project |
|---|---|
| **Blocker** | Prevents the first release: the code cannot be distributed, or there is a remote compromise without user interaction |
| **Critical** | Credential leak or unauthorised code execution in a normal usage flow |
| **Major** | Leak or compromise that requires an additional condition (access to the device, the Google account, the CI or the build chain) |
| **Minor** | Defence in depth, hygiene, or a risk that only materialises if an optional feature is enabled |
| **Nit** | Small improvement, or a good pattern to preserve |

There are no security **Blocker** findings: there is no code. The *licensing* blocker (private repository / corresponding source) is in `docs/licenses.md` §1.5 and §4.1.

## 2. Assets and threat model (summary)

**Assets:**

| Asset | What it is | Where it appears in the reference code |
|---|---|---|
| `rp_regist_key` | 16 bytes, authenticates the device to the console | `chiaki-ng/lib/include/chiaki/regist.h:58`; `CHIAKI_SESSION_AUTH_SIZE 0x10` in `chiaki-ng/lib/include/chiaki/session.h:73` |
| `rp_key` | 16 bytes; passed as `morning` to the session | `chiaki-ng/lib/include/chiaki/regist.h:60`; `…/chiaki/main/MainActivity.kt:183` passes `rpRegistKey`/`rpKey` to `ConnectInfo(registKey, morning)` in `…/chiaki/lib/Chiaki.kt:67-73` |
| `ap_key` | the console's AP key | `…/chiaki/common/RegisteredHost.kt:17`; comes from `chiaki-ng/lib/src/regist.c:856` |
| PSN Account ID | 8 bytes in base64; personal identifier (PII) | — |
| PIN | registration (8 digits) and login | — |
| APK signing key | — | — |
| Update channel | — | — |

**Attackers considered:**
- A1: malicious app on the same device.
- A2: person with physical access, ADB or a backup of the device.
- A3: attacker on the LAN.
- A4: attacker on the network between the box and GitHub.
- A5: compromise of the GitHub account or the CI.
- A6: compromise of a dependency or of the build's download chain.

**Protocol limitation (informative, not mitigable on the client).** The `RP-Registkey` travels **in plain text** in the HTTP session request (`chiaki-ng/lib/src/session.c:887-895`). The *wakeup* sends a `user-credential` derived from the registration key over UDP (`chiaki-ng/lib/src/discovery.c:83`; derivation in `…/chiaki/discovery/DiscoveryManager.kt:66-75`).
- An A3 attacker who observes the traffic obtains the `rp_regist_key`.
- I did not confirm whether `rp_key` ever travels in plain text.
- The OrbisLink TV threat model **assumes a trusted LAN**. This must be stated to the user and there must never be WAN exposure by default.

---

## 3. Findings

### Summary

| ID | Severity | Topic | Component |
|---|---|---|---|
| SEC-01 | **Critical** | Registration log contains decrypted `RP-RegistKey`/`RP-Key` and is shareable | chiaki-lib + chiaki-ng Android |
| SEC-02 | **Major** | Remote Play credentials in plain text (Room) with `allowBackup="true"` | chiaki-ng Android |
| SEC-03 | **Major** | Credential export/import in plain-text JSON, shared with any app | chiaki-ng Android |
| SEC-04 | **Major** | Verbose session logs with `RP-Registkey`; all native logs go to logcat | chiaki-lib + chiaki-ng Android |
| SEC-05 | **Major** | The reference updater's chain of trust is *fail-open*; the hash is in the same trust domain | OrbisLink updater |
| SEC-06 | **Major** | Signing key management: debug signed with the release key; CI with broad permissions; Beta published automatically | chiaki-ng Gradle + OrbisLink CI |
| SEC-07 | **Major** | OpenSSL 1.1.1w (end of life) statically linked. **Fixed in the app:** 3.5 | chiaki-ng CMake |
| SEC-08 | **Major** | json-c and miniupnpc downloaded in the build without a hash | chiaki-ng CMake |
| SEC-09 | Minor | Gradle without `verification-metadata.xml`; wrapper without checksum | chiaki-ng Gradle |
| SEC-10 | Minor | libcurl on an `8.11.0-DEV` snapshot (becomes Major if PSN/holepunch is enabled) | chiaki-ng submodule |
| SEC-11 | Minor | PIN: the login one is persisted in plain text in OrbisLink; the registration one travels in `Parcelable`/Intent | OrbisLink + chiaki-ng |
| SEC-12 | Minor | Keys passed in Intent extras between Activities | chiaki-ng Android |
| SEC-13 | Minor | OrbisLink desktop patterns not to port: default permissions on the credentials file, installer in `/tmp`, redirects without protocol restriction | OrbisLink |
| SEC-14 | Minor | Too many permissions in chiaki-ng's manifest for TV use | chiaki-ng Android |
| SEC-15 | Nit | No explicit `network_security_config` | chiaki-ng Android |
| SEC-16 | Nit | `Log.i` with discovered hosts and with the imported object | chiaki-ng Android |
| SEC-17 | Nit (positive) | Minimal exported components; FileProvider not exported; restricted Gradle repositories; submodules pinned by commit | chiaki-ng |
| SEC-18 | Nit (positive) | Hexdump filter and redaction in OrbisLink: reuse | OrbisLink |

---

### SEC-01 — Critical — Registration log exposes the keys and is shareable

**Component:** chiaki-lib (`regist.c`) + chiaki-ng Android app (`regist/`).

**Evidence:**
- `chiaki-ng/lib/src/regist.c:806-809`: decrypts the registration response payload and does `chiaki_log_hexdump(..., CHIAKI_LOG_VERBOSE, payload, ...)`.
- The payload contains the headers `PS5-RegistKey`/`PS4-RegistKey`, `RP-Key` and `AP-Key`. Proof: they are parsed right after, at `regist.c:856`, `:861` and `:880`.
- `…/chiaki/regist/RegistExecuteViewModel.kt:34`: the registration log is created with `ChiakiLog.Level.ALL`, which includes VERBOSE. The VERBOSE filter is commented out on the same line.
- `…/chiaki/regist/RegistExecuteActivity.kt:85-91`: the "share log" button sends the full text with `ACTION_SEND` to any app.
- `chiaki-ng/android/app/src/main/cpp/log.c:106-116`: the JNI callback also writes each line to **logcat** (`log_cb_android`, `log.c:39`).

**Scenario:**
1. The registration fails or the user wants help and shares the log, for example in a GitHub issue or in a chat.
2. The log carries `RP-RegistKey` and `RP-Key` in hexadecimal.
3. Anyone with access to the console's LAN can then authenticate as that device: start a Remote Play session, see the screen and control the console.
4. The same content stays in logcat, accessible through ADB, `bugreport` or support tools.

**Recommendation (OrbisLink TV):**
1. Never enable chiaki-lib's VERBOSE or DEBUG in release builds, nor during registration.
2. In our own JNI log callback, **discard all hexdump lines** before any destination (logcat, file, UI) and apply redaction. Port OrbisLink's logic (see SEC-18): `OrbisLink/src/orbislink/stream/chiaki_log_bridge.cpp:81-112` (`isHexdumpLine` + `forward`) and `OrbisLink/src/orbislink/common/log.cpp:156-195` (`redactSensitive`).
3. The registration UI shows states (registering / wrong PIN / success), not the raw log. If there is a "share diagnostics", only after redaction.
4. **Mandatory test:** run a synthetic registration response and a `RP-Registkey: …` line through the filter and verify that no byte of the keys comes out.

### SEC-02 — Major — Plain-text credentials in Room, with backup enabled

**Component:** chiaki-ng Android app (`common/`, manifest).

**Evidence:**
- `…/chiaki/common/RegisteredHost.kt:11-24`: the `registered_host` table has `rp_regist_key` (BLOB, l.21), `rp_key` (BLOB, l.23) and `ap_key` (l.17), unencrypted.
- `…/chiaki/common/AppDatabase.kt:41-46`: `Room.databaseBuilder(..., "chiaki")` without SQLCipher or field encryption.
- `chiaki-ng/android/app/src/main/AndroidManifest.xml:18`: `android:allowBackup="true"`.
- No `dataExtractionRules` or `fullBackupContent` in the app (the search only found these attributes in the Oboe examples).
- The PSN Account ID is **not** persisted by chiaki-ng Android: it only exists in `RegistInfo` (`…/chiaki/lib/Chiaki.kt:466-473`), and I did not find it in `Preferences.kt` or `RegisteredHost`.

**Scenario:**
- A2: the app's backup (cloud Auto Backup, where it exists, or device-to-device transfer) takes the database with the plain-text keys off the box.
- The same happens with a copy of the data directory on a rooted device or a `debuggable` build.

**Recommendation (OrbisLink TV):**
1. `android:allowBackup="false"`, `android:fullBackupContent="false"` (API ≤ 30) and `android:dataExtractionRules` excluding **all** `cloud-backup` and `device-transfer` domains (API 31+).
2. Store the secrets (`rp_regist_key`, `rp_key`, `ap_key`, Account ID, login passcode if one was received from the PC) **encrypted with AES-256-GCM, with a non-exportable Android Keystore key**.
   - One blob per console, or a single blob, in a private file or DataStore.
   - Non-secret metadata (name, MAC/host id, target) can stay in plain text for the listing.
   - Alternative: Tink (`AndroidKeysetManager` with a master key in the Keystore, Apache-2.0).
   - **Do not** adopt `EncryptedSharedPreferences` (`androidx.security:security-crypto`): Google marked it as *deprecated*. Confirm the current status before any use.
   - **Plain-text Room (chiaki-ng pattern): not recommended.**
3. Handle the loss of the Keystore key (reset, corrupted Keystore on cheap boxes, `AEADBadTagException` / `KeyPermanentlyInvalidatedException`): delete the blob and ask for a new registration, without crashing.
4. **Honest limit:** the Keystore does not protect against root, nor against code running with the app's UID. It protects against file copies and off-device backups. Boxes without TEE/StrongBox use a software Keystore.

### SEC-03 — Major — Settings export with keys in plain-text JSON

**Component:** chiaki-ng Android, `common/SerializedSettings.kt`.

**Evidence:**
- `…/chiaki/common/SerializedSettings.kt:28-53`: `rp_regist_key`, `rp_key` and `ap_key` are serialised (in base64, l.90).
- `:110-124`: export.
- `:126-146`: the file is written to `cacheDir/export_settings/chiaki-settings.json` and shared with `ACTION_SEND` to any chosen app. **The file is not deleted afterwards.**
- `chiaki-ng/android/app/src/main/res/xml/filepaths.xml:6-8` exposes that folder to the FileProvider.
- `:148-227`: the import accepts keys from any file, after confirmation.

**Scenario:** the user "makes a backup" to Google Drive or to e-mail. The keys end up in plain text outside the device and in a third-party account. The cached copy survives on the device.

**Recommendation (OrbisLink TV):**
- **No credential export in v1.** Re-registering is cheap (8-digit PIN).
- If it is ever requested: encrypt with a user passphrase (slow KDF + AES-GCM), show an explicit warning, write to `cacheDir` and delete right after sharing.

### SEC-04 — Major — Session logs with secrets; all native logs go to logcat

**Component:** chiaki-lib + chiaki-ng JNI/Kotlin.

**Evidence:**
- `chiaki-ng/lib/src/session.c:887-895`: the session request includes `RP-Registkey: %s`. At `:954-955` a VERBOSE hexdump of that request is made.
- `chiaki-ng/lib/src/ctrl.c:1313-1314`: VERBOSE hexdump of the *ctrl* request (auth in base64).
- `chiaki-ng/android/app/src/main/cpp/chiaki-jni.c:214`: VERBOSE active when `logVerbose`, which is false by default (`…/chiaki/common/Preferences.kt:92-95`).
- File logs: `…/chiaki/session/StreamSession.kt:61`; files stored in `filesDir/session_logs` (`…/chiaki/common/LogManager.kt:13,36`).
- The logs are shareable with `ACTION_SEND` (`…/chiaki/settings/SettingsLogsFragment.kt:69-79`).
- `chiaki-ng/android/app/src/main/cpp/log.c:39`: **every** native message goes to logcat, regardless of the file.

**Scenario:** a user enables "verbose log" to diagnose a problem and shares the file. The `rp_regist_key` goes with it. Even without verbose, IP, host id and nicknames appear in logcat.

**Recommendation:**
- Same filter as SEC-01: discard hexdumps and apply redaction on all destinations.
- Default level INFO; VERBOSE only in `debug` builds.
- In release, logcat only receives already-redacted WARNING/ERROR.
- Logs only in private storage, with rotation. Sharing only via FileProvider, of the already-redacted file.
- Never log Account ID, PIN, `rp_key`, `morning`, `ap_key`, tokens, URLs with credentials, or the path of the downloaded APK with personal data.

### SEC-05 — Major — Reference updater: *fail-open* verification and hash in the same trust domain

**Component:** OrbisLink `update/` and `qt/app_controller.cpp`. Only the security part; the functional audit is in `docs/audit/updater.md`.

**Evidence:**
- `OrbisLink/src/orbislink/update/update_checker.h:25-32`: "Empty means "not published" — and then nothing is verified".
- `OrbisLink/src/orbislink/qt/app_controller.cpp:3843-3857`: if the `.sha256` request fails (network error or non-2xx code), `expected` stays empty **without an error**.
- `:3877-3886`: the hash comparison only happens if `expected` is not empty.
- `:3897-3902`: without a hash, it **only logs a warning** ("only HTTPS vouched for the file") and continues.
- `:3912`: runs the installer.
- The `.sha256` is generated in the same job and published in the same release as the binary (`OrbisLink/.github/workflows/release.yml:609-615`). It protects against corruption, **not** against someone who can publish to the release.
- Positive: TLS verified (`OrbisLink/src/orbislink/net/http_client.cpp:180-183`).

**Scenario:**
- A4 with the ability to block only the `.sha256` request disables the verification.
- A5 (compromised GitHub account or token) publishes a binary and the matching `.sha256`.
- On Android, the system already refuses an update with the same `packageName` and a different signature. But an APK with a **different** `packageName` installs as a new app with the same prompt.

**Recommendation for OrbisLink TV:**

**Minimum (gate for the first release):**
1. HTTPS only: `cleartextTrafficPermitted="false"`, no custom `TrustManager`/`HostnameVerifier` and only system CAs (the default for `targetSdk` ≥ 24).
2. SHA-256 of the APK published in the release and verified **fail-closed**: without a hash, or if the hash is not obtained, **do not install**.
3. Before the `PackageInstaller`, `PackageManager.getPackageArchiveInfo(apk, GET_SIGNING_CERTIFICATES)` and confirm that:
   - (a) `packageName` is equal to `context.packageName`;
   - (b) the SHA-256 of the signing certificate belongs to the set **pinned in the app's code**;
   - (c) `longVersionCode` is greater than the installed one (no downgrade);
   - (d) the channel is coherent: Beta does not reach those on Stable.
4. The APK is downloaded to **private** storage (`noBackupFilesDir`/`cacheDir`), never to external storage, and is verified **and** installed from the same file, in a `PackageInstaller` session written from it. This way there is no window between verifying and installing in which the file could be swapped.
5. User confirmation always (Android requires it for non-privileged apps). The `REQUEST_INSTALL_PACKAGES` permission is requested only when it is needed.
6. Errors as explicit types (different hash, different signature, downgrade), shown to the user and not only in the log.

**Strong (recommended before opening the Stable channel to third parties):**
7. **Signed release manifest** (for example Ed25519/minisign) with `versionCode`, channel, SHA-256, size, `minSdk` and expiry date. The private key stays **outside GitHub** and the public key is pinned in the app. It protects against A5 even without access to the APK key, including *rollback* to old signed versions and the Beta channel being served on Stable.
8. Freeze protection: reject expired manifests or ones older than the last one seen.
9. APK signing **outside GitHub** (offline machine / HSM), or at least in a protected GitHub Environment (see SEC-06). This way compromising the repo alone is not enough to produce an accepted APK.
10. Optional: build provenance attestation (SLSA / artifact attestations).

### SEC-06 — Major — Signing key and CI

**Component:** chiaki-ng Gradle; OrbisLink `release.yml` as a CI pattern.

**Evidence:**
- `chiaki-ng/android/app/build.gradle:88-104`: keystore and passwords read from `local.properties`. Not a problem in itself, as long as it is not committed.
- `:97`: `buildTypes.debug.signingConfig = signingConfigs.release`. **Debug builds (`debuggable`) are signed with the release key.**
- `OrbisLink/.github/workflows/release.yml:49-50`: `permissions: contents: write` at workflow level, inherited by all jobs. Those jobs include third-party actions pinned by tag (for example `jurplel/install-qt-action@v4`, `softprops/action-gh-release@v2` at `:620`) and a download without a hash (`:178`, FFmpeg "latest").
- `release.yml:8-15,24`: each push to the `beta` branch automatically publishes a prerelease that reaches the Testing channel.

**Scenario:**
- A debug APK signed with the release key, if it leaves the CI (artifact, shared test), installs **over** the release app, because the signature is the same. With `debuggable`, `run-as` gives access to the data and the credentials.
- In OrbisLink TV, Beta and Stable on the same `applicationId` force the use of the same key. A push to `beta`, or a compromise of a third-party action in a job with secrets, produces an APK that is signed and accepted by all Beta users.

**Recommendation:**
1. Keystore **never** in the repository. `.gitignore` with `*.jks`, `*.keystore`, `keystore.properties`, `local.properties` and `signing/`. Enable secret scanning and push protection.
2. Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) only in a `release` **GitHub Environment** with *required reviewers* and *deployment branches* restricted to `main` and the `v*` tags (and `beta`, if decision D-S3 allows it).
3. A signing job **separate** from the build, without unnecessary third-party actions:
   - decode the keystore into `$RUNNER_TEMP` with `umask 077`;
   - pass the passwords by environment variable, never in command-line arguments;
   - `apksigner sign` (schemes v2+v3);
   - `apksigner verify --print-certs` and compare with the expected SHA-256 (the build fails if it differs);
   - delete the keystore in an `if: always()` step.
4. Minimal permissions: `permissions: contents: read` at the top and `contents: write` only in the job that publishes. Never `pull_request_target` with a checkout of the PR code. Third-party actions are pinned by **commit SHA**, with Dependabot to update them.
5. Debug builds always use the debug key. `debuggable` is never signed with the release key.
6. Offline backup of the keystore in two locations. Losing the key forces every user to uninstall, and thereby lose their credentials.
7. Plan the rotation with *signing certificate lineage* (APK Signature Scheme v3).

### SEC-07 — Major — OpenSSL 1.1.1w at end of life

> **Fixed in the app:** it links OpenSSL 3.5 (3.5 is the LTS branch, supported until 2030-04-08), from the release tarball pinned by SHA-256 in `remoteplay/src/main/cpp/openssl.cmake`; chiaki-ng is unchanged. The versions published before, and the test build from `97521c8`, carry 1.1.1w (D6 in `audit.md`). **To keep up:** each fixed 3.5.x is a new version and SHA-256 in that file, and the version in `Credits.kt` and `licenses.md` §2.

**Evidence:**
- `chiaki-ng/cmake/OpenSSLExternalProject.cmake:35-37`: `openssl-1.1.1w.tar.gz` with `URL_HASH SHA256` (good), enabled in `chiaki-ng/android/app/build.gradle:43`, statically linked (`chiaki-ng/lib/CMakeLists.txt:200-201`).
- The 1.1.1 branch stopped receiving public fixes in September 2023 (public fact, not verified in this session).
- OpenSSL is used for the protocol's cryptography, and possibly for curl's TLS (not verified).

**Scenario:** vulnerabilities fixed only in 3.x, or only in 1.1.1's paid support, stay in the APK forever.

**Recommendation:**
- Migrate to **OpenSSL 3.x LTS**, with `URL_HASH` and our own mirror. The URL of the 1.1.1w tarball at `openssl.org/source/` may cease to exist, which is a build availability risk.
- This also solves the license problem (`docs/licenses.md` §3.3).
- Alternative to evaluate: chiaki-lib's mbedTLS backend. The current one (`chiaki-ng/CMakeLists.txt:143-146`, v2.28.0) is also at end of life; not verified.

### SEC-08 — Major — Native dependencies downloaded without a hash

**Evidence:**
- `chiaki-ng/cmake/JsoncExternalProject.cmake:10-12` (json-c) and `chiaki-ng/cmake/MiniupnpcExternalProject.cmake:10-13` (miniupnpc): `FetchContent_Declare(URL …)` **without `URL_HASH`**.
- Enabled in `chiaki-ng/android/app/build.gradle:44-45`.
- OpenSSL has a hash (`OpenSSLExternalProject.cmake:37`). mbedTLS is pinned by commit (`chiaki-ng/CMakeLists.txt:145`).

**Scenario:** A6. A changed tag tarball (moved tag, compromise of the upstream repository or the CDN) enters the signed APK undetected.

**Recommendation:**
- Add `URL_HASH SHA256=…` to each `FetchContent`/`ExternalProject`, or bring the sources in as pinned submodules or as *vendor* in the repository.
- Store the tarballs in the release's source archive (it is also an AGPL obligation, `docs/licenses.md` §4.1).
- In OrbisLink TV this forces a patch to the submodule, or our own CMake *toolchain* that defines the dependencies (decision D3 / ADR-0001).

### SEC-09 — Minor — Gradle without dependency verification

**Evidence:**
- `gradle/verification-metadata.xml` does not exist (search in chiaki-ng with no results).
- `chiaki-ng/android/gradle/wrapper/gradle-wrapper.properties:5`: `distributionUrl` without `distributionSha256Sum`.
- Positive: `chiaki-ng/android/settings.gradle:9-15` with `FAIL_ON_PROJECT_REPOS` and only `google()` and `mavenCentral()`.

**Recommendation (OrbisLink TV):**
- `./gradlew --write-verification-metadata sha256` (with PGP signatures where available) and the file committed.
- `distributionSha256Sum` in the wrapper and `gradle-wrapper.jar` validation in the CI.
- Restricted repositories as in chiaki-ng. No JitPack or ad hoc repositories.

### SEC-10 — Minor (Major if PSN/holepunch is enabled) — libcurl on a development snapshot

**Evidence:**
- `chiaki-ng/third-party/curl/include/curl/curlver.h:35`: `"8.11.0-DEV"`, commit `b1ef0e1` (2024-11-06).
- Always linked (`chiaki-ng/lib/CMakeLists.txt:188`). Used in `lib/src/remote/holepunch.c` and `lib/src/aia*.c`; `chiaki_aia_init` runs in `chiaki-ng/lib/src/common.c:108`.
- miniupnpc (UPnP, opening ports on the router) is only used in `lib/src/remote/holepunch.c`.

**Scenario:** with LAN-only Remote Play, the curl/UPnP code stays in the binary but is not exercised. If holepunch is enabled, a snapshot without the later security fixes is exposed to the Internet, and UPnP opens ports on the router.

**Recommendation:**
- PSN/holepunch out of v1 (decision D-S5).
- If it comes in: curl from a stable, up-to-date release, UPnP off by default, and the security review redone.

### SEC-11 — Minor — PIN

**Evidence:**
- Registration PIN (8 digits) in `RegistInfo` `Parcelable` (`…/chiaki/lib/Chiaki.kt:466-473`), passed by Intent (`…/chiaki/regist/RegistActivity.kt:132-135`). It is not persisted nor logged.
- OrbisLink: the login PIN is stored **in plain text** in `settings.json` (`OrbisLink/src/orbislink/settings/settings_store.cpp:85,131`; field described in `OrbisLink/src/orbislink/settings/settings_store.h:97-109`).
- Positive: OrbisLink only logs the PIN's *length* (`OrbisLink/src/orbislink/stream/registration.cpp:206-207`).

**Recommendation (OrbisLink TV):**
- The registration PIN exists only in memory during registration. It does not go into an Intent, `SavedStateHandle`/`Bundle` or disk, and is cleared from the field and the state after the attempt.
- A login PIN typed on the TV is **never remembered**: it is sent and wiped. Only a passcode received with a registration from the PC (when the PC user included it) is stored, with the secrets from SEC-02.
- A stored passcode is never deleted or migrated automatically. Settings → PSN accounts lists each registration (console + account) that holds one, without the digits or their length, and offers "Forget the saved passcode": after a confirmation with Cancel focused, `CredentialStore.clearPasscode` rewrites the encrypted store without that passcode and leaves the registration and its keys unchanged.
- Never logged; at most the length, as in OrbisLink.

### SEC-12 — Minor — Keys in Intent extras

**Evidence:** `…/chiaki/main/MainActivity.kt:183-185`. `ConnectInfo` with `rpRegistKey`/`rpKey` is passed as an extra to `StreamActivity`, which is not exported (`AndroidManifest.xml:49-52`).

**Scenario:** the extras pass through `system_server` and stay in the task record to recreate the Activity. The risk is low, but it is an unnecessary copy of the secrets outside the process.

**Recommendation:** with the single-Activity architecture (`docs/architecture.md`), the keys stay in the in-memory repository. Navigation passes only the console id.

### SEC-13 — Minor — OrbisLink desktop patterns not to port

**Evidence and recommendation:**
- The plain-text credentials file `registered-consoles.json` (`OrbisLink/src/orbislink/stream/credentials.cpp:167-193`) is written with `std::ofstream` and the default `umask` permissions (`OrbisLink/src/orbislink/common/util.cpp:286`), without `0600`. Relevant for the desktop; on Android replaced by SEC-02.
- The installer is downloaded to `QDir::tempPath()` with the name coming from the API (`OrbisLink/src/orbislink/qt/app_controller.cpp:3828`). On Android: private directory and a name generated by the app.
- `CURLOPT_FOLLOWLOCATION` does not restrict the redirect's protocol (`OrbisLink/src/orbislink/net/http_client.cpp:178-179,264`; there is no `CURLOPT_REDIR_PROTOCOLS_STR`). On Android, `cleartextTrafficPermitted="false"` blocks the HTTPS→HTTP redirect on the platform's HTTP stacks (SEC-15).

### SEC-14 — Minor — Permissions

**Evidence (chiaki-ng manifest, `chiaki-ng/android/app/src/main/AndroidManifest.xml:12-15`):** `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `HIGH_SAMPLING_RATE_SENSORS`. It does not declare `RECORD_AUDIO`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_WIFI_STATE` or `REQUEST_INSTALL_PACKAGES`.

**Recommendation:** see the table in section 4. `HIGH_SAMPLING_RATE_SENSORS` has no justification on a TV, because it refers to the device's own sensors. Remove.

### SEC-15 — Nit — `network_security_config`

**Evidence:** there is no `android:networkSecurityConfig` or `usesCleartextTraffic` in the manifest (`AndroidManifest.xml:17-26`). With `targetSdk 35` (`build.gradle:30`), cleartext is already blocked by default on the platform's HTTP stacks.

**Recommendation:** declare an explicit config with `cleartextTrafficPermitted="false"` and only system CAs, so as not to regress.

Note: this config does **not** affect chiaki-lib's native sockets (TCP/UDP to the console), so it does not break Remote Play.

### SEC-16 — Nit — Logs in Kotlin

**Evidence:**
- `…/chiaki/lib/Chiaki.kt:459`: `Log.i("Chiaki", "got hosts from native: $hostsList")` (IP, nickname, host id).
- `…/chiaki/common/SerializedSettings.kt:190`: `Log.i(... "would import: $settings")`. The keys do not appear because `SerializedRegisteredHost` is not a `data class` (`:29`). A careless port that turns it into a `data class` would start logging the keys.

**Recommendation:** no `Log.i`/`Log.d` with domain objects in release. The `toString()` of classes with secrets must be explicitly redacted.

### SEC-17 — Nit (positive) — Exported surface and build chain

**Evidence:**
- Only `MainActivity` is exported (launcher, `AndroidManifest.xml:39-47`). The remaining Activities have no `intent-filter` (`:49-71`).
- The FileProvider has `exported="false"` (`:28-37`).
- Restricted Gradle repositories (`chiaki-ng/android/settings.gradle:9-15`).
- The chiaki-ng submodule is pinned by commit (`a9a2805`), and the nested submodules too (`git submodule status`).

**Recommendation:**
- Keep: a single exported Activity (launcher + `LEANBACK_LAUNCHER`), no deep links that start registration, a session or an installation without interaction.
- To guarantee availability, consider a fork or mirror of chiaki-ng under the project's organization. Review the diff on each submodule update.

### SEC-18 — Nit (positive) — Reuse OrbisLink's controls

**Evidence:**
- `OrbisLink/src/orbislink/stream/chiaki_log_bridge.cpp:81-112`: discards chiaki's hexdump lines because "the dumps are registration replies and session requests, with the RP-Key and the registration key in them".
- `OrbisLink/src/orbislink/common/log.cpp:156-195`: redaction by regular expression (pattern at `:172`).
- `OrbisLink/src/orbislink/stream/credentials.h:11-16`: the credentials are kept separate from the settings and out of diagnostics.

**Recommendation:** port these three patterns to OrbisLink TV's JNI/Kotlin, with tests. Notes:
- Regex redaction is a safety net, not the main control. If the regular expression fails, it is disabled and returns the original text (`log.cpp:162-164,175-182,190-193`).
- In OrbisLink TV, the hexdump filter and not enabling VERBOSE are the primary control.

---

## 4. Recommended minimum permissions (OrbisLink TV)

| Permission | Type | Needed? | Justification / condition |
|---|---|---|---|
| `INTERNET` | normal | **Yes** | chiaki-lib sockets and updater |
| `ACCESS_NETWORK_STATE` | normal | **Yes** | Detect the network / `ConnectivityManager`; chiaki-ng already has it (`AndroidManifest.xml:13`) |
| `ACCESS_WIFI_STATE` | normal | Only if needed | Only to read Wi-Fi information (for example the interface's broadcast address). chiaki-ng's discovery uses `255.255.255.255` (`…/chiaki/discovery/DiscoveryManager.kt:86`; `SO_BROADCAST` in `chiaki-ng/lib/src/discovery.c:214`) and does not need it |
| `CHANGE_WIFI_MULTICAST_STATE` | normal | **Only if measured** | Only if, on the target hardware, broadcast discovery responses are filtered without a `WifiManager.MulticastLock`. Enable the lock only during discovery. chiaki-ng does not declare it |
| `REQUEST_INSTALL_PACKAGES` | appop ("install unknown apps") | **Yes** (updater) | Ask for consent only when the user chooses to update. Some Android TV boxes hide this setting: provide instructions |
| `RECORD_AUDIO` | runtime (dangerous) | **Only with a microphone** | chiaki-ng Android does not use it. It requires the Opus encoder (`docs/licenses.md` §2). Ask at the moment of use, with an explanation. **Done:** declared with `android.hardware.microphone` not required; asked only when Settings → Microphone in Remote Play is turned on (off by default), and again before a stream only if revoked; a refusal turns the option off with a message. Audio goes only to the console session, never to disk or logs |
| `MODIFY_AUDIO_SETTINGS` | normal | **Yes** (microphone) | `MicRoute`: call mode and a Bluetooth headset's SCO (`startBluetoothSco`, `setBluetoothScoOn`) on API 28-30, `setCommunicationDevice` on 31+. Without it the platform ignores those calls silently, so a Bluetooth headset's microphone records silence |
| `BLUETOOTH_CONNECT` | runtime (API 31+) | **Only with a microphone** | Asked for together with `RECORD_AUDIO`, only when the microphone is turned on or tested (owner's decision; a Bluetooth headset's microphone). Not used to find, pair or connect devices. Needed only when the microphone picked is a Bluetooth headset's: refused, a USB or built-in microphone still works; with a headset the option is off, with the permission's name and where to allow it |
| `VIBRATE` | normal | To be confirmed | Only if the controller rumble goes through the `InputDevice`'s `Vibrator`/`VibratorManager` API |
| `POST_NOTIFICATIONS` | runtime (API 33+) | No, in v1 | Only if there are update notifications |
| `HIGH_SAMPLING_RATE_SENSORS`, location, Bluetooth scanning, external storage, `FOREGROUND_SERVICE` | — | **No** | No justification for Remote Play on TV. Reading the SSID would require location: do not do it |

---

## 5. Derived security requirements (for the backlog)

1. Secrets encrypted with a Keystore key; `allowBackup=false` + `dataExtractionRules`; no export (SEC-02, SEC-03).
2. JNI log callback with hexdump discard + redaction + INFO level in release, with a unit test (SEC-01, SEC-04, SEC-18).
3. Updater: fail-closed hash, `packageName` verification + pinned certificate + `versionCode`, APK in private storage and `PackageInstaller` (SEC-05, minimum).
4. CI: protected Environment, signing in a separate job, minimal permissions, actions pinned by SHA, certificate verification at the end (SEC-06).
5. OpenSSL 3.x; `URL_HASH` on all build downloads; Gradle with `verification-metadata` (SEC-07 to SEC-09).
6. Permissions as in section 4; explicit `network_security_config` (SEC-14, SEC-15).
7. Note in the UI and the README: Remote Play assumes a trusted local network (section 2).

## 6. Decisions for the user

| # | Decision | Recommendation |
|---|---|---|
| D-S1 | Credential storage: Keystore + AES-GCM (own) vs Tink vs plain-text Room | ✅ **Decided by the user (2026-12-06): Keystore + AES-GCM** (D9) |
| D-S2 | Updater: only the minimum (hash + pinned certificate) vs also a manifest signed with an offline key | **Minimum in the first release; strong before opening Stable to third parties** |
| D-S3 | Beta and Stable: same `applicationId` and key (Beta published with manual approval) vs separate `.beta` `applicationId` | **Same id, with manual approval on Beta too**. The `.beta` alternative isolates the keys, but does not allow going from Beta to Stable without reinstalling |
| D-S4 | Where to sign: GitHub Environment with reviewers vs offline machine | **Environment with reviewers** at the start; offline once there are external users |
| D-S5 | PSN / holepunch / UPnP in v1 | ✅ **Decided by the user (2026-12-06): out** (D9b) |
| D-S6 | Export/import credentials | ✅ **Not in v1** (part of the D9 option the user chose on 2026-12-06) |

## 7. Positives to preserve

- Verified TLS in OrbisLink's HTTP client (`http_client.cpp:180-183`).
- `.sha256` published in the CI (`release.yml:609-615`).
- 7-Zip download verified by SHA-256 (`OrbisLink/scripts/fetch-7zip.sh:31-34`).
- Hexdump filter and redaction (SEC-18).
- PIN logged only by length (`registration.cpp:206-207`).
- Minimal exported surface in chiaki-ng (SEC-17).
- Submodules pinned by commit.

## 8. Relationship to other documents

- `docs/licenses.md`: AGPL, OpenSSL and trademark obligations.
- `docs/audit/updater.md` (agent C): functional behaviour of the updater and channels.
- `docs/audit/chiaki-ng.md` (agent B): chiaki-lib integration and JNI API.
- `docs/architecture.md` §6: sensitive data (consistent with SEC-02).

## 9. Limitations and not verified

- No dynamic analysis, fuzzing or build. The findings result from code reading.
- I did not audit the protocol's cryptography (`rpcrypt.c`, `takion.c`, `ecdh.c`) nor the network packet parsing (`takion.c`, `streamconnection.c`, `discovery.c`). That parsing is A3 attack surface running in C inside the app's process. **A dedicated review and fuzzing before v1 is recommended.**
- I did not verify whether `rp_key`/`morning` travels in plain text in the protocol.
- I did not verify curl's TLS backend or its *CA store* on Android, nor the AIA logic (`chiaki-ng/lib/src/aia.c`, `aia_openssl.c`). It is only relevant with holepunch.
- I did not verify the current deprecation status of `androidx.security:security-crypto` nor the availability of TEE/StrongBox on the target box (Xiaomi, model unknown; `docs/agent-progress.md`).
- I did not verify whether cloud Auto Backup is active on the target box. The `allowBackup=false` recommendation holds in any case.
- I did not analyse concrete CVEs of the pinned versions (OpenSSL 1.1.1w, curl 8.11.0-DEV, json-c 0.17, miniupnpc 2.2.8, Oboe 1.10.0): there was no network access.
