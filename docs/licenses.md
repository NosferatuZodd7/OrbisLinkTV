# Licenses and obligations — OrbisLink TV (Sprint 0, audit)

> Status: **audit complete with points still to verify** (section 7). Code reading only; no network, no builds.
> Agent E (Security / Licensing). Date: 2026-12-06.
> This is a technical license analysis, **not legal advice**. The final license and trademark decisions belong to the project owner.

Factual basis (commits read):

| Repository | Commit | How I confirmed |
|---|---|---|
| OrbisLink (reference) | `919685e413030dc9702157d2c7cc56b900807d2a` | `git log -1` in the OrbisLink repository root |
| chiaki-ng (OrbisLink submodule) | `a9a2805884cfa83865fdfcc09ca3ddfcd628aa42` (`v1.10.0-85-ga9a2805`) | `git ls-tree HEAD third-party/` and `git submodule status` in OrbisLink; version 1.10.0 in `third-party/chiaki-ng/CMakeLists.txt:41-43` |
| OrbisLink TV | only `README.md`; **private** repository with no declared license | `docs/baseline.md:22` |

Paths below are relative to the OrbisLink repository root unless stated otherwise. `chiaki-ng/` = `third-party/chiaki-ng/`.

---

## 1. Conclusion (summary)

1. **chiaki-ng is AGPL-3.0-only with an OpenSSL linking exception** (SPDX used in the code: `LicenseRef-AGPL-3.0-only-OpenSSL`).
   - AGPL v3 text: `chiaki-ng/COPYING:1-2`.
   - OpenSSL exception ("Additional permission under GNU AGPL version 3 section 7"): `chiaki-ng/COPYING:663-672`, identical to `chiaki-ng/LICENSES/AGPL-3.0-only-OpenSSL.txt:663-672`.
   - SPDX tag in 131 files of `lib/` and `android/`, for example `chiaki-ng/lib/src/session.c:1` and `chiaki-ng/android/app/src/main/java/com/metallic/chiaki/common/RegisteredHost.kt:1`.
2. **The OrbisLink desktop is AGPL-3.0-or-later**: `LICENSE:1-2` (AGPL v3 text) and `README.md:553-555` ("AGPL-3.0-or-later"). The copyright is "the OrbisLink authors" (`README.md:557`). The sources have `SPDX-License-Identifier: AGPL-3.0-or-later` (for example `src/orbislink/stream/credentials.h:1`).
3. **OrbisLink TV must be distributed under the AGPL-3.0.** It links `chiaki-lib` in a JNI `.so` inside the same APK and the same process, which makes the APK a combined work with AGPL code. A closed-source APK is **not possible** as long as chiaki-lib is in the APK. Recommended license for our own code: **AGPL-3.0-or-later**, the same as OrbisLink (see §3).
4. **OpenSSL 3.5** (Apache-2.0, compatible with (A)GPLv3) is what the APK links, chosen by our own CMake (`remoteplay/src/main/cpp/openssl.cmake`); chiaki-ng is unchanged.
   - Builds up to the one from `97521c8` carry **1.1.1w**, as chiaki-ng's own Android build does (`chiaki-ng/cmake/OpenSSLExternalProject.cmake:35-37`): end-of-life (`security-review.md` SEC-07), under a license incompatible with the GPL and allowed only by the OpenSSL permission of chiaki-ng and of our `LICENSE` (§3.3).
5. **Distribution blocker:** the OrbisLink TV repository is private (`docs/baseline.md:22`). Before the first APK is distributed to third parties, the complete corresponding source code must be accessible to whoever receives the APK. That implies a public repository, or a source archive published alongside each release.
   - The OrbisLink updater also presupposes a public repository ("It needs no credentials: it assumes a public repository", `src/orbislink/update/update_checker.h:52-54`).

---

## 2. Inventory of components and licenses

Legend:
- **In the APK?**: whether the component ends up in the OrbisLink TV APK with the chiaki-ng Android build configuration (`chiaki-ng/android/app/build.gradle:35-50`).
- **Closed?**: whether, *in isolation*, the license would allow a closed-source APK.
- **AGPL?**: whether the license is compatible with distribution in an AGPL-3.0 combination.

