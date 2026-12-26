# RUSK Implementation Plan

## Delivery Stages

| Stage | Scope | Primary Deliverables |
|---|---|---|
| **Stage 0** | Toolchain audit & Rust JNI foundation | Environment audit, `ARCHITECTURE.md`, `IMPLEMENTATION_PLAN.md`, `VERIFICATION.md`, 4-crate Rust workspace (`rusk-core`, `rusk-storage`, `rusk-network`, `rusk-jni`), 16 KB page-size build script (`scripts/build-rust.sh`), Docker test servers (`scripts/docker-test-servers/docker-compose.yml`). |
| **Stage 1** | Unified storage & core network | `StorageProvider`, `ProviderCapabilities`, typed `StorageError`, `RustCoreBridge`, `LocalStorageProvider`, `SafStorageProvider`, `SmbStorageProvider` (SMBJ), `SftpStorageProvider` (mwiede/jsch + TOFU), `CredentialVault` (Keystore AES-256-GCM), `NetworkDiscovery` (mDNS). |
| **Stage 2** | Complete local & remote file ops | Multi-select, select all/invert, batch rename, copy/cut/paste/move, duplicate, conflict resolution (`Replace`, `Skip`, `Keep both`, `Rename`, `Apply to all`, `Cancel`), properties + streaming SHA-256, bookmarks, recents, RUSK trash manager. |
| **Stage 3** | Integrity-first transfer engine | Persistent 10-state machine (`Queued`, `Connecting`, `Running`, `Paused`, `Reconnecting`, `Verifying`, `Completed`, `Failed`, `Cancelled`, `Interrupted`), bounded streaming buffers, `.ruskpart` staging + atomic finalize, move-after-verify, FAT32 4 GiB check, exponential backoff retry (read-only), foreground service notifications. |
| **Stage 4** | Native Compose UI & adaptive layouts | Exact Light/Dark/AMOLED themes, `Inter` + `JetBrains Mono` (tabular numerals), custom adaptive folder+R icon, `Files`, `Network`, `Transfers`, `Settings`, breadcrumbs, predictive back, tablet NavigationRail + dual-pane mode. |
| **Stage 5** | System-wide Android integration | `RuskDocumentsProvider` (stable doc IDs, works while UI closed, no credential leaks), `FileProvider`, `ACTION_VIEW`/`SEND`/`GET_CONTENT`, dynamic SD/USB volume monitor, `MANAGE_EXTERNAL_STORAGE` + scoped SAF fallback. |
| **Stage 6** | Previews, archives, search, WebDAV/FTP | Incremental local search + Room index, `ArchiveEngine` (ZIP/TAR/GZ/BZ2/XZ/7Z + ZIP-Slip/bomb guards), built-in previews (zoom/pan/rotate image, Media3 video/audio, PDF, incremental text/code/log/Markdown), `StorageAnalyzer` + 3-stage duplicate detection, `WebDavStorageProvider`, `FtpStorageProvider` (FTP/FTPS with warnings). |
| **Stage 7** | Hardening, testing & docs | Security review, JVM/Robolectric unit tests, Gradle compilation verification, `VERIFICATION.md` with honest results and local NDK/Docker verification commands. |

## Environment Note

This cloud build container provides OpenJDK 21, Gradle 9.3.1, and Android SDK API 36/36.1/37.0, without Rust (`rustc`/`cargo`/`cargo-ndk`), Android NDK, CMake, emulator, physical devices, or Docker. All Kotlin/Android layers compile and test here; Rust native compilation and live Docker server tests are scripted cleanly for local execution.
