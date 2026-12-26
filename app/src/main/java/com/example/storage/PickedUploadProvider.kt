package com.example.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/** Source-only provider for persisted ACTION_OPEN_DOCUMENT selections. */
class PickedUploadProvider(private val context: Context) : StorageProvider {
    override val providerId = "picked-upload-documents"
    override val displayName = "Selected files"
    override val storageKind = StorageKind.SAF
    override val rootUri = "content://selected-files"
    override fun getCapabilities() = ProviderCapabilities(isReadOnly = true)
    private fun unsupported() = StorageResult.Failure(StorageError.UnsupportedCapability("Selected files are read-only."))
    override suspend fun list(uri: String, showHidden: Boolean, offset: Int, limit: Int): StorageResult<DirectoryPage> = unsupported()
    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        try {
            val u = Uri.parse(uri)
            val resolver = context.contentResolver
            val node = resolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni < 0 || si < 0 || c.isNull(ni) || c.isNull(si)) return@use null
                val name = c.getString(ni)
                val size = c.getLong(si)
                if (name.isBlank() || name == "." || name == ".." || name.startsWith(".rusk-") || name.any { it == '/' || it == '\\' || it.code < 32 || it in ":*?\"<>|" } || size < 0) return@use null
                val type = resolver.getType(u) ?: "application/octet-stream"
                if (type == "vnd.android.document/directory") return@use null
                val modified = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, u)?.lastModified() ?: 0L
                StorageNode(id = uri, uri = uri, parentUri = null, name = name, isDirectory = false,
                    sizeBytes = size, mimeType = type, modifiedAtMs = modified, providerId = providerId, storageKind = storageKind)
            }
            if (node == null) StorageResult.Failure(StorageError.IoError("File metadata unavailable or filename unsupported.")) else StorageResult.Success(node)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { StorageResult.Failure(StorageError.PermissionDenied("Selected file is no longer accessible.")) }
    }
    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> = withContext(Dispatchers.IO) {
        if (offsetBytes != 0L) return@withContext unsupported()
        try {
            val input = context.contentResolver.openInputStream(Uri.parse(uri))
            if (input == null) StorageResult.Failure(StorageError.NotFound("Selected file unavailable.")) else StorageResult.Success(input)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { StorageResult.Failure(StorageError.PermissionDenied("Select the file again to grant access.")) }
    }
    override suspend fun openWrite(uri: String, sizeHintBytes: Long, appendOffsetBytes: Long): StorageResult<OutputStream> = unsupported()
    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> = unsupported()
    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> = unsupported()
    override suspend fun rename(uri: String, newName: String): StorageResult<StorageNode> = unsupported()
    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> = unsupported()
    override suspend fun exists(uri: String): StorageResult<Boolean> = when (val result = stat(uri)) {
        is StorageResult.Success -> StorageResult.Success(true)
        is StorageResult.Failure -> result
    }
}