### 2.1 Native core (chiaki-ng and dependencies)

| Component | Version / commit | License (SPDX) | Source (where I confirmed) | In the APK? | Obligation | Closed? | AGPL? |
|---|---|---|---|---|---|---|---|
| chiaki-ng (`chiaki-lib`, and JNI/Kotlin if reused) | `a9a2805` (1.10.0+85) | `LicenseRef-AGPL-3.0-only-OpenSSL` (AGPL-3.0-only + OpenSSL exception) | `chiaki-ng/COPYING:1-2,663-672`; `chiaki-ng/lib/src/session.c:1` | **Yes** (`libchiaki-jni.so`, `chiaki-ng/android/app/CMakeLists.txt:6-17`) | Complete corresponding source; legal notices in the UI; the combination falls under AGPL-3.0; mark modifications (§5(a)) | **No** | — |
| nanopb | `cad3c18` (`library.json:3` → 0.4.9.1) | `Zlib` | `chiaki-ng/third-party/nanopb/LICENSE.txt:1-8` | Yes (static, `chiaki-ng/lib/CMakeLists.txt:208`) | Do not misrepresent the origin; keep the notice in the sources | Yes | Yes |
| jerasure | `505ccb4` (commit of 2019-08-19) | `BSD-3-Clause` | `chiaki-ng/third-party/jerasure/COPYING` | Yes (`chiaki-ng/lib/CMakeLists.txt:209`) | Reproduce the copyright and the disclaimer in the binary's documentation | Yes | Yes |
| gf-complete | `fa54a46` (commit of 2019-08-19) | `BSD-3-Clause` | `chiaki-ng/third-party/gf-complete/COPYING` | Yes (via jerasure, `chiaki-ng/third-party/CMakeLists.txt:17-51`) | Same as jerasure | Yes | Yes |
| libcurl | `b1ef0e1` (`include/curl/curlver.h:35` → **8.11.0-DEV**, commit of 2024-11-06) | `curl` (parts: `ISC` in `lib/inet_ntop.c` and `lib/inet_pton.c`, `BSD-3-Clause` in `lib/krb5.c`) | `chiaki-ng/third-party/curl/COPYING`; `curl/LICENSES/` | Yes (`chiaki-ng/lib/CMakeLists.txt:188`; used in `lib/src/remote/holepunch.c` and `lib/src/aia*.c`) | Copyright notice and permission. `BSD-4-Clause-UC` (incompatible with GPL) only appears in `tests/server/tftpd.c`, which is not part of the lib | Yes | Yes |
| OpenSSL (libcrypto and libssl, static) | **3.5.10** (release tarball, SHA-256 pinned in `remoteplay/src/main/cpp/openssl.cmake`) | `Apache-2.0` — verified in the tarball's `LICENSE.txt`; it has no `NOTICE` file | OrbisLink TV: `remoteplay/src/main/cpp/openssl.cmake`; libssl comes in with curl | Yes (`chiaki-ng/lib/CMakeLists.txt:200-201`) | Licence text in the app (`third-party/notices/Apache-2.0.txt`) | Yes | Yes |
| json-c | 0.17-20230812 | `MIT` — verified in `third-party/json-c/COPYING` (OrbisLink TV submodule `b4c371f`) | OrbisLink TV: submodule `third-party/json-c`; chiaki-ng: `cmake/JsoncExternalProject.cmake:10-12` | Yes (`chiaki-ng/lib/CMakeLists.txt:150-153`) | Copyright notice and permission | Yes | Yes |
| miniupnpc | 2.2.8 | `BSD-3-Clause` — verified in `third-party/miniupnp/miniupnpc/LICENSE` (OrbisLink TV submodule `b55145e`) | OrbisLink TV: submodule `third-party/miniupnp`; chiaki-ng: `cmake/MiniupnpcExternalProject.cmake:10-13` | Yes (`chiaki-ng/lib/CMakeLists.txt:165-167`) | Notice and disclaimer | Yes | Yes |
| Opus | **1.5.2** (release tarball, SHA-256 pinned in `remoteplay/src/main/cpp/CMakeLists.txt`) | `BSD-3-Clause` — verified in the tarball's `COPYING` (copied to `third-party/notices/Opus-1.5.2-COPYING.txt`), plus royalty-free patent licences it points to | OrbisLink TV: `remoteplay/src/main/cpp/CMakeLists.txt` (`CHIAKI_LIB_ENABLE_OPUS ON`); only used if `CHIAKI_LIB_ENABLE_OPUS` (`chiaki-ng/lib/CMakeLists.txt:115-117,220`) | **Yes** (static, for the microphone's encoder, `chiaki-ng/lib/src/opusencoder.c`; the console's audio is still decoded by MediaCodec) | Copyright notice, conditions and disclaimer in the documentation (the notices screen) | Yes | Yes |
| cpp-steam-tools | `d36565f` | `GPL-3.0` | `chiaki-ng/third-party/cpp-steam-tools/LICENSE:1-2` | **No** (`-DCHIAKI_ENABLE_STEAM_SHORTCUT=OFF`, `build.gradle:46`) | — | — | Yes |
| mbedTLS | v2.28.0 (`GIT_TAG 8b3f26a…`) | `Apache-2.0 OR GPL-2.0-or-later` (not verified) | `chiaki-ng/CMakeLists.txt:30,143-146` | **No** (the option is OFF) | — | — | — |
| FFmpeg / PI decoder / libevent | — | LGPL/GPL (FFmpeg) | Disabled: `build.gradle:40-41`; libevent excluded on Android (`chiaki-ng/lib/CMakeLists.txt:174`) | **No** | — | — | — |
| munit, borealis | `cfc3717`, `93c5d3b` | `MIT` (munit, not verified) / n/a | `chiaki-ng/.gitmodules` | **No** (tests and Switch) | — | — | — |

