# RUSK — Revised Implementation Plan & Hybrid Architecture

A lightweight, privacy-focused native Android file manager and network storage client (**RUSK**, `com.rusk.files`) combining a Kotlin/Jetpack Compose interface with a streamlined 4-crate Rust core engine design (`rusk-core`, `rusk-storage`, `rusk-network`, `rusk-jni`), built in strict staged verification gates with zero accounts, zero ads, zero tracking, zero Firebase, and zero cloud dependencies.

## User Review & Critical Decisions

> [!IMPORTANT]
> **Stage 0 Environment Audit — Real Blockers Identified**
> Inspection of this build container confirmed that **JDK 21**, **Gradle 9.3.1**, **Android SDK (API 36, 36.1, 37.0)**, and **Git 2.39.5** are installed, while **Rust (`rustc`/`cargo`/`rustup`/`cargo-ndk`)**, **Android NDK**, **CMake/Ninja**, **Android Emulator**, **physical devices**, and **Docker** are **not installed** in this runtime.
> - **Consequence for Stage 0:** Compiling the `.so` libraries and installing a Rust-JNI verification APK *cannot* be executed inside this container. I will not fabricate native builds, emulator runs, or benchmark numbers.
> - **Recommended Execution Path on Approval:**
>   1. **Author the full documentation suite** (`ARCHITECTURE.md`, `IMPLEMENTATION_PLAN.md`, `VERIFICATION.md`) with exact measured environment facts and reproducible local build/test commands for Rust/NDK + Docker SMB/SFTP servers.
>   2. **Implement the 4-crate Rust workspace** (`rusk-core`, `rusk-storage`, `rusk-network`, `rusk-jni`) with 16 KB page-size linker configuration, strict JNI panic/handle ownership guards, and Cargo build scripts ready for your local machine with Rust + NDK.
>   3. **Implement the immediately compilable & testable Android application** (feature-based packages inside `:app`, `CoreEngine` adapter supporting a real Kotlin fallback engine when the native `.so` is absent in this container and delegating to `rusk-jni` when built locally with NDK), prioritizing **Stage 1 & Stage 2 first** (local browsing, unified `StorageProvider`, real SMB 2/3 via `SMBJ`, real SFTP via `mwiede/jsch`, encrypted credential storage, full file operations, and reconnection) before Stages 3–7.

> [!NOTE]
> **Confirmed Alignment & Key Constraints**
> - **Application ID vs Namespace:** `applicationId` is set to `com.rusk.files`, while the template's internal resource `namespace` remains unchanged to preserve Android build stability.
> - **Theme Default:** Follow system theme on first launch, with Light (`#F7F8FA`), Dark (`#101214`), and True AMOLED Black (`#000000`) modes in Settings.
> - **SDK Compatibility:** Keep the project's configured `compileSdk = 37`, `targetSdk = 37`, and `minSdk = 24` (covering Android 10+ and older devices with explicit runtime API checks for Android 10/11/13/14/16+ behaviors).
> - **Zero External Telemetry:** No Firebase, analytics, ads, AI features, or RUSK accounts. The app only contacts servers explicitly configured by the user.

---

## Stage 0 — Verified Toolchain Report

| Component | Measured Value / Status | Notes |
|---|---|---|
| Host OS & Architecture | Linux `4.19.0-gvisor x86_64` | Cloud build container |
| JDK | OpenJDK `21.0.13.1` (Temurin LTS) | Verified via `java -version` |
| Gradle | `9.3.1` | Pinned via wrapper |
| Android Gradle Plugin | `9.1.1` | Pinned in version catalog |
| Kotlin / Compose Plugin | `2.4.21` | Pinned in version catalog |
| Jetpack Compose BOM | `2026.06.01` | Pinned in version catalog |
| KSP | `2.3.14` | Used for Room compilation |
| Android SDK Platforms | `android-36`, `android-36.1`, `android-37.0` | `compileSdk` / `targetSdk` = `37` |
| Android Build Tools | `36.0.0`, `37.0.0` | Installed |
| Android NDK / CMake / Clang | **Not installed** | Required locally to compile `rusk-jni` |
| Rust (`rustc`/`cargo`/`rustup`/`cargo-ndk`) | **Not installed** | Required locally to compile 4 Rust crates |
| Compilation Targets (Available Here) | JVM bytecode + Android DEX/APK (Kotlin/Java) | ARM64/ARMv7/x86_64 Rust targets require local `rustup` |
| Android Emulator / Physical Device | **Not available** | `adb` binary exists, no device attached |
| Docker | **Not installed** | Required locally for live SMB/SFTP integration containers |
| Git | `2.39.5` | Available for stage commits |

