# rusk_

**A modern, privacy-focused file manager for Android.**

Built with Kotlin, Jetpack Compose and a native Rust core, rusk_ brings local storage, network storage and media management into one consistent Android experience.

## Features

- Local and removable storage management
- Network storage connectivity, including SMB and SFTP
- Direct network file uploads and downloads
- File transfer queue with integrity verification
- Image and video galleries with albums
- Automatic image thumbnails
- PDF reader with zoom and page navigation
- Audio, document, archive and APK browsing
- Storage analysis and recent files
- Recoverable Trash
- Biometric application lock
- Custom color themes
- No required cloud account or advertising service

## Architecture

| Layer | Technology |
|---|---|
| User interface | Kotlin, Jetpack Compose |
| Android integration | Android SDK |
| Native core | Rust |
| Native interoperability | JNI |
| Credential protection | Android Keystore |
| Build system | Gradle, Cargo |

## Build from source

### Requirements

- Android Studio
- Compatible JDK
- Android SDK and NDK
- Rust toolchain

Clone the repository:

```bash
git clone https://github.com/meprincetiwari/rusk_.git
cd rusk_
```

Build the Android application:

```bash
./gradlew :app:assembleDebug
```

Run Android unit tests and lint:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug
```

Run native Rust tests:

```bash
cd rust
cargo test --workspace
```

Native Android libraries must be available for the target device architecture.

## Privacy

rusk_ is designed to manage files directly on the user's device and configured network storage. It does not require a Gemini API key or an application cloud account.

## Development

- `main` — stable release candidates
- `development` — ongoing development and testing

## Release status

Version 1.0.0 is currently undergoing production validation.

## Developer

Prince Tiwari
