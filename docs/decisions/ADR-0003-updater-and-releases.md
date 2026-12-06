# ADR-0003 — Updater and release contract

- Status: **Proposed**. Only point 2 (public repo) was decided by the user, on 2026-12-06. The rest awaits approval before Sprint 4
- Date: 2026-12-06
- Evidence: `docs/audit/updater.md` (Agent C), `docs/testing.md` §3, GitHub metadata read by the lead

## Context

The OrbisLink desktop updater works like this:

- It lives in `src/orbislink/update/` and `qt/app_controller.cpp:3729-3922`.
- It queries `GET api.github.com/repos/{repo}/releases?per_page=20` without authentication.
- It has two channels, Stable and Testing. The tag `vX.Y.Z-dev.N` is published on each push to `beta`.
- It compares versions by semver and verifies the SHA-256.

There are two gaps confirmed by the lead:

- **Fail-open.** Without a published hash, the updater installs anyway (`app_controller.cpp:3897-3903`, only a warning is left in the log).
- **Authenticity.** Beyond TLS, authenticity is not verified: the hash comes from the same release as the binary.

There is also a new fact:

- **The repository `NosferatuZodd7/OrbisLinkTV` was private during the audit** (public since 2026-12-06). The releases API returns 404 to anonymous requests and the assets cannot be downloaded without a token. Putting a token in the APK is unacceptable, because the token is exposed to anyone who has the APK.

## Decision (proposal)

1. **Same channel and version model as the desktop:**
   - `stable` corresponds to `vX.Y.Z`.
   - `beta` corresponds to `vX.Y.Z-dev.N`, with N equal to the CI run number and one push per `beta` branch.
   - Semver comparison. There is never a downgrade.
2. **The TV releases live in the `OrbisLinkTV` repository, which has been public since 2026-12-06** (option (a), chosen by the user), and never in the OrbisLink desktop repo. The desktop updater offers any release of its repo, even without an asset (`update_checker.cpp:78-141`). Options considered:
   - **(a)** Make `OrbisLinkTV` public. It is consistent with the AGPL and gives unlimited Actions.
   - **(b)** Keep the code private and publish only the APKs in a public `OrbisLinkTV-releases` repo. The AGPL still requires making the source code available to whoever receives the APK (see ADR-0002).
3. **Fail-closed verification.** The APK is only installed if all of these conditions hold:
   - The SHA-256 exists, comes from the manifest or the `.sha256`, and matches.
   - The size matches.
   - The `packageName` is equal to that of the installed app.
   - The set of signing certificates is equal to that of the installed app.
   - The `versionCode` is greater than that of the installed app.
4. Installation is done with `PackageInstaller.Session`. The app writes the bytes it verified, which closes the TOCTOU, and always asks for user confirmation. There is no silent installation.
5. **`versionCode = MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + S`**, with `S = 9999` for stable and `S = N` for `-dev.N` (`N ≤ 9998`, `MAJOR ≤ 20`).
6. **The CI publishes as a draft first.** It uploads the APK, the `.sha256` and `update-manifest.json`, and confirms the certificate with `apksigner`. Only then does it publish the release. `contents: write` is limited to the publishing job.
7. Stable and Beta are signed with the **same** release key. Debug builds disable the updater.
8. The updates repository is fixed in `BuildConfig`. It is not editable in the UI.

## Consequences

- (+) Closes the desktop gaps (fail-open, publishing race, TOCTOU, editable repo) without extra signing infrastructure. The APK certificate is the trust anchor and Android itself enforces it.
- (−) If the release key is lost, there are no more updates for existing users, who have to reinstall. Backing up the keystore is the user's responsibility and stays outside the repository.
- (−) Option (b) requires maintaining two repos and ensuring that the source code corresponding to each APK is available.