**16 KB Memory Page-Size Readiness (Local NDK Builds):**
The Rust-JNI build configuration will pin Android NDK r28+ compatibility flags (`-C link-arg=-Wl,-z,max-page-size=16384` and `-Wl,-z,common-page-size=16384`) and Gradle `packaging.jniLibs.useLegacyPackaging = false`, targeting `arm64-v8a` and `x86_64` (plus `armeabi-v7a` where dependencies permit).

---

## 1. Overview & Core Concept

- **What It Does:** RUSK is a fast, zero-bloat Android file manager treating local storage, SD cards, USB OTG drives, SAF document trees, and remote network servers as unified storage locations inside one clean interface.
- **Priority Order:** Real local browsing + real SMB 2/3 & SFTP connectivity + secure credential storage + reliable file operations and integrity-first transfers come **before** storage analytics, archive formats, media previews, WebDAV, and FTP/FTPS.
- **Core Philosophy:** Maximum performance. Minimum overhead. Complete control.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Direct Launch to Files:** Opens immediately into the **Files** hub (Internal Storage, mounted SD/USB volumes, quick locations, saved network shortcuts, Trash, Tools) with zero login, zero signup, zero ads, and zero demo data.
2. **Unified File Browser:** Clean navigable breadcrumb bar, search, sort (name/date/size/type, asc/desc, folders first), view switcher (compact list, detailed list, grid), hidden-file toggle, contextual multi-select toolbar, and functional context menus with native predictive back navigation.
3. **First-Class Network Storage (Stage 1 Priority):** Accessible directly from primary navigation (`Files`, `Network`, `Transfers`, `Settings`). Supports manual IP/hostname entry (IPv4, IPv6, VPN, custom port) as a primary path, plus user-initiated mDNS/DNS-SD discovery (handling Android local network permission denial gracefully). Adapts fields per protocol, supports Test Connection, Browse Shares (where supported), Save, Edit, Disconnect, and Remove — with clear, actionable errors instead of generic failures.
4. **Integrity-First Transfers:** Dedicated **Transfers** tab displaying the 10-state transfer lifecycle (`Queued`, `Connecting`, `Running`, `Paused`, `Reconnecting`, `Verifying`, `Completed`, `Failed`, `Cancelled`, `Interrupted`), live speed/ETA, per-file and overall progress, conflict-resolution sheets, pause/resume (only when safely supported), cancel, retry (never blindly retrying destructive ops), and persistent transfer history.
5. **System-Wide Document Picker & Adaptive UI:** Android `DocumentsProvider` exposes authorized RUSK storage locations to other apps even while the main UI is closed. Tablets and foldables adapt to a NavigationRail and optional dual-pane browser.

### Visual Identity & Theme

- **Aesthetic Direction:** Utilitarian, desktop-inspired native system software — high information density, crisp 1dp hairline borders, subtle small radii (4–8dp), zero oversized cards, zero decorative gradients, zero glassmorphism, zero hero banners, and zero promotional elements.
- **Semantic Color Tokens:**
  - *Dark:* Background `#101214`, Secondary `#181B1E`, Elevated `#22262A`, Primary text `#F1F3F5`, Secondary `#989FA6`, Border `#2C3136`, Accent `#8FB8A0`, Error `#D96C6C`.
  - *AMOLED Black:* Background `#000000`, Secondary `#0B0D0F`, Elevated `#14171A`, Accent `#8FB8A0`, Error `#D96C6C`.
  - *Light:* Background `#F7F8FA`, Secondary `#FFFFFF`, Primary text `#17191C`, Secondary `#616970`, Border `#E0E3E6`, Accent `#356B50`, Error `#B84242`.