### 2.2 Android layer

Versions come from chiaki-ng's `libs.versions.toml`. OrbisLink TV's do not exist yet.

| Component | Version / commit | License (SPDX) | Source (where I confirmed) | In the APK? | Obligation | Closed? | AGPL? |
|---|---|---|---|---|---|---|---|
| Oboe (Maven/prefab `com.google.oboe:oboe`) | 1.10.0 | `Apache-2.0` (project license confirmed in the submodule; the Maven POM was not verified) | `chiaki-ng/android/gradle/libs.versions.toml:17,40`; `chiaki-ng/android/app/CMakeLists.txt:24-25` | Yes | Apache-2.0 §4: copy of the license and `NOTICE`, if one exists | Yes | Yes (v3 only) |
| Oboe (submodule) | `0ab5b12` (`include/oboe/Version.h:34-41` → 1.2.1) | `Apache-2.0` | `chiaki-ng/android/app/src/main/cpp/oboe/LICENSE` | Apparently **no** (CMake uses the prefab package); not confirmed by a build | — | Yes | Yes |
| AndroidX (activity, appcompat, core-ktx, constraintlayout, recyclerview, preference, lifecycle, room) | 1.9.3, 1.7.0, 1.13.1, 2.2.0, 1.3.2, 1.2.1, 2.8.7, 2.6.1 | `Apache-2.0` — **not verified locally** (no Maven cache) | `chiaki-ng/android/gradle/libs.versions.toml:6-7,10-15,20-35` | Depends on what OrbisLink TV uses | Apache-2.0 §4 | Yes | Yes |
| Material Components | 1.12.0 | `Apache-2.0` (not verified) | `libs.versions.toml:16,26` | Probably not (Compose for TV) | Apache-2.0 §4 | Yes | Yes |
| Kotlin stdlib / kotlinx-coroutines | 1.9.24 / 1.8.1 | `Apache-2.0` (not verified) | `libs.versions.toml:3,5,31` | Yes | Apache-2.0 §4 | Yes | Yes |
| Moshi (+ transitive Okio) | 1.15.2 | `Apache-2.0` (not verified) | `libs.versions.toml:8,37-38`; Okio imported in `chiaki-ng/android/app/src/main/java/com/metallic/chiaki/common/SerializedSettings.kt:22-24` | Only if reused | Apache-2.0 §4 | Yes | Yes |
| JUnit | 4.13.2 | `EPL-1.0` | `chiaki-ng/android/app/build.gradle:135` (`testImplementation`) | **No** | — | — | — |
| Compose, Compose for TV (`androidx.tv`), PackageInstaller (platform) | to be defined | `Apache-2.0` expected — **not verified** (the project does not exist yet) | — | Yes | Apache-2.0 §4 | Yes | Yes |

