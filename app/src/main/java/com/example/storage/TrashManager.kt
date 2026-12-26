package com.example.storage

import android.content.Context
import com.example.core.PathUtils
import com.example.core.StorageError
import com.example.core.StorageNode
import com.example.core.StorageResult
import com.example.database.RuskDao
import com.example.database.TrashEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * RUSK-managed Trash for local storage. Stores trashed items in a private sibling directory
 * (or app-managed trash directory when cross-volume) with original path and timestamp metadata.
 */
class TrashManager(
    context: Context,
    private val dao: RuskDao
) {
    private val trashRoot: File = File(context.filesDir, "rusk_trash").apply { mkdirs() }

    suspend fun moveToTrash(node: StorageNode): StorageResult<TrashEntryEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(node.uri)
                if (!src.exists()) {
                    return@withContext StorageResult.Failure(StorageError.NotFound("Item no longer exists."))
                }
                val id = UUID.randomUUID().toString()
                val dst = File(trashRoot, "${id}_${src.name}")
                val moved = src.renameTo(dst) || run {
                    val copied = if (src.isDirectory) {
                        src.copyRecursively(dst, overwrite = true)
                    } else {
                        src.copyTo(dst, overwrite = true)
                        true
                    }
                    if (copied) {
                        if (src.isDirectory) src.deleteRecursively() else src.delete()
                    }
                    copied
                }
                if (!moved) {
                    return@withContext StorageResult.Failure(
                        StorageError.PermissionDenied("Unable to move '${node.name}' to Trash.")
                    )
                }
                val size = if (dst.isDirectory) dst.walkTopDown().filter { it.isFile }.sumOf { it.length() } else dst.length()
                val entry = TrashEntryEntity(
                    id = id,
                    displayName = node.name,
                    originalPath = node.uri,
                    trashPath = dst.absolutePath,
                    providerId = node.providerId,
                    isDirectory = node.isDirectory,
                    sizeBytes = size,
                    mimeType = node.mimeType,
                    deletedAtMs = System.currentTimeMillis()
                )
                dao.upsertTrashEntry(entry)
                StorageResult.Success(entry)
            }.getOrElse {
                StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to move item to Trash."))
            }
        }

    suspend fun restore(entry: TrashEntryEntity, targetFolderOverride: String? = null): StorageResult<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(entry.trashPath)
                if (!src.exists()) {
                    dao.deleteTrashEntry(entry.id)
                    return@withContext StorageResult.Failure(StorageError.NotFound("Trashed file is no longer on disk."))
                }
                val originalFile = File(entry.originalPath)
                val destDir = targetFolderOverride?.let { File(it) } ?: originalFile.parentFile ?: trashRoot
                destDir.mkdirs()
                val safeName = PathUtils.generateKeepBothName(entry.displayName) { File(destDir, it).exists() }
                val dst = File(destDir, safeName)
                val restored = src.renameTo(dst) || run {
                    val copied = if (src.isDirectory) src.copyRecursively(dst, overwrite = true) else {
                        src.copyTo(dst, overwrite = true)
                        true
                    }
                    if (copied) {
                        if (src.isDirectory) src.deleteRecursively() else src.delete()
                    }
                    copied
                }
                if (!restored) {
                    return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to restore '${entry.displayName}'."))
                }
                dao.deleteTrashEntry(entry.id)
                StorageResult.Success(dst.absolutePath)
            }.getOrElse {
                StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to restore item."))
            }
        }

    suspend fun permanentlyDelete(entry: TrashEntryEntity): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(entry.trashPath)
                if (target.exists()) {
                    if (target.isDirectory) target.deleteRecursively() else target.delete()
                }
                dao.deleteTrashEntry(entry.id)
                StorageResult.Success(Unit)
            }.getOrElse {
                StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to permanently delete item."))
            }
        }

    suspend fun emptyTrash(): StorageResult<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            trashRoot.listFiles()?.forEach { f ->
                if (f.isDirectory) f.deleteRecursively() else f.delete()
            }
            dao.clearTrashEntries()
            StorageResult.Success(Unit)
        }.getOrElse {
            StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to empty Trash."))
        }
    }

    suspend fun purgeExpired(retentionDays: Int) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (retentionDays.coerceAtLeast(1) * 86_400_000L)
        val expired = dao.getExpiredTrash(cutoff)
        for (entry in expired) {
            permanentlyDelete(entry)
        }
    }
}