- **Typography & Iconography:** Locally bundled `Inter` for crisp UI labels paired with `JetBrains Mono` (tabular numerals) solely for paths, IP addresses, SHA-256 checksums, timestamps, and transfer stats. Consistent-stroke vector folder/file icons and a custom adaptive launcher icon combining a folder silhouette with an abstract **R**. Minimum `48.dp` touch targets on all interactive controls.

---

## 3. Key Product Decisions & Network Library Evaluation

### Hybrid Rust + Kotlin Responsibility Split

- **4 Simplified Rust Crates (no premature crate sprawl):**
  - `rusk-core`: Unified error types, `StorageCapabilities`, streaming buffer/transfer state machine, SHA-256/partial fingerprinting, conflict resolution rules, path validation.
  - `rusk-storage`: Fast local filesystem traversal, batched directory enumeration, pagination, atomic temp-file writes, duplicate candidate scanning, and archive safety guards.
  - `rusk-network`: Protocol-neutral network session traits, bounded retry/exponential backoff policies, timeout/cancellation tokens, and connection pool tracking.
  - `rusk-jni`: Thin, panic-safe FFI bridge (`catch_unwind` on every entry point), explicit native handle table with deterministic close semantics, bounded direct byte buffers, zero main-thread blocking, and zero leaked JNI global refs.
- **Android Kotlin Layer (feature-based packages inside `:app`, no extra Gradle modules initially):**
  - Permissions (`MANAGE_EXTERNAL_STORAGE` + scoped/SAF fallback, local network permission handling), `StorageManager`/SD/USB volume broadcasts, `MediaStore`, `FileProvider`, `DocumentsProvider`, `BiometricPrompt`, Media3 playback, `WorkManager`/foreground transfer notifications, Jetpack Compose UI, and `Room` + `DataStore` + `Android Keystore`.

### Network Protocol Library Evaluation

| Protocol | Selected Library | Rationale | Alternatives Considered |
|---|---|---|---|
| **SMB 2/3** | **`com.hierynomus:smbj`** (Kotlin/JVM behind unified `StorageProvider`) | Mature pure-JVM SMB2/3 client, zero SMB1 legacy exposure by default, supports signing, encryption (SMB 3.x), domain/guest auth, streaming I/O, and clean Android compatibility without OpenSSL cross-compile headaches. | `jcifs-ng` (heavier SMB1 legacy baggage, slower maintenance); Rust `pavao`/`libsmbclient` (requires cross-compiling Samba C library for Android ABIs and GPL licensing concerns). |
| **SFTP** | **`com.github.mwiede:jsch`** (maintained JSch fork behind unified `StorageProvider`) | Actively maintained SSH2/SFTP library supporting modern OpenSSH keys (`ed25519`, RSA-SHA2, ECDSA), passphrase-protected keys, strict host-key verification callbacks, streaming SFTP channels, and zero native cross-compile bloat. | Legacy `com.jcraft:jsch` (unmaintained, lacks modern OpenSSH algorithms); `sshj` (extra transitive weight); Rust `russh`/`libssh2` (adds heavy native crypto toolchain risk before Stage 0 NDK is ready). |
| **WebDAV** *(Stage 6)* | **`OkHttp` + `XmlPullParser`** | Already present in the project, HTTP/2 & TLS 1.3 via system trust store, custom cert pinning support, clean `PROPFIND`/`MKCOL`/`MOVE`/`COPY`/`GET`/`PUT`/`DELETE` streaming. | Third-party Sardine ports (outdated XML deps on Android). |
| **FTP / FTPS** *(Stage 6)* | **`commons-net:commons-net`** | Proven `FTPClient` / `FTPSClient` with explicit TLS enforcement and user warning before plain FTP. | Custom socket protocol implementation (explicitly avoided). |

### Security & Integrity Safeguards

