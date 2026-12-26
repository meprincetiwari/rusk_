# Architecture

Compose UI and MainViewModel coordinate storage providers, transfer jobs and media tools. Kotlin implements Android integration and SMB, SFTP, WebDAV and FTP/FTPS using JVM libraries. Room persists connection metadata and jobs; DataStore stores preferences; CredentialVault uses Android Keystore and AES-GCM for saved credentials.

The Rust workspace contains `rusk-core`, `rusk-storage`, `rusk-network` and `rusk-jni`. The current Android bridge exposes version, SHA-256 and partial fingerprint operations, with Kotlin fallbacks. Other Rust primitives are not necessarily invoked by the Android app. Native binaries must be rebuilt from reviewed source before release.

The Android manifest and provider permissions, network identity checks, archive limits, transfer verification, URI grants and temporary file handling are release security boundaries. They require runtime regression testing, not just source inspection.
