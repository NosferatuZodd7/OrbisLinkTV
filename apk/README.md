# Test APK

`OrbisLinkTV-test.apk`: a **test build** for sideloading on an Android TV (Android 9 or later). Not a release.

| | |
|---|---|
| Version | 0.1.0 (versionCode 1), built from commit `1441591` |
| SHA-256 | `e4278771d49617fa012aaf7a5a91f1fe0293a8b61d4f8a357acbf2186bcc63dd` |
| Signed with | an Android **debug** key (certificate SHA-256 `f86df2f4b37add8a7375e45bf0f41e63dadcbd4986d602f1aeb5ba02f2d9f2f0`) |
| ABIs | armeabi-v7a, arm64-v8a, x86_64 |

- It is not signed with the release key, so the app never updates it. A test APK signed with another debug key does not install over this one: uninstall first (registrations are lost).
- Nothing in it has been verified on a TV or a PS4/PS5 yet (see `docs/agent-progress.md`).
- Source code: this repository, same commit. License: AGPL-3.0-or-later (`LICENSE`).
