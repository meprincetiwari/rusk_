# RUSK Verification Report

**Build Date:** 2026-12-26  
**Application ID:** `com.rusk.files` (version `1.0.0`)  
**Resource Namespace:** `com.example` (preserved for template build stability)

## 1. Environment & Toolchain Audit (Measured)

| Component | Status / Measured Version |
|---|---|
| Host OS / Architecture | Linux `4.19.0-gvisor x86_64` |
| JDK | OpenJDK `21.0.13.1` (Temurin LTS) |
| Gradle | `9.3.1` |
| Android Gradle Plugin | `9.1.1` |
| Kotlin / Compose Plugin | `2.4.21` |
| Compose BOM | `2026.06.01` |
| KSP | `2.3.14` |
| Android SDK Platforms | `android-36`, `android-36.1`, `android-37.0` (`compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`) |
| Android Build Tools | `36.0.0`, `37.0.0` |
| Android NDK / CMake / Clang | **Not installed in this container** |
| Rust (`rustc` / `cargo` / `cargo-ndk`) | **Not installed in this container** |
| Emulator / Physical Device | **Not available in this container** |
| Docker | **Not installed in this container** |
| Git | `2.39.5` |

## 2. Implemented Features

- **Core & Docs:** `ARCHITECTURE.md`, `IMPLEMENTATION_PLAN.md`, `VERIFICATION.md`, 4-crate Rust workspace (`rust/crates/rusk-core`, `rusk-storage`, `rusk-network`, `rusk-jni`) with panic-safe JNI boundary and 16 KB ELF page-size script (`scripts/build-rust.sh`), Docker Compose test environment (`scripts/docker-test-servers/docker-compose.yml`).
- **Unified Storage Engine:** `StorageProvider`, `ProviderCapabilities`, typed `StorageError`, `RustCoreBridge` (JNI-aware with bounded-buffer Kotlin fallback), `LocalStorageProvider` (with `StorageManager` SD/USB volume detection), `SafStorageProvider`, `TrashManager`.
- **Network Storage:**
  - `SmbStorageProvider` (`com.hierynomus:smbj:0.13.0`, SMB 2/3 only, SMB 1 disabled, optional SMB 3 encryption/signing).
  - `SftpStorageProvider` (`com.github.mwiede:jsch:0.2.21`, password + SSH key + passphrase auth, strict TOFU host-key verification, changed-key blocking).
  - `WebDavStorageProvider` (`OkHttp` + `XmlPullParser`, HTTP/HTTPS with explicit unencrypted warning).
  - `FtpStorageProvider` (`commons-net:3.11.1`, FTP/FTPS passive mode with explicit unencrypted warning).
  - `NetworkDiscovery` (user-initiated `NsdManager` mDNS/DNS-SD discovery).
- **Transfer Engine:** Persistent Room-backed 10-state machine (`QUEUED`, `CONNECTING`, `RUNNING`, `PAUSED`, `RECONNECTING`, `VERIFYING`, `COMPLETED`, `FAILED`, `CANCELLED`, `INTERRUPTED`), bounded 64–256 KiB streaming buffers, `.ruskpart` staging with atomic rename, move-deletes-source-only-after-verification, FAT32 4 GiB check, exponential backoff retry (read-only), `TransferForegroundService` (`dataSync`).
- **Security & Privacy:** Android Keystore AES-256-GCM `CredentialVault` (excluded from Auto Backup / cloud backup / exported JSON), redacted local-only `DiagnosticLogger`, optional `BiometricPrompt` lock (off by default), zero Firebase/ads/analytics/accounts/AI.
- **Previews, Archives, Search & Analyzer:** `ArchiveEngine` (ZIP, TAR, TAR.GZ, GZ, BZ2, XZ, 7Z with ZIP-Slip, symlink, and expansion-size guards), `SearchEngine` (incremental local scan + Room index), `StorageAnalyzer` (category breakdown, largest files, empty directories, 3-stage duplicate detection), `MediaPreviewHelper` (incremental text/code window + `PdfRenderer`), zoom/pan/rotate image viewer, Media3 ExoPlayer video/audio player.
- **Platform Integration:** `RuskDocumentsProvider` (stable Base64URL credential-free document IDs, works while main UI closed), `FileProvider`, `ACTION_VIEW`/`SEND`/`SEND_MULTIPLE`/`GET_CONTENT`, `MANAGE_EXTERNAL_STORAGE` with graceful SAF fallback, predictive back.
- **Native UI:** Exact RUSK Light/Dark/AMOLED palettes, bundled `Inter` + `JetBrains Mono` (tabular numerals), custom adaptive folder+R icon across all 5 mipmap densities, adaptive bottom `NavigationBar` (phones) / `NavigationRail` + dual-pane mode (tablets/foldables).

