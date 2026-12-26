package com.example.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import com.example.core.DirectoryPage
import com.example.core.PathUtils
import com.example.core.ProviderCapabilities
import com.example.core.StorageCapacity
import com.example.core.StorageError
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.core.StorageProvider
import com.example.core.StorageResult
import com.example.core.StorageVolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermissions

class LocalStorageProvider(
    override val providerId: String = "local",
    override val displayName: String = "Internal Storage",
    override val rootUri: String = Environment.getExternalStorageDirectory().absolutePath,
    override val storageKind: StorageKind = StorageKind.LOCAL
) : StorageProvider {

    override fun getCapabilities(): ProviderCapabilities = ProviderCapabilities(
        supportsAtomicRename = true,
        supportsResume = true,
        supportsRandomAccess = true,
        supportsServerCopy = false,
        supportsServerMove = true,
        supportsTrash = true,
        supportsChecksums = true,
        supportsShareEnumeration = false,
        isEncrypted = false,
        isReadOnly = false,
        maxFileSizeBytes = null
    )

    override suspend fun list(
        uri: String,
        showHidden: Boolean,
        offset: Int,
        limit: Int
    ): StorageResult<DirectoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(uri)
            if (!dir.exists()) return@withContext StorageResult.Failure(StorageError.NotFound("Folder not found: $uri"))
            if (!dir.isDirectory) return@withContext StorageResult.Failure(StorageError.IoError("Not a directory: $uri"))
            if (!dir.canRead()) {
                return@withContext StorageResult.Failure(
                    StorageError.PermissionDenied(
                        "Cannot read ${dir.name}",
                        "Grant All Files Access or select this folder via the system picker."
                    )
                )
            }
            val files = dir.listFiles()
                ?: return@withContext StorageResult.Failure(
                    StorageError.PermissionDenied(
                        "Access denied to ${dir.name}",
                        "Android restricts this directory. Grant All Files Access or pick an authorized folder."
                    )
                )
            val filtered = files.filter { it.name != ".rusk-trash-v1" && (showHidden || !it.name.startsWith(".")) }
            val start = offset.coerceIn(0, filtered.size)
            val end = (start + limit).coerceIn(start, filtered.size)
            val nodes = filtered.subList(start, end).map { toNode(it) }
            StorageResult.Success(
                DirectoryPage(
                    items = nodes,
                    hasMore = end < filtered.size,
                    totalHint = filtered.size
                )
            )
        }.getOrElse { ex ->
            StorageResult.Failure(mapException(ex, uri))
        }
    }

    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(uri)
            if (!file.exists()) return@withContext StorageResult.Failure(StorageError.NotFound("Not found: $uri"))
            StorageResult.Success(toNode(file))
        }.getOrElse { StorageResult.Failure(mapException(it, uri)) }
    }

    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(uri)
                if (!file.exists()) return@withContext StorageResult.Failure(StorageError.NotFound("File not found: $uri"))
                if (offsetBytes > 0L) {
                    val raf = RandomAccessFile(file, "r")
                    raf.seek(offsetBytes)
                    val stream = object : InputStream() {
                        override fun read(): Int = raf.read()
                        override fun read(b: ByteArray, off: Int, len: Int): Int = raf.read(b, off, len)
                        override fun close() = raf.close()
                    }
                    StorageResult.Success<InputStream>(stream)
                } else {
                    StorageResult.Success<InputStream>(FileInputStream(file))
                }
            }.getOrElse { StorageResult.Failure(mapException(it, uri)) }
        }

    override suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long,
        appendOffsetBytes: Long
    ): StorageResult<OutputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(uri)
            target.parentFile?.mkdirs()
            val stream: OutputStream = if (appendOffsetBytes > 0L && target.exists()) {
                val raf = RandomAccessFile(target, "rw")
                raf.seek(appendOffsetBytes)
                object : OutputStream() {
                    override fun write(b: Int) = raf.write(b)
                    override fun write(b: ByteArray, off: Int, len: Int) = raf.write(b, off, len)
                    override fun flush() = raf.fd.sync()
                    override fun close() {
                        runCatching { raf.fd.sync() }
                        raf.close()
                    }
                }
            } else {
                object : FileOutputStream(target, false) {
                    override fun flush() { super.flush(); fd.sync() }
                }
            }
            StorageResult.Success(stream)
        }.getOrElse { StorageResult.Failure(mapException(it, uri)) }
    }

    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = name.trim()
                if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean == "." || clean == "..") {
                    return@withContext StorageResult.Failure(StorageError.IoError("Invalid folder name: $name"))
                }
                val dir = File(parentUri, clean)
                if (dir.exists()) return@withContext StorageResult.Failure(StorageError.AlreadyExists("'$clean' already exists."))
                if (!dir.mkdirs()) return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to create folder '$clean'."))
                StorageResult.Success(toNode(dir))
            }.getOrElse { StorageResult.Failure(mapException(it, parentUri)) }
        }

    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = name.trim()
                if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean == "." || clean == "..") {
                    return@withContext StorageResult.Failure(StorageError.IoError("Invalid file name: $name"))
                }
                val file = File(parentUri, clean)
                if (file.exists()) return@withContext StorageResult.Failure(StorageError.AlreadyExists("'$clean' already exists."))
                if (!file.createNewFile()) return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to create file '$clean'."))
                StorageResult.Success(toNode(file))
            }.getOrElse { StorageResult.Failure(mapException(it, parentUri)) }
        }

    override suspend fun rename(uri: String, newName: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = newName.trim()
                if (clean.isEmpty() || clean.contains('/') || clean.contains('\\')) {
                    return@withContext StorageResult.Failure(StorageError.IoError("Invalid name: $newName"))
                }
                val src = File(uri)
                if (!src.exists()) return@withContext StorageResult.Failure(StorageError.NotFound("Item not found: $uri"))
                val parent = src.parentFile ?: return@withContext StorageResult.Failure(StorageError.IoError("Cannot rename root."))
                val dst = File(parent, clean)
                if (dst.exists() && dst.absolutePath != src.absolutePath) {
                    return@withContext StorageResult.Failure(StorageError.AlreadyExists("'$clean' already exists."))
                }
                if (!src.renameTo(dst)) return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to rename '${src.name}'."))
                StorageResult.Success(toNode(dst))
            }.getOrElse { StorageResult.Failure(mapException(it, uri)) }
        }

    override suspend fun move(
        sourceUri: String,
        destinationParentUri: String,
        targetName: String
    ): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(sourceUri)
            val dst = File(destinationParentUri, targetName)
            if (!src.exists()) return@withContext StorageResult.Failure(StorageError.NotFound("Source not found."))
            if (dst.exists()) return@withContext StorageResult.Failure(StorageError.AlreadyExists("'$targetName' already exists."))
            if (src.renameTo(dst)) {
                StorageResult.Success(toNode(dst))
            } else {
                StorageResult.Failure(StorageError.UnsupportedCapability("Cross-volume move requires transfer engine."))
            }
        }.getOrElse { StorageResult.Failure(mapException(it, sourceUri)) }
    }

    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(uri)
                if (!target.exists()) return@withContext StorageResult.Success(Unit)
                val deleted = if (recursive && target.isDirectory) target.deleteRecursively() else target.delete()
                if (!deleted) StorageResult.Failure(StorageError.PermissionDenied("Could not delete '${target.name}'."))
                else StorageResult.Success(Unit)
            }.getOrElse { StorageResult.Failure(mapException(it, uri)) }
        }

    override suspend fun exists(uri: String): StorageResult<Boolean> = withContext(Dispatchers.IO) {
        StorageResult.Success(File(uri).exists())
    }

    override suspend fun getCapacity(uri: String): StorageResult<StorageCapacity?> =
        withContext(Dispatchers.IO) {
            StorageResult.Success(queryCapacity(uri))
        }

    private fun toNode(file: File): StorageNode {
        val isDir = file.isDirectory
        val isSymlink = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
        } else {
            false
        }
        val createdMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                attrs.creationTime().toMillis().takeIf { it > 0L }
            }.getOrNull()
        } else {
            null
        }
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val attrs = Files.readAttributes(file.toPath(), PosixFileAttributes::class.java)
                PosixFilePermissions.toString(attrs.permissions())
            }.getOrNull()
        } else {
            buildString {
                append(if (file.canRead()) "r" else "-")
                append(if (file.canWrite()) "w" else "-")
                append(if (file.canExecute()) "x" else "-")
            }
        }
        val children = if (isDir) runCatching { file.list()?.size }.getOrNull() else null
        return StorageNode(
            id = file.absolutePath,
            uri = file.absolutePath,
            parentUri = file.parentFile?.absolutePath,
            name = file.name.ifEmpty { "/" },
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else file.length(),
            mimeType = PathUtils.guessMimeType(file.name, isDir),
            createdAtMs = createdMs,
            modifiedAtMs = file.lastModified(),
            permissions = perms,
            isHidden = file.isHidden || file.name.startsWith("."),
            isSymlink = isSymlink,
            providerId = providerId,
            storageKind = storageKind,
            childCount = children
        )
    }

    private fun mapException(ex: Throwable, uri: String): StorageError = when (ex) {
        is SecurityException -> StorageError.PermissionDenied(ex.message ?: "Permission denied for $uri")
        is java.io.FileNotFoundException -> StorageError.NotFound(ex.message ?: "Not found: $uri")
        else -> StorageError.IoError(ex.message ?: "I/O error accessing $uri")
    }

    companion object {
        fun queryCapacity(path: String): StorageCapacity? = runCatching {
            val target = File(path).let { if (it.exists()) it else Environment.getExternalStorageDirectory() }
            val stat = StatFs(target.absolutePath)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            StorageCapacity(totalBytes = total, usedBytes = (total - avail).coerceAtLeast(0L), availableBytes = avail)
        }.getOrNull()

        fun detectVolumes(context: Context): List<StorageVolumeInfo> {
            val result = mutableListOf<StorageVolumeInfo>()
            val primaryPath = Environment.getExternalStorageDirectory().absolutePath
            result.add(
                StorageVolumeInfo(
                    id = "primary",
                    label = "Internal Storage",
                    path = primaryPath,
                    isRemovable = false,
                    isPrimary = true,
                    capacity = queryCapacity(primaryPath)
                )
            )
            val storageManager = context.getSystemService(StorageManager::class.java)
            if (storageManager != null) {
                runCatching {
                    for (vol in storageManager.storageVolumes) {
                        if (vol.isPrimary) continue
                        val volPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            vol.directory?.absolutePath
                        } else {
                            val uuid = vol.uuid
                            if (!uuid.isNullOrBlank()) "/storage/$uuid" else null
                        }
                        if (!volPath.isNullOrBlank() && File(volPath).exists()) {
                            result.add(
                                StorageVolumeInfo(
                                    id = vol.uuid ?: volPath,
                                    label = vol.getDescription(context)?.takeIf { it.isNotBlank() }
                                        ?: if (vol.isRemovable) "Removable Storage" else "Secondary Storage",
                                    path = volPath,
                                    isRemovable = vol.isRemovable,
                                    isPrimary = false,
                                    capacity = queryCapacity(volPath)
                                )
                            )
                        }
                    }
                }
            }
            return result
        }
    }
}