- **Credentials:** Encrypted via **Android Keystore (AES-256-GCM)**; excluded from backups, exported settings, `DocumentsProvider` URIs, and redacted local diagnostic logs.
- **SMB Security:** SMB 1 disabled completely; supports negotiated/required SMB signing and SMB 3 encryption; rejects anonymous downgrade when credentials are supplied.
- **SFTP Security:** Explicit Trust-On-First-Use (TOFU) host-key verification prompt; **blocks** changed server host keys until the user manually verifies and approves replacement.
- **Unencrypted Warnings:** Plain FTP and HTTP WebDAV require explicit confirmation before connecting.
- **Path & Archive Safety:** Strict canonicalization and base-directory confinement checks block path traversal, ZIP Slip, malicious symlinks, and unbounded archive expansion.

---

## 4. Technical Architecture & Data Strategy

### Architecture & Component Diagram

```text
┌────────────────────────────────────────────────────────────────────────┐
│               Jetpack Compose UI (Feature Packages in :app)            │
│   Files & Browser   │   Network (SMB/SFTP)   │   Transfers   │Settings │
│   Previews/Archives/Search/Analyzer (Stage 6) · Dual-Pane (Adaptive)   │
└─────────────────────────────────┬──────────────────────────────────────┘
                                  │ StateFlow / Intents
┌─────────────────────────────────▼──────────────────────────────────────┐
│              ViewModels & Unified Transfer Coordinator                 │
│     10-State Transfer Queue · Conflict Resolver · Reconnect Policy     │
└───────────┬───────────────────────────────────────┬────────────────────┘
            │                                       │
┌───────────▼──────────────┐             ┌──────────▼────────────────────┐
│  Unified Storage Layer   │             │    Rust Native Core (4 crates)│
│  StorageProvider API     │             │  ┌──────────────────────────┐ │
│  · Capabilities & Errors │◄───────────►│  │ rusk-jni (catch_unwind,  │ │
│  · Local / Removable     │  CoreEngine │  │   handle table, 16KB SO) │ │
│  · SAF Document Tree     │  (JNI when  │  ├──────────────────────────┤ │
│  · SMB 2/3 (SMBJ)        │   present,  │  │ rusk-core · rusk-storage │ │
│  · SFTP (mwiede/jsch)    │   Kotlin    │  │ rusk-network             │ │
│  · WebDAV / FTP (Stg 6)  │   fallback) │  └──────────────────────────┘ │
└───────────┬──────────────┘             └───────────────────────────────┘
            │
┌───────────▼────────────────────────────────────────────────────────────┐
│  Platform & Persistence Layer (Kotlin)                                 │
│  Room SQLite · DataStore · Android Keystore (AES-256-GCM) · Redacted   │
│  Diagnostics · DocumentsProvider · FileProvider · StorageManager ·     │
│  MediaStore · NsdManager · WorkManager / UIDT Transfer Service         │
└────────────────────────────────────────────────────────────────────────┘
```

### Data Model & Explicit State Machines

- **`StorageNode` & `ProviderCapabilities`**: Opaque provider URI (never assumes a POSIX path), ID, parent, name, size, MIME, timestamps, permissions, hidden/symlink flags, paired with capability flags (`supportsAtomicRename`, `supportsResume`, `supportsRandomAccess`, `supportsServerCopy`, `supportsTrash`, `supportsChecksums`, `isEncrypted`).
- **Typed `StorageError`**: `PermissionDenied`, `NotFound`, `AlreadyExists`, `AuthFailed`, `HostKeyUntrusted`, `HostKeyChanged`, `CertificateUntrusted`, `ConnectionRefused`, `Timeout`, `NetworkUnavailable`, `StorageFull`, `UnsupportedCapability`, `ProtocolError`, `Cancelled`, `IoError` — every error maps to a clear message and recovery action.
- **10-State `TransferStatus`**: `Queued` → `Connecting` → `Running` ⇄ `Paused` / `Reconnecting` → `Verifying` → `Completed`, with terminal/recovery states `Failed`, `Cancelled`, and `Interrupted`. Move deletes the source **only** after `Verifying` confirms the destination. Temporary staging files (`.ruskpart`) are used wherever supported.
- **Room Persistence**: Saved network connections (no plaintext secrets), SSH host-key fingerprints, TLS certificate pins, persistent transfer tasks/history, favorites, recents, trash entries, local file index, and per-location sort/view preferences.

