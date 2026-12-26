package com.example.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.core.DirectoryPage
import com.example.core.PathUtils
import com.example.core.ProviderCapabilities
import com.example.core.StorageError
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.core.StorageProvider
import com.example.core.StorageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Storage Access Framework (SAF) provider for user-authorized document trees
 * (e.g., SD cards, USB drives, or scoped folders when All Files Access is not granted).
 */
class SafStorageProvider(
    private val context: Context,
    override val providerId: String,
    override val displayName: String,
    override val rootUri: String
) : StorageProvider {

    override val storageKind: StorageKind = StorageKind.SAF

    override fun getCapabilities(): ProviderCapabilities = ProviderCapabilities(
        supportsAtomicRename = false,
        supportsResume = false,
        supportsRandomAccess = false,
        supportsServerCopy = false,
        supportsServerMove = false,
        supportsTrash = false,
        supportsChecksums = true,
        isEncrypted = false,
        isReadOnly = false
    )

    private fun resolveDocument(uriString: String): DocumentFile? {
        val uri = Uri.parse(uriString)
        return DocumentFile.fromSingleUri(context, uri)
            ?.takeIf { it.exists() }
            ?: DocumentFile.fromTreeUri(context, uri)?.takeIf { it.exists() }
    }

    override suspend fun list(
        uri: String,
        showHidden: Boolean,
        offset: Int,
        limit: Int
    ): StorageResult<DirectoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = DocumentFile.fromTreeUri(context, Uri.parse(uri))
                ?: return@withContext StorageResult.Failure(StorageError.NotFound("Document folder not accessible."))
            val all = dir.listFiles()
                .filter { showHidden || !(it.name ?: "").startsWith(".") }
            val start = offset.coerceIn(0, all.size)
            val end = (start + limit).coerceIn(start, all.size)
            val items = all.subList(start, end).map { doc ->
                val name = doc.name ?: "Unnamed"
                val isDir = doc.isDirectory
                StorageNode(
                    id = doc.uri.toString(),
                    uri = doc.uri.toString(),
                    parentUri = uri,
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else doc.length(),
                    mimeType = doc.type ?: PathUtils.guessMimeType(name, isDir),
                    modifiedAtMs = doc.lastModified(),
                    isHidden = name.startsWith("."),
                    providerId = providerId,
                    storageKind = StorageKind.SAF
                )
            }
            StorageResult.Success(DirectoryPage(items, hasMore = end < all.size, totalHint = all.size))
        }.getOrElse { StorageResult.Failure(StorageError.PermissionDenied(it.message ?: "SAF access denied.")) }
    }

    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        val doc = resolveDocument(uri)
            ?: return@withContext StorageResult.Failure(StorageError.NotFound("Document not found."))
        val name = doc.name ?: "Unnamed"
        StorageResult.Success(
            StorageNode(
                id = doc.uri.toString(),
                uri = doc.uri.toString(),
                parentUri = doc.parentFile?.uri?.toString(),
                name = name,
                isDirectory = doc.isDirectory,
                sizeBytes = if (doc.isDirectory) 0L else doc.length(),
                mimeType = doc.type ?: PathUtils.guessMimeType(name, doc.isDirectory),
                modifiedAtMs = doc.lastModified(),
                providerId = providerId,
                storageKind = StorageKind.SAF
            )
        )
    }

    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stream = context.contentResolver.openInputStream(Uri.parse(uri))
                    ?: return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to open stream."))
                if (offsetBytes > 0L) stream.skip(offsetBytes)
                StorageResult.Success(stream)
            }.getOrElse { StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to read document.")) }
        }

    override suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long,
        appendOffsetBytes: Long
    ): StorageResult<OutputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val mode = if (appendOffsetBytes > 0L) "wa" else "wt"
            val stream = context.contentResolver.openOutputStream(Uri.parse(uri), mode)
                ?: return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to open output stream."))
            StorageResult.Success(stream)
        }.getOrElse { StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to write document.")) }
    }

    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            val parent = DocumentFile.fromTreeUri(context, Uri.parse(parentUri))
                ?: return@withContext StorageResult.Failure(StorageError.PermissionDenied("Parent folder unavailable."))
            val created = parent.createDirectory(name)
                ?: return@withContext StorageResult.Failure(StorageError.IoError("Failed to create folder '$name'."))
            stat(created.uri.toString())
        }

    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            val parent = DocumentFile.fromTreeUri(context, Uri.parse(parentUri))
                ?: return@withContext StorageResult.Failure(StorageError.PermissionDenied("Parent folder unavailable."))
            val created = parent.createFile(PathUtils.guessMimeType(name, false), name)
                ?: return@withContext StorageResult.Failure(StorageError.IoError("Failed to create file '$name'."))
            stat(created.uri.toString())
        }

    override suspend fun rename(uri: String, newName: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            val doc = resolveDocument(uri)
                ?: return@withContext StorageResult.Failure(StorageError.NotFound("Document not found."))
            if (!doc.renameTo(newName)) {
                return@withContext StorageResult.Failure(StorageError.IoError("Unable to rename to '$newName'."))
            }
            stat(doc.uri.toString())
        }

    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            val doc = resolveDocument(uri) ?: return@withContext StorageResult.Success(Unit)
            if (doc.delete()) StorageResult.Success(Unit)
            else StorageResult.Failure(StorageError.PermissionDenied("Unable to delete '${doc.name}'."))
        }

    override suspend fun exists(uri: String): StorageResult<Boolean> = withContext(Dispatchers.IO) {
        StorageResult.Success(resolveDocument(uri)?.exists() == true)
    }
}
