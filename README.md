# rusk_

**Local. Network. Native.**

A privacy-focused Android file manager built with Kotlin, Jetpack Compose and a Rust JNI core. Browse local and removable storage, connect to your own network servers, and manage files without a required cloud account.

## Features

- Local storage, removable volumes and Android document access
- SMB, SFTP, WebDAV, FTP and FTPS
- Queued transfers with optional checksum verification
- Image and video albums, audio, PDFs, archives and APK browsing
- Storage analysis, recent files, recoverable Trash and biometric lock
- Custom themes and automatic image thumbnails

Plain FTP and HTTP WebDAV are unencrypted. Prefer encrypted connections and verify server identity.

## Project structure

| Path | Purpose |
| --- | --- |
| `app/` | Android app, Kotlin UI and platform integration, tests |
| `rust/` | Cargo workspace: core, storage, network primitives and JNI |
| `gradle/` | Gradle wrapper and dependency catalog |
| `scripts/` | Native builds and local integration test fixtures |
| `docs/` | Architecture and release validation |

The Android runtime uses Rust for native file hashing and partial fingerprints, with Kotlin fallbacks. Network protocol implementations are Kotlin/JVM. Rust source and native binaries are not interchangeable.

## Build and test

Use Android Studio, JDK 21 (Gradle daemon toolchain), Android SDK 37 and the checked-in Gradle wrapper. Minimum Android API: 24.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug --continue
(cd rust && cargo test --workspace --locked)
```

For native builds, install Rust, cargo-ndk and NDK r28 or newer, set `ANDROID_NDK_HOME`, then run `bash scripts/build-rust.sh`. The committed ARM64 library supports existing debug builds; rebuild native libraries for release and verify their provenance and alignment.

## Release and development

- `main`: stable checkpoints
- `development`: ongoing fixes and validation
- Release signing uses a separately managed upload key; never commit passwords or keystores.
- Production and Google Play validation are pending. See [release checklist](docs/RELEASE_CHECKLIST.md).

Developed by Prince Tiwari.