### Revised Implementation Stages & Verification Gates

| Stage | Scope | Verification Gate |
|---|---|---|
| **Stage 0** | Toolchain audit (complete above), `ARCHITECTURE.md`, `IMPLEMENTATION_PLAN.md`, `VERIFICATION.md`, 4-crate Rust workspace + JNI bridge with 16 KB page-size config, local build/verification scripts. | Cargo/NDK steps honestly flagged as local-only here; Android project compiles cleanly. |
| **Stage 1** | Unified `StorageProvider` + `CoreEngine` adapter, local shared storage browsing, real SMB 2/3 (`smbj`) & SFTP (`mwiede/jsch`) connections, Keystore credentials, remote browse/read/upload/download/create/rename/delete, TOFU host-key verification, reconnect handling, local network permission handling. | Gradle build + JVM/Robolectric tests for providers, error mapping, host-key checks, and safe path rules. |
| **Stage 2** | Complete local & remote file ops (multi-select, select all/invert, batch rename, copy/cut/paste/move, duplicate, conflict resolution, properties + SHA-256 checksum, bookmarks, recents, RUSK trash with honesty per provider). | Unit tests for conflict naming, checksums, recursive ops, and trash metadata lifecycle. |
| **Stage 3** | Persistent 10-state transfer engine, bounded streaming buffers, temp staging & atomic finalization, move-after-verify, safe resume gating, FAT32 size check, WorkManager/foreground transfer notifications, interruption recovery. | Unit tests for every transfer state transition, retry backoff, non-retry on destructive ops, and interruption recovery. |
| **Stage 4** | Complete native RUSK Compose UI (`Files`, `Network`, `Transfers`, `Settings`), exact Light/Dark/AMOLED themes, `Inter` + `JetBrains Mono`, custom adaptive folder+R icon, breadcrumbs, predictive back, adaptive tablet NavigationRail + dual-pane layout. | Gradle build + UI component / navigation verification via Robolectric tests. |
| **Stage 5** | `DocumentsProvider` exposing authorized local & network locations (stable doc IDs, streaming/seekable `ParcelFileDescriptor`, works when main UI is closed, zero secret leaks), `FileProvider`, `ACTION_VIEW`/`SEND`/`GET_CONTENT`, SD card & USB OTG dynamic detection, `MANAGE_EXTERNAL_STORAGE` + scoped SAF fallback. | Tests for document ID encoding/isolation, URI validation, and permission fallback logic. |
| **Stage 6** | Local incremental search & indexing, archive engine (ZIP/TAR/GZ/BZ2/XZ/7Z with ZIP-Slip & bomb guards), built-in previews (image zoom, Media3 video/audio, PDF, incremental text/code/log), storage analyzer & 3-stage duplicate detection, plus WebDAV & FTP/FTPS with security warnings. | Tests for ZIP-Slip rejection, archive bomb guard, WebDAV XML parser, and 3-stage duplicate detector. |
| **Stage 7** | Security hardening audit, Baseline Profile config, release R8/packaging setup, Docker test suite scripts (Samba SMB, OpenSSH SFTP, WebDAV, FTP/FTPS), comprehensive `VERIFICATION.md` with honest results & benchmark instructions. | Final Gradle build + complete unit/Robolectric test suite + clean verification report. |

### Performance Baseline Targets (To Be Measured on Real Hardware — Never Fabricated)

| Metric | Initial Target | Stretch Goal |
|---|---|---|
| Cold startup | `< 1,000 ms` | `< 500 ms` |
| Warm startup | `< 300 ms` | `< 150 ms` |
| Cached directory open | `< 150 ms` | `< 100 ms` |
| Scrolling | Smooth 60 FPS | Device max refresh rate |
| Idle memory | `< 100 MB PSS` | `< 80 MB PSS` |
| Release APK | `< 30 MB` / primary ABI | `< 25 MB` / primary ABI |
| Idle CPU / Network | Near-zero / Zero | Near-zero / Zero |

Benchmarks will cover 100 / 1,000 / 10,000 / 100,000 directory entries, local & network throughput, memory allocation, CPU, and frame timing via reproducible Macrobenchmark/local scripts.
