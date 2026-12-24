# ADR-0002 — OrbisLink TV license: AGPL-3.0-or-later

- Status: **Accepted** by the user on 2026-12-06 (AGPL-3.0-or-later)
- Date: 2026-12-06
- Evidence: `docs/licenses.md` (Agent E); `chiaki-ng/COPYING:1-2, 663-672` (verified by the lead)

## Context

- chiaki-lib is `AGPL-3.0-only`, with an additional permission (§7) to link against OpenSSL. The SPDX tag is `LicenseRef-AGPL-3.0-only-OpenSSL`.
- OrbisLink is AGPL-3.0-or-later.
- The OrbisLink TV APK bundles chiaki-lib, in a JNI `.so`, and the Kotlin code in the same process. That makes it a combined work.
- The repository `NosferatuZodd7/OrbisLinkTV` is **private** and has no license.

## Decision (proposal)

1. OrbisLink TV's own code is under **AGPL-3.0-or-later**, the same as OrbisLink. It includes the same additional permission to link against OpenSSL, which the versions with OpenSSL 1.1.1w need.
2. Each release publishes the complete corresponding source code: an archive with the submodules and the native sources that CMake would use. GitHub's automatic zip is not enough.
3. The app has an "About/Licenses" screen navigable by D-pad, with:
   - copyright;
   - no-warranty notice;
   - the AGPL text;
   - the notices of the dependencies (Apache-2.0 for AndroidX and Oboe, etc.);
   - the link to the source code.
4. Neither the name, nor the icon, nor the `applicationId` use Sony trademarks ("PlayStation", "PS5", "DualSense", "Remote Play"). Only a compatibility and trademark notice remains.
5. **No APK is given to third parties** while the source code is not publicly accessible (decision D2 in `docs/audit.md`).

## Consequences

- (+) The license is compatible with chiaki-ng and OrbisLink. Code can be shared with the desktop.
- (−) There is no closed-source distribution. The repository (or a source mirror) must be public before the first APK.
- (+) OpenSSL 3.5 (Apache-2.0), which replaced 1.1.1w, does not need the exception. The submodule was not patched: our CMake chooses the OpenSSL (ADR-0001). The permission stays in `LICENSE`, for the versions published with 1.1.1w.

> Note: this is an engineering analysis and not legal advice.
