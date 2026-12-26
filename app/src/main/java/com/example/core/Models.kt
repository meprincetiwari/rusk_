package com.example.core

import androidx.compose.runtime.Immutable

enum class StorageKind {
    LOCAL,
    REMOVABLE,
    SAF,
    SMB,
    SFTP,
    WEBDAV,
    FTP,
    FTPS
}

enum class NetworkProtocol(
    val displayName: String,
    val defaultPort: Int,
    val isEncrypted: Boolean
) {
    SMB("SMB 2/3", 445, true),
    SFTP("SFTP", 22, true),
    WEBDAV_HTTPS("WebDAV (HTTPS)", 443, true),
    WEBDAV_HTTP("WebDAV (HTTP)", 80, false),
    FTPS("FTPS (TLS)", 21, true),
    FTP("FTP", 21, false);

    val requiresUnencryptedWarning: Boolean get() = !isEncrypted
}

enum class AuthMethod(val displayName: String) {
    PASSWORD("Username & Password"),
    ANONYMOUS("Anonymous / Guest"),
    SSH_KEY("SSH Private Key")
}

enum class ConflictPolicy(val displayName: String) {
    REPLACE("Replace"),
    SKIP("Skip"),
    KEEP_BOTH("Keep both"),
    RENAME("Rename"),
    CANCEL("Cancel")
}

enum class SortField(val displayName: String) {
    NAME("Name"),
    DATE("Modified"),
    SIZE("Size"),
    TYPE("Type")
}

enum class SortOrder(val displayName: String) {
    ASC("Ascending"),
    DESC("Descending")
}

enum class ViewMode(val displayName: String) {
    COMPACT_LIST("Compact"),
    DETAILED_LIST("Detailed"),
    GRID("Grid")
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED Black")
}

enum class FileCategory(val displayName: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    ARCHIVES("Archives"),
    APKS("Applications")
}

enum class TransferOperation(val displayName: String) {
    COPY("Copy"),
    MOVE("Move"),
    UPLOAD("Upload"),
    DOWNLOAD("Download"),
    EXTRACT("Extract"),
    COMPRESS("Compress")
}

enum class TransferStatus(val label: String, val isTerminal: Boolean) {
    QUEUED("Queued", false),
    CONNECTING("Connecting", false),
    RUNNING("Running", false),
    PAUSED("Paused", false),
    RECONNECTING("Reconnecting", false),
    VERIFYING("Verifying", false),
    COMPLETED("Completed", true),
    FAILED("Failed", true),
    CANCELLED("Cancelled", true),
    INTERRUPTED("Interrupted", false)
}

@Immutable
data class ProviderCapabilities(
    val supportsAtomicRename: Boolean = false,
    val supportsResume: Boolean = false,
    val supportsRandomAccess: Boolean = false,
    val supportsServerCopy: Boolean = false,
    val supportsServerMove: Boolean = false,
    val supportsTrash: Boolean = false,
    val supportsChecksums: Boolean = false,
    val supportsShareEnumeration: Boolean = false,
    val isEncrypted: Boolean = true,
    val isReadOnly: Boolean = false,
    val maxFileSizeBytes: Long? = null
)

@Immutable
data class StorageNode(
    val id: String,
    val uri: String,
    val parentUri: String?,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val createdAtMs: Long? = null,
    val modifiedAtMs: Long = 0L,
    val permissions: String? = null,
    val isHidden: Boolean = name.startsWith("."),
    val isSymlink: Boolean = false,
    val providerId: String = "local",
    val storageKind: StorageKind = StorageKind.LOCAL,
    val childCount: Int? = null
) {
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
}

@Immutable
data class StorageCapacity(
    val totalBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long
) {
    val usageFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val path: String,
    val isRemovable: Boolean,
    val isPrimary: Boolean,
    val fsType: String? = null,
    val capacity: StorageCapacity? = null
)

@Immutable
data class DirectoryPage(
    val items: List<StorageNode>,
    val hasMore: Boolean = false,
    val totalHint: Int? = null
)