### 2.3 OrbisLink resources that can be reused

| Component | Version / commit | License (SPDX) | Source (where I confirmed) | In the APK? | Obligation | Closed? | AGPL? |
|---|---|---|---|---|---|---|---|
| OrbisLink desktop code (for example the chiaki log filter, the credential rules, the themes' scenes) | `919685e` | `AGPL-3.0-or-later` | `LICENSE:1-2`; `README.md:553-557` | Only if ported | Keep the "the OrbisLink authors" copyright and the SPDX | **No** | Yes |
| Figtree (font) | — | `OFL-1.1` | `third-party/figtree/LICENSE.txt:1-5` | Only if reused | Include the OFL text; do not sell the font on its own; rename if modified (Reserved Font Name) | Yes | Yes |
| JetBrains Mono (font) | — | `OFL-1.1` | `third-party/jetbrains-mono/LICENSE.txt:1-5` | Same | Same as Figtree | Yes | Yes |
| Archivo SemiCondensed ExtraBold (font) | 2.001 | `OFL-1.1` | `app/third-party-notices/Archivo-OFL.txt` (Google Fonts static instance, `res/font/archivo_semicondensed_extrabold.ttf`) | Yes | Same as Figtree | Yes | Yes |
| Barlow Condensed (font, themes) | 1.408 | `OFL-1.1` | `app/third-party-notices/BarlowCondensed-OFL.txt` (`res/font/barlow_condensed_*.ttf`; the `_caps` ones are changed by `scripts/make-caps-fonts.py`, no Reserved Font Name) | Yes | Same as Figtree | Yes | Yes |
| EB Garamond SemiBold (font, themes) | — | `OFL-1.1` | `app/third-party-notices/EBGaramond-OFL.txt` | Yes | Same as Figtree | Yes | Yes |
| Share Tech Mono (font, themes) | — | `OFL-1.1` | `app/third-party-notices/ShareTechMono-OFL.txt` (unchanged: "Share" is a Reserved Font Name) | Yes | Same as Figtree | Yes | Yes |
| Shippori Mincho B1 (font, the themes' signs only) | — | `OFL-1.1` | `app/third-party-notices/ShipporiMinchoB1-OFL.txt` | Yes | Same as Figtree | Yes | Yes |
| Lucide (icons) | — | `ISC` + `MIT` (icons derived from Feather) | `third-party/lucide/LICENSE:1-15,17-25` | Only if reused | ISC notice and, for the icons on the Feather list, MIT notice | Yes | Yes |
| LibOrbisPkg (C++ port) | — | `LGPL-3.0` | `third-party/liborbispkg/LICENSE:1-2`; `third-party/liborbispkg/README.md:3-6` | **No** (fpkg is not part of Remote Play) | — | — | Yes |
| 7-Zip | — | LGPL + unRAR restriction | `README.md:575-581` | **No** | — | — | — |

---

## 3. Which license OrbisLink TV must have

### 3.1 Why

- `chiaki-lib` is statically linked into `libchiaki-jni.so` (`chiaki-ng/android/app/CMakeLists.txt:6-17`). That `.so` is loaded in the same process as the Kotlin code and exchanges data structures with it over JNI.
- The FSF considers a combination like this, linked in the same address space and sharing structures, a single work. The APK is therefore a "work based on" chiaki-ng.
- AGPL-3.0 §5(c) requires the whole work to be licensed under the AGPL to whoever receives it. §10 and §12 forbid imposing additional restrictions.
- Using only the protocol without chiaki-ng's code (for example a "clean-room" reimplementation) would change this conclusion. Out of scope for Sprint 0.

### 3.2 Options for our own code

All of them result in an APK distributed under the AGPL-3.0.

| Option | Effect | Recommendation |
|---|---|---|
| **AGPL-3.0-or-later** | Same as OrbisLink: allows exchanging code in both directions without friction. The combination is effectively AGPL-3.0-only because of chiaki-ng. | **Recommended** |
| AGPL-3.0-only | Stays aligned with chiaki-ng. Prevents using OrbisLink code under future versions of the AGPL. | Acceptable |
| GPL-3.0-or-later | GPL v3 §13 allows combining with AGPL v3. The APK remains subject to AGPL §13 and the source remains mandatory. Gains nothing in practice. | No |
| Apache-2.0 / MIT | Our own code could be permissive, but the APK is still AGPL. Only justified if the code is reused outside the APK. | No, unless explicitly decided |
| Proprietary / closed | Incompatible with distributing chiaki-lib. | **Impossible** |

### 3.3 OpenSSL exception

> **Solution 1 is what the app does since it moved to OpenSSL 3.5**, without a patch to the submodule: nothing in the APK needs the exception any more. It stays in our `LICENSE`, for the releases that carry 1.1.1w. The analysis below is the one that led there.

- The chiaki-ng Android build links **OpenSSL 1.1.1w** (`chiaki-ng/cmake/OpenSSLExternalProject.cmake:36`). The OpenSSL/SSLeay license has advertising clauses that are incompatible with the GPL.
- chiaki-ng resolves this with the §7 additional permission (`chiaki-ng/COPYING:663-672`). That permission only applies to the code whose authors grant it.
- If OrbisLink TV's own code (or code copied from OrbisLink) ends up in the same binary as OpenSSL 1.1.1 **without** the same exception, the combination stops being distributable under that code's license.
- Solutions, in order of preference:
  1. **Migrate to OpenSSL 3.x (Apache-2.0)**, compatible with (A)GPLv3. It also resolves the end-of-life issue, see `security-review.md` SEC-07. It implies changing or working around `OpenSSLExternalProject.cmake`, that is, a patch to the submodule or our own toolchain.
  2. Add the same §7 OpenSSL exception to our own code. It is possible, but keeps an unsupported version.
- chiaki-ng's exception also requires the corresponding source to include the parts of OpenSSL used (`chiaki-ng/COPYING:670-672`).

---

## 4. Concrete obligations (checklist for the first release)

### 4.1 Corresponding source code (AGPL §6)

- [x] **Public repository**, or an equivalent public location, **before** the first APK distributed to third parties. Done: the repository is public since 2026-12-06.
- [ ] Each release (Stable and Beta) has a tag on the exact commit of the build. The APK and the source are in the **same place** (§6(d)), with a clear indication of where the source is.
- [ ] **Complete source archive attached to each GitHub Release.** GitHub's automatic "Source code (zip)" **does not include submodules**, so chiaki-ng and the nested submodules would be left out. It must also include:
  - chiaki-ng itself and the nested submodules (nanopb, jerasure, gf-complete, curl);
  - the json-c and miniupnpc submodules, and the OpenSSL 3.5 and Opus 1.5.2 tarballs that `remoteplay/src/main/cpp/` (`openssl.cmake`, `CMakeLists.txt`) downloads (pinned by SHA-256);
  - the build scripts: Gradle, CMake and the CI workflow.

  AGPL §1 defines "Corresponding Source" as including the compilation scripts.
- [ ] Any patch to chiaki-ng lives in a fork or in versioned patch files, with a modification notice and date (§5(a)).
- [ ] The source remains available as long as the APK is available (§6(d)). Do not delete old releases without also deleting the APKs.
- [ ] The signing key is **not** part of the corresponding source. The "Installation Information" obligation (§6, User Products) only applies when the app is distributed with the device, which is not the case. The user can install their own build signed with another key, after uninstalling.

### 4.2 Notices on the "About / Licenses" screen (AGPL §5(d), "Appropriate Legal Notices")

The AGPL requires an interactive UI to show the legal notices in a visible and convenient way. The OrbisLink TV "About" screen must have:

- [ ] Name, version, `versionCode`, channel (Stable/Beta) and commit.
- [ ] OrbisLink TV copyright and "based on chiaki-ng, © the chiaki-ng authors".
- [ ] A statement that the program has **no warranty** and is distributed under the **GNU AGPL v3**. The full license text must be **inside the app** (asset), readable without network.
- [ ] **Link to the corresponding source** of the running version: the URL of the tag or the release.
- [ ] List of third-party components with license and notices: §2 of this document, filtered by what is actually in the APK. It includes the BSD/MIT/Zlib/ISC/curl texts, and Apache-2.0 for OpenSSL 3.5 and, with their `NOTICE`, for the AndroidX/Oboe/Kotlin artifacts.
  - Recommendation: generate the list automatically at build time, for example with a licenses plugin, and add the native part by hand, which Gradle does not see.
- [ ] Trademark notice (see §5).
- Status (2026-12-13): About shows the name, version, channel, copyright, no warranty, the AGPL statement, the source
  address and the trademark notice; the full license and each third-party licence text are assets read offline. The
  third-party list is `app/src/main/java/.../ui/about/Credits.kt`, and `CreditsTest` checks that every entry has a
  licence and its text in the APK, and that the versions match CMake, the submodule pins and the version catalog. Not
  done: the commit and versionCode on screen, a link to the exact release, and the AndroidX/Kotlin `NOTICE` files
  (if any artifact ships one).
- Precedent: chiaki-ng Android **does not have** an "About/licenses" screen (not found in `chiaki-ng/android/app/src/main/java/**` nor in `res/values/strings.xml`). It does not serve as a model.

### 4.3 Network clause (AGPL §13)

- §13 requires offering the source to whoever **interacts with the program remotely through a network**. OrbisLink TV is a client: the user interacts locally (TV remote / DualSense) and the console is a protocol peer, not a "user".
- **Conclusion: §13 is not triggered in the intended use.** The source obligation comes from §6, because the APK is distributed.
- It starts to apply if OrbisLink TV comes to expose an interface to remote users, for example a web control UI on the box or a streaming relay. In that case that interface must offer the source.
- The link to the source on the "About" screen (§4.2) covers both cases.

### 4.4 No additional restrictions (AGPL §7, §10, §12)

- [ ] No EULA or terms that forbid reverse engineering, redistribution, modification or commercial use.
- [ ] The updater must not prevent the user from installing their own build. It may warn that the signature is different (see `security-review.md` SEC-05).
- [ ] Allowed: declining trademark rights over the name and logo "OrbisLink TV" (§7(e)). It is worth stating it in the `README` and the `NOTICE`.

### 4.5 Headers and files in the repository

- [ ] `LICENSE` (AGPL-3.0 text) at the root of OrbisLink TV. The OpenSSL exception text was added while the app had 1.1.1w (§3.3).
- [ ] `SPDX-License-Identifier` in every own file, as in OrbisLink.
- [ ] `NOTICE` / `THIRD_PARTY_NOTICES` with the table from §2.
- [ ] Do not change the chiaki-ng or OrbisLink copyright headers when copying code (practice already followed in `README.md:563-564`).

---

## 5. Trademarks (Sony and others)

**Confirmed facts:**
- chiaki-ng declares "This project is not endorsed or certified by Sony Interactive Entertainment LLC." (`chiaki-ng/README.md:11-12`).
- The OrbisLink `README.md` **has no** trademark notice (the search for "trademark|affiliat" in `README.md` and `docs/*.md` found nothing).

**Trademarks to take into account:**
- Sony: "PlayStation", "PS5", "PS4", "PS" and logos, "DualSense", "DualShock", "PlayStation Network"/"PSN", "PS Remote Play"/"Remote Play" and the button symbols △ ○ × □.
- Google: "Android TV" and "Google TV".

I did not verify specific registrations. This is the usual list of Sony and Google trademarks.

**Recommendations:**

1. **App name:** "OrbisLink TV" does not contain Sony trademarks. No "PS", "PS5", "PlayStation", "DualSense" or "Remote Play" in the name, the `applicationId`, the icon or the TV banner.
   - "Orbis" is the internal code name of the PS4. I did not verify whether it is a registered trademark; it is worth confirming before investing in the brand.
2. **Android TV icon and banner:** own design. No PS logo, no △○×□ symbols, no DualSense silhouette that copies Sony's trade dress, and no combination of PlayStation blue with PS typography.
3. **Descriptive text:** nominative use, only what is needed and in plain text, for example "Remote Play client for PS5 consoles on the local network". Never suggest that it is official or certified.
4. **Mandatory trademark notice**, in "About", in the README and on the releases page. Example:
   > "OrbisLink TV is an independent project and is not affiliated with, sponsored by, endorsed by or certified by Sony Interactive Entertainment. PlayStation, PS5, DualSense and Remote Play are trademarks of Sony Interactive Entertainment Inc. Android TV is a trademark of Google LLC."
5. **Button glyphs in the UI:** low risk on help or mapping screens, but avoid the △○×□ symbols as a branding element. On mapping screens, prefer text labels or generic glyphs.
6. **chiaki-ng logos** (`chiaki-ng/assets/*.svg`): do not reuse as OrbisLink TV branding. It is the upstream's brand, and the license of the assets was not verified separately.

**Legal risk outside the licenses (not assessed):**
- The chiaki-ng desktop GUI embeds a PSN OAuth client ID and *client secret* (`chiaki-ng/gui/include/psnaccountid.h:19`, used in `chiaki-ng/gui/src/psnaccountid.cpp:11` and `chiaki-ng/gui/src/psntoken.cpp:14`).
- I did not find any use of this in OrbisLink (search for `client_secret|CLIENT_ID|oauth` in `src/orbislink` with no results).
- **Recommendation:** do not include PSN login, holepunch or automatic Account ID retrieval in v1. The terms-of-service and credentials risk has no owner.

---

## 6. Decisions for the user

| # | Decision | Recommendation |
|---|---|---|
| L1 | License of our own code (ADR-0002) | **AGPL-3.0-or-later** |
| L2 | Make the OrbisLink TV repository public before the first distributed APK (or create a public releases + source repo) | **Yes**, mandatory to comply with §6 and for the updater to work without credentials |
| L3 | OpenSSL: migrate to 3.x (patch to chiaki-ng / own toolchain) or keep 1.1.1w with the exception added to our own code | **Migrate to 3.x** (license + security). Done: 3.5, by our own CMake |
| L4 | Corresponding source: attach a complete archive (submodules + external tarballs) to each release | **Yes**, automated in the workflow |
| L5 | Name, icon and `applicationId` without Sony trademarks; trademark notice in the UI and the README | **Yes** |
| L6 | PSN login / holepunch (Sony client secret) out of v1 | **Out** |

---

## 7. Not yet verified

- ~~Actual licenses of OpenSSL 1.1.1w, json-c and miniupnpc~~: verified in Sprint 1 from the sources the build uses. OpenSSL 1.1.1w: dual OpenSSL + SSLeay license (`LICENSE` of the tarball pinned by SHA-256), and 3.5, which replaced it: Apache-2.0 (`LICENSE.txt` of the pinned tarball); json-c: MIT; miniupnpc: BSD-3-Clause.
- Licenses and `NOTICE` of the **Maven artifacts** (AndroidX, Material, Kotlin, Moshi/Okio, Oboe 1.10.0): there is no Gradle cache and no POMs were inspected.
- **Compose / Compose for TV** dependencies of OrbisLink TV: the Gradle project does not exist yet.
- Whether the **Oboe submodule** (`0ab5b12`) actually goes into the build. From reading the CMake it does not (the Maven prefab is used), but it was not confirmed by a build.
- ~~curl's TLS backend on Android and which OpenSSL is linked~~: OpenSSL, the same static 3.5 (`remoteplay/src/main/cpp/CMakeLists.txt`); curl does bring in `libssl`.
- Whether the license of chiaki-ng's **assets** (`chiaki-ng/assets/`, `android/app/src/main/res/`) is the repository's AGPL or another one.
- Trademark status of "Orbis" and "OrbisLink".
- Legal risk of the keys and constants of the Remote Play protocol in `chiaki-lib` (for example `lib/src/rpcrypt.c`): not assessed, because it is outside software licenses.
- Whether there is a CMake option to exclude `holepunch.c` / curl / miniupnpc from `chiaki-lib`. I found none: `chiaki-ng/lib/CMakeLists.txt:43,90` always include holepunch and `:188` always links curl.

---

## 8. chiaki-ng Android code adapted into OrbisLink TV (2026-12-11)

| OrbisLink TV file | Adapted from (submodule `third-party/chiaki-ng` @ `a9a2805`) | Licence kept |
|---|---|---|
| `remoteplay/src/main/cpp/video-decoder.{c,h}` | `android/app/src/main/cpp/video-decoder.{c,h}` | `LicenseRef-AGPL-3.0-only-OpenSSL` |
| `remoteplay/src/main/cpp/audio-decoder.{c,h}` | `android/app/src/main/cpp/audio-decoder.{c,h}` | `LicenseRef-AGPL-3.0-only-OpenSSL` |
| `remoteplay/src/main/cpp/session-jni.c` | session lifecycle of `android/app/src/main/cpp/chiaki-jni.c` | `LicenseRef-AGPL-3.0-only-OpenSSL` |

- These files keep the upstream SPDX identifier (AGPL-3.0-**only** + OpenSSL exception): code derived from an
  "only" licence cannot be relicensed as "or-later". Each header names the upstream file and lists what was changed
  (AGPL §5(a)). Our own files stay `AGPL-3.0-or-later`; the APK as a whole is under the AGPL-3.0-only terms of chiaki-ng.
- The gamepad button table in `remoteplay/.../input/InputNormalizer.kt` follows the mapping of chiaki-ng's
  `android/app/src/main/java/com/metallic/chiaki/stream/StreamInput.kt` (Android keycodes → DS4 buttons); no code was copied.
- **Oboe is not used.** Audio goes to the platform's `android.media.AudioTrack`, so §2.2's Oboe rows do not apply
  to the APK. No new Maven or native dependency was added; `kotlinx-coroutines-test` (Apache-2.0) is test-only.
- Branding (the galaxy orb, 2026-12-18): `app/src/main/res/mipmap-*/ic_launcher_*.png`, `drawable-*/banner.png`,
  `drawable-*/orbislinktv_logo_{36,80}dp.png` (top bar, About) and `docs/branding/orbislinktv-logo-512.png` are renders from
  `branding/logo`, the logo's single source shared with OrbisLink (same author, under the project's licence): original
  artwork generated from code only, no third-party image. The banner sets the name in the bundled Archivo
  SemiCondensed ExtraBold (SIL OFL 1.1). The logo has no controller shapes and no Sony mark; the earlier "aurora" disc
  with the four shapes is gone from the app's logos and the docs. Only the PC app's screenshot in the tip below still
  shows it, in the PC app's own sidebar, until OrbisLink takes the orb.
- The tip about OrbisLink for PC (2026-12-14): `drawable-*/orbislink_pc_mark_{112,56}dp.png` are the PC app's mark
  (renders from `branding/logo`) and `drawable-nodpi/promo_pc_screenshot.webp` is its
  `docs/images/01-queue.png` (made with a fake console, `127.0.0.1`; nothing from its `docs/images/real/`), both by
  the same author under AGPL-3.0-or-later; `drawable-nodpi/promo_pc_qr.png` is generated. The last two come from
  `scripts/make-promo-assets.py`; segno, which makes the QR, is a tool for that script only, not in the APK.
