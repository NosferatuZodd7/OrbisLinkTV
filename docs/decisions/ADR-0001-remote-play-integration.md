# ADR-0001 — Remote Play integration: new Compose app + untouched chiaki-lib + own JNI

- Status: **Accepted** by the user on 2026-12-06 (option "New app + untouched core")
- Date: 2026-12-06
- Evidence: `docs/audit/chiaki-ng.md` §2–§4

## Context

There are three ways to bring Remote Play to an Android TV app:

- **A.** Adapt the Android app that ships with chiaki-ng (`third-party/chiaki-ng/android`).
- **B.** New Compose for TV app; reuse only `chiaki-lib` (C) with a new JNI, written from the patterns in `chiaki-jni.c`.
- **C.** Reuse the OrbisLink desktop C++ wrapper (`src/orbislink/stream/`) through JNI.

Facts confirmed in the code:

- The chiaki-ng Android app uses a View/XML UI. It has no CI, and upstream still lists it as a planned port (`docs/updates/planned.md:3`).
- The package `com.metallic.chiaki` is fixed in the JNI names (`chiaki-jni.h:8-9`).
- The app has serious defects:
  - It never sets the display sink. This crashes when the PS5 shows protected content (`ctrl.c:995/1005/1467`; confirmed by the lead).
  - There is a deadlock in `set_surface(NULL)`.
  - There is a `return` with the mutex still locked in the audio decoder.
- OrbisLink's `session.cpp` depends on FFmpeg and exposes `AVFrame` in the public API.
- OrbisLink already compiles `chiaki-lib` without changing a line of the submodule. It uses its own CMake (`cmake/ChiakiLib.cmake:144-145`).

## Decision (proposal)

**Option B, reusing pieces of C chosen one by one:**

1. The `third-party/chiaki-ng` submodule stays on the same commit as OrbisLink (`a9a2805`) and **unmodified**.
2. Our own CMake in the `:remoteplay` module builds chiaki-ng's `lib/` and `third-party/`, as OrbisLink's `ChiakiLib.cmake` does. It does not use chiaki-ng's root CMake, which would do `add_subdirectory(android/app)`.
3. New JNI in C/C++. It fixes the display sink, the persistent per-thread attach and the mutexes from the start, and uses asynchronous MediaCodec with low-latency keys. The session is independent of `onPause`.
4. The OrbisLink modules that only use STL (discovery, registration, account_id, log bridge) are ported or copied. Sharing `session.cpp` with the desktop remains a separate decision, because it touches the desktop.

## Consequences

- (+) Own architecture and UI from the start. The known bugs are not inherited. Updating chiaki-ng is just changing the submodule commit.
- (−) There is more initial work on the JNI and media. Agent B's rough estimate: 4 to 7 weeks per dev until LAN parity.
- (−) The native dependencies (OpenSSL 1.1.1w, which is EOL, json-c and miniupnpc) are downloaded during the configure phase. This requires network access in the CI, or sources stored in the repo. See ADR-0004.