sealed class StorageError(
    open val message: String,
    open val recoveryHint: String
) {
    data class PermissionDenied(
        override val message: String,
        override val recoveryHint: String = "Grant required storage or server permissions."
    ) : StorageError(message, recoveryHint)

    data class NotFound(
        override val message: String,
        override val recoveryHint: String = "The file or folder may have been moved or deleted."
    ) : StorageError(message, recoveryHint)

    data class AlreadyExists(
        override val message: String,
        override val recoveryHint: String = "Choose replace, skip, keep both, or rename."
    ) : StorageError(message, recoveryHint)

    data class AuthFailed(
        override val message: String,
        override val recoveryHint: String = "Check username, password, domain, or SSH key."
    ) : StorageError(message, recoveryHint)

    data class HostKeyUntrusted(
        val host: String,
        val port: Int,
        val keyType: String,
        val fingerprint: String,
        override val message: String = "Verify SSH host key for $host:$port",
        override val recoveryHint: String = "Confirm the fingerprint matches your server before trusting."
    ) : StorageError(message, recoveryHint)

    data class HostKeyChanged(
        val host: String,
        val port: Int,
        val keyType: String,
        val previousFingerprint: String,
        val newFingerprint: String,
        override val message: String = "SSH host key changed for $host:$port",
        override val recoveryHint: String = "This could indicate a server rebuild or interception. Verify before accepting."
    ) : StorageError(message, recoveryHint)

    data class CertificateUntrusted(
        val host: String,
        val sha256Fingerprint: String,
        override val message: String = "Untrusted TLS certificate from $host",
        override val recoveryHint: String = "Only trust self-signed certificates for servers you control."
    ) : StorageError(message, recoveryHint)

    data class ConnectionRefused(
        override val message: String,
        override val recoveryHint: String = "Verify the server address, port, and that the service is running."
    ) : StorageError(message, recoveryHint)

    data class Timeout(
        override val message: String,
        override val recoveryHint: String = "Check network stability, VPN status, or increase timeout in Settings."
    ) : StorageError(message, recoveryHint)

    data class NetworkUnavailable(
        override val message: String,
        override val recoveryHint: String = "Connect to Wi-Fi, mobile data, or your VPN and retry."
    ) : StorageError(message, recoveryHint)

    data class StorageFull(
        val requiredBytes: Long,
        val availableBytes: Long,
        override val message: String = "Insufficient storage space.",
        override val recoveryHint: String = "Free up space on the destination volume and retry."
    ) : StorageError(message, recoveryHint)

    data class FileSizeLimitExceeded(
        val limitBytes: Long,
        override val message: String = "File exceeds destination filesystem limit.",
        override val recoveryHint: String = "FAT32 volumes cannot store files larger than 4 GiB."
    ) : StorageError(message, recoveryHint)

    data class UnsupportedCapability(
        override val message: String,
        override val recoveryHint: String = "This storage provider does not support the requested operation."
    ) : StorageError(message, recoveryHint)

    data class ProtocolError(
        override val message: String,
        override val recoveryHint: String = "Review server compatibility and diagnostic logs."
    ) : StorageError(message, recoveryHint)

    data class Cancelled(
        override val message: String = "Operation cancelled.",
        override val recoveryHint: String = ""
    ) : StorageError(message, recoveryHint)

    data class IoError(
        override val message: String,
        override val recoveryHint: String = "Check storage availability and retry."
    ) : StorageError(message, recoveryHint)
}

sealed class StorageResult<out T> {
    data class Success<T>(val data: T) : StorageResult<T>()
    data class Failure(val error: StorageError) : StorageResult<Nothing>()

    inline fun <R> map(transform: (T) -> R): StorageResult<R> = when (this) {
        is Success -> Success(transform(data))
        is Failure -> this
    }

    fun getOrNull(): T? = (this as? Success)?.data
    fun errorOrNull(): StorageError? = (this as? Failure)?.error
}

@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentStyle: String = "sage",
    val compactDensity: Boolean = true,
    val defaultSortField: SortField = SortField.NAME,
    val defaultSortOrder: SortOrder = SortOrder.ASC,
    val defaultViewMode: ViewMode = ViewMode.COMPACT_LIST,
    val foldersFirst: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val thumbnailHighQuality: Boolean = true,
    val maxCacheMb: Int = 128,
    val networkTimeoutSeconds: Int = 20,
    val maxConcurrentTransfers: Int = 2,
    val wifiOnlyTransfers: Boolean = false,
    val autoReconnect: Boolean = true,
    val verifyTransferChecksum: Boolean = false,
    val trashRetentionDays: Int = 30,
    val biometricLockEnabled: Boolean = false,
    val diagnosticLoggingEnabled: Boolean = false,
    val defaultOpeningLocation: String = "hub"
)

@Immutable
data class DiscoveredService(
    val name: String,
    val host: String,
    val port: Int,
    val protocol: NetworkProtocol,
    val serviceType: String
)

@Immutable
data class FileProperties(
    val node: StorageNode,
    val storageLabel: String,
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val mediaDurationMs: Long? = null,
    val sha256: String? = null
)

@Immutable
data class BreadcrumbSegment(
    val label: String,
    val uri: String
)
