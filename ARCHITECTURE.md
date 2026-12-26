# RUSK Architecture

**Application:** RUSK (`com.rusk.files`)  
**Tagline:** Local. Network. Native.  
**Stack:** Kotlin + Jetpack Compose + Room + DataStore + Android Keystore + 4-crate Rust core (`rusk-core`, `rusk-storage`, `rusk-network`, `rusk-jni`)

## 1. Guiding Principles

1. **Zero external dependencies unless user-initiated:** No accounts, no login, no Firebase, no ads, no analytics, no AI services, no proprietary backend.
2. **Unified virtual filesystem:** Local files, removable SD/USB volumes, SAF document trees, SMB 2/3, SFTP, WebDAV, and FTP/FTPS all sit behind one `StorageProvider` contract with explicit `ProviderCapabilities` and typed `StorageError` values.
3. **Practical hybrid split:**
   - **Rust (4 crates):** Streaming SHA-256, partial fingerprinting, paginated local directory traversal, atomic copy helpers, path confinement, and retry policies via a panic-safe JNI boundary (`catch_unwind`).
   - **Kotlin/Android:** Permissions, `StorageManager`, `MediaStore`, `SAF`, `DocumentsProvider`, `FileProvider`, `Media3` playback, `WorkManager`/foreground transfer service, `BiometricPrompt`, Room SQLite, DataStore, Android Keystore, and Jetpack Compose UI.
   - **Runtime bridge (`RustCoreBridge`):** Attempts to load `librusk_jni.so` when built with the Android NDK; cleanly falls back to the equivalent pure-Kotlin streaming implementation when running in NDK-less build environments.
4. **Honest capabilities:** Never assume every location has a POSIX path, atomic rename, resumable write, server-side copy, or recycle bin.

## 2. System Diagram

```text
Jetpack Compose UI (Files · Network · Transfers · Settings · Previews · Tools)
        │ StateFlow / Intents
MainViewModel + TransferEngine (10-state machine) + Archive/Search/Analyzer
        │
Unified StorageProvider Layer (typed StorageError + ProviderCapabilities)
  ├── LocalStorageProvider        (shared storage, SD card, USB OTG)
  ├── SafStorageProvider          (authorized DocumentTree URIs)
  ├── SmbStorageProvider          (com.hierynomus:smbj — SMB 2/3, no SMB1)
  ├── SftpStorageProvider         (com.github.mwiede:jsch — TOFU host keys)
  ├── WebDavStorageProvider       (OkHttp + XmlPullParser — HTTP/HTTPS)
  └── FtpStorageProvider          (commons-net — FTP/FTPS with TLS warnings)
        │
Core Engine Bridge (RustCoreBridge -> librusk_jni.so when compiled | Kotlin fallback)
  ├── rust/crates/rusk-core       (errors, capabilities, SHA-256, confinement)
  ├── rust/crates/rusk-storage    (paginated traversal, partial hash, atomic copy)
  ├── rust/crates/rusk-network    (retry policies, protocol metadata)
  └── rust/crates/rusk-jni        (panic-safe cdylib JNI bridge)
        │
Persistence & Platform
  ├── Room SQLite (connections, host keys, transfers, trash, bookmarks, recents, index)
  ├── DataStore Preferences (theme, AMOLED, sort/view, timeouts, concurrency, lock)
  ├── Android Keystore AES-256-GCM (CredentialVault, excluded from backup)
  ├── RuskDocumentsProvider (stable doc IDs, works while UI is closed)
  ├── FileProvider (scoped sharing)
  └── TransferForegroundService (dataSync notification channel)
```

## 3. Native Library Ownership & Safety Rules

- Every JNI entry point in `rusk-jni` wraps execution in `std::panic::catch_unwind` so Rust panics can never unwind across the JNI boundary.
- Directory listings cross JNI in batched JSON pages (never one JNI call per file).
- Checksums and file copies use bounded 64 KiB–256 KiB streaming buffers (never load whole files into memory).
- Release builds set `-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384` and `packaging.jniLibs.useLegacyPackaging = false` for Android 16 KB memory page-size compliance.

## 4. Security Boundaries

- **Credentials:** Encrypted via Android Keystore (`AES/GCM/NoPadding`) inside `CredentialVault`; excluded from Auto Backup, cloud backup, device transfer, exported settings JSON, `DocumentsProvider` URIs, and redacted local diagnostic logs.
- **SMB 2/3:** SMB 1 disabled; supports negotiated signing and SMB 3 encryption.
- **SFTP:** Explicit Trust-On-First-Use (TOFU) verification dialog; changed server host keys are blocked until the user explicitly confirms replacement.
- **Unencrypted protocols:** Plain FTP and HTTP WebDAV require explicit confirmation before connecting.
- **Path & Archive safety:** Canonical path confinement blocks `..` traversal, absolute path escapes, ZIP Slip, malicious symlinks, and unbounded archive extraction.

## 5. Network Library Evaluation

| Protocol | Library | Why Selected | Alternatives Rejected |
|---|---|---|---|
| SMB 2/3 | `com.hierynomus:smbj:0.13.0` | Pure JVM SMB 2/3, no SMB1 baggage, signing & encryption, no C cross-compile. | `jcifs-ng` (SMB1 legacy weight); `pavao` (GPL/libsmbclient cross-compile). |
| SFTP | `com.github.mwiede:jsch:0.2.21` | Maintained JSch fork with `ed25519`/RSA-SHA2, strict host-key callbacks. | Legacy `jcraft:jsch` (unmaintained); `russh` (heavy native toolchain). |
| WebDAV | `OkHttp` + `XmlPullParser` | Already bundled, modern TLS, streaming bodies, clean XML parsing. | Outdated Android Sardine forks. |
| FTP/FTPS | `commons-net:3.11.1` | Battle-tested `FTPClient` / `FTPSClient`, passive mode, explicit TLS. | Custom socket client. |
