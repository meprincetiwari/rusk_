package com.example.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.core.AuthMethod
import com.example.core.NetworkProtocol
import com.example.core.TransferOperation
import com.example.core.TransferStatus

@Entity(tableName = "network_connections")
data class NetworkConnectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String = NetworkProtocol.SMB.name,
    val host: String,
    val port: Int,
    val shareName: String = "",
    val rootPath: String = "/",
    val authMethod: String = AuthMethod.PASSWORD.name,
    val username: String = "",
    val domain: String = "",
    val saveCredentials: Boolean = true,
    val pinnedTlsFingerprint: String? = null,
    val requireEncryption: Boolean = false,
    val allowUnencryptedWarningAccepted: Boolean = false,
    val lastConnectedAtMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "ssh_host_keys")
data class HostKeyEntity(
    @PrimaryKey val hostPort: String, // "host:port"
    val keyType: String,
    val fingerprintSha256: String,
    val trustedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "transfer_tasks")
data class TransferTaskEntity(
    @PrimaryKey val id: String,
    val operation: String = TransferOperation.COPY.name,
    val sourceUri: String,
    val destinationUri: String,
    val displayName: String,
    val sourceProviderId: String,
    val destinationProviderId: String,
    val totalBytes: Long = 0L,
    val transferredBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: String = TransferStatus.QUEUED.name,
    val conflictPolicy: String = "KEEP_BOTH",
    val verifyChecksum: Boolean = false,
    val expectedSha256: String? = null,
    val verifiedSha256: String? = null,
    val retryCount: Int = 0,
    val errorMessage: String? = null,
    val isDirectory: Boolean = false,
    val fileCount: Int = 1,
    val completedFileCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "trash_entries")
data class TrashEntryEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val originalPath: String,
    val trashPath: String,
    val providerId: String = "local",
    val isDirectory: Boolean = false,
    val sizeBytes: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val deletedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val uri: String,
    val label: String,
    val providerId: String,
    val isDirectory: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_entries")
data class RecentEntryEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val parentUri: String,
    val providerId: String,
    val sizeBytes: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val accessedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "saf_grants")
data class SafGrantEntity(
    @PrimaryKey val treeUri: String,
    val label: String,
    val grantedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "location_preferences")
data class LocationPreferenceEntity(
    @PrimaryKey val locationKey: String,
    val sortField: String,
    val sortOrder: String,
    val viewMode: String,
    val showHidden: Boolean
)

@Entity(tableName = "file_index")
data class FileIndexEntity(
    @PrimaryKey val path: String,
    val name: String,
    val nameLower: String,
    val extension: String,
    val sizeBytes: Long,
    val modifiedAtMs: Long,
    val isDirectory: Boolean,
    val mimeType: String,
    val indexedAtMs: Long = System.currentTimeMillis()
)