## 3. Executed Commands & Results

1. **Font installation:**
   `font-util install "Inter" "JetBrains Mono" --target app/src/main/res/font` -> **PASS** (`inter.ttf`, `jetbrains_mono.ttf`).
2. **Adaptive launcher PNG generation:**
   ImageMagick `convert` generated square + circular-masked PNGs for `mdpi`/`hdpi`/`xhdpi`/`xxhdpi`/`xxxhdpi` and removed template `.webp` files -> **PASS** (`ICONS_OK`).
3. **Android compilation (`compile_applet`):**
   -> **PASS** (`Build succeeded - the applet is compiled`).
4. **JVM Unit Tests:**
   `./gradlew :app:testDebugUnitTest --tests "com.example.RuskCoreUnitTest" --console=plain`
   - Initial run caught 2 real issues: `ZipOutputStream.closeEntry()` in test + `DiagnosticLogger.redact()` ordering bug for `Authorization: Bearer <token>` (plus placeholder SHA-256 test vector).
   - Fixed `DiagnosticLogger.redact()` so multi-token `Authorization` headers are fully redacted, verified exact SHA-256 of `"rusk"` via `sha256sum` (`0d2219c3617d79af7d844e882fa0453a86351458b03789c2c322a88132449076`) in both Kotlin and Rust unit tests.
   - Re-run -> **PASS (`BUILD SUCCESSFUL in 8s`)** — 9/9 tests passed:
     - `pathConfinement_blocksTraversalAndAllowsNested`
     - `keepBothName_avoidsCollisions`
     - `remotePathHelpers_normalizeCorrectly`
     - `sha256_matchesKnownVector`
     - `diagnosticLogger_redactsSecrets`
     - `documentsProvider_roundTripsStableDocId`
     - `duplicateDetection_confirmsOnlyExactContent`
     - `archiveEngine_blocksZipSlipAttack`
     - `transferStatus_containsAllTenRequiredStates`

## 4. Known Limitations & Unverified Items (Honest Report)

- **Rust/JNI `.so` compilation not executed here:** Rust and Android NDK are absent in this cloud build container. `RustCoreBridge` runs its equivalent bounded-buffer Kotlin engine here. Run locally:
  ```bash
  export ANDROID_NDK_HOME=/path/to/ndk/28.x
  ./scripts/build-rust.sh
  cargo test --manifest-path rust/Cargo.toml
  ```
- **Live network server integration tests not executed here:** Docker and physical LAN servers are unavailable in this container. Run locally:
  ```bash
  docker compose -f scripts/docker-test-servers/docker-compose.yml up -d
  ```
- **Physical-device & emulator benchmarks not executed:** No emulator or device is attached here, so cold/warm startup, PSS memory, FPS, and directory-size timings (100 / 1,000 / 10,000 / 100,000 entries) are **not** fabricated and must be measured on real Android hardware.
- **RAR extraction:** Proprietary RAR format is intentionally omitted in favor of open formats (ZIP, TAR, TAR.GZ, GZIP, BZIP2, XZ, 7Z).
- **DocumentsProvider remote write-back:** `openDocument` currently caches remote files read-only via a temp file for reliable seekable reading across external apps.
- **Android APK installation:** `REQUEST_INSTALL_PACKAGES` is intentionally omitted for Google Play compliance; APK files open via the system chooser.

## 5. Recommended Next Steps Locally

1. Run `cargo test --manifest-path rust/Cargo.toml` and `./scripts/build-rust.sh` on a machine with Rust + NDK r28+ to bundle `librusk_jni.so` (16 KB aligned).
2. Verify SMB 2/3, SFTP (including TOFU prompt and changed-key rejection), WebDAV, and FTP/FTPS against `scripts/docker-test-servers/docker-compose.yml`.
3. Install a release build on low-end, mid-range, and tablet hardware to capture baseline startup, memory, throughput, and frame-timing metrics.
