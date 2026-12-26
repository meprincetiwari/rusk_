package com.example.core

import java.io.InputStream
import java.io.OutputStream

/**
 * Unified virtual filesystem contract shared by local volumes, removable storage,
 * SAF document trees, SMB 2/3, SFTP, WebDAV, and FTP/FTPS providers.
 */
interface StorageProvider {
    val providerId: String
    val displayName: String
    val storageKind: StorageKind
    val rootUri: String

    fun getCapabilities(): ProviderCapabilities

    suspend fun list(
        uri: String,
        showHidden: Boolean = false,
        offset: Int = 0,
        limit: Int = 500
    ): StorageResult<DirectoryPage>

    suspend fun stat(uri: String): StorageResult<StorageNode>

    suspend fun openRead(
        uri: String,
        offsetBytes: Long = 0L
    ): StorageResult<InputStream>

    suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long = -1L,
        appendOffsetBytes: Long = 0L
    ): StorageResult<OutputStream>

    suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode>

    suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode>

    suspend fun rename(uri: String, newName: String): StorageResult<StorageNode>

    suspend fun copy(sourceUri: String, destinationParentUri: String, targetName: String): StorageResult<StorageNode> =
        StorageResult.Failure(
            StorageError.UnsupportedCapability("Server-side copy is not supported by $displayName.")
        )

    suspend fun move(sourceUri: String, destinationParentUri: String, targetName: String): StorageResult<StorageNode> =
        StorageResult.Failure(
            StorageError.UnsupportedCapability("Server-side move is not supported by $displayName.")
        )

    suspend fun delete(uri: String, recursive: Boolean = true): StorageResult<Unit>

    suspend fun exists(uri: String): StorageResult<Boolean>

    suspend fun getCapacity(uri: String = rootUri): StorageResult<StorageCapacity?> =
        StorageResult.Success(null)

    suspend fun testConnection(): StorageResult<String> = StorageResult.Success("Ready")

    suspend fun listShares(): StorageResult<List<String>> = StorageResult.Success(emptyList())

    suspend fun close() {}
}
