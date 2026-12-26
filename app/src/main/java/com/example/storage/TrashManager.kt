package com.example.storage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import java.io.FileOutputStream
import com.example.core.RustCoreBridge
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
    // App-specific external storage is often on the same shared volume; old entries retain their original paths.
    private val sharedTrashRoot = context.getExternalFilesDir(null)?.let { File(it, "rusk_trash") }
    private fun destinationRoot(src: File): File {
        val primary = android.os.Environment.getExternalStorageDirectory()
        // Stay in the shared filesystem namespace: Android/data and private storage
        // can be different mount points even when backed by the same physical disk.
        if (src.absolutePath.startsWith(primary.absolutePath.trimEnd('/') + "/")) {
            val dir = File(primary, ".rusk-trash-v1")
            if ((dir.isDirectory || dir.mkdir()) &&
                runCatching { android.system.OsConstants.S_ISDIR(android.system.Os.lstat(dir.absolutePath).st_mode) }.getOrDefault(false) &&
                dir.canWrite()) {
                val marker = File(dir, ".nomedia")
                if (runCatching { marker.isFile || marker.createNewFile() }.getOrDefault(false)) return dir
            }
        }
        return sharedTrashRoot?.takeIf { (it.isDirectory || it.mkdirs()) && it.canWrite() } ?: trashRoot
    }

    // Hash the input as it is copied, not by rereading the entire source afterward.
    private suspend fun verifiedCopy(src: File, partial: File) {
        val size = src.length(); val modified = src.lastModified()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(512 * 1024)
        src.inputStream().use { input -> FileOutputStream(partial).use { output ->
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val n = input.read(buffer); if (n < 0) break
                if (n > 0) { output.write(buffer, 0, n); digest.update(buffer, 0, n) }
            }
            output.fd.sync()
        } }
        val actual = java.security.MessageDigest.getInstance("SHA-256")
        partial.inputStream().use { input ->
            while (true) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val n = input.read(buffer); if (n < 0) break
                if (n > 0) actual.update(buffer, 0, n)
            }
        }
        if (partial.length() != size || src.length() != size || src.lastModified() != modified ||
            !digest.digest().contentEquals(actual.digest()))
            throw java.io.IOException("File changed or verification failed. Original retained.")
    }

    suspend fun moveToTrash(node: StorageNode): StorageResult<TrashEntryEntity> = withContext(Dispatchers.IO) {
        val src = File(node.uri)
        if (!src.exists()) return@withContext StorageResult.Failure(StorageError.NotFound("Item no longer exists."))
        val id = UUID.randomUUID().toString()
        val dst = File(destinationRoot(src), "${id}_${src.name}")
        val entry = TrashEntryEntity(id = id, displayName = node.name, originalPath = src.absolutePath,
            trashPath = dst.absolutePath, providerId = node.providerId, isDirectory = src.isDirectory,
            sizeBytes = if (src.isDirectory) node.sizeBytes else src.length(), mimeType = node.mimeType,
            deletedAtMs = System.currentTimeMillis())
        val partial = File(dst.parentFile, "${id}.partial")
        var recorded = false
        try {
            // Journal first. If process death occurs, the original or a tracked trash entry remains.
            dao.upsertTrashEntry(entry)
            recorded = true
            if (src.renameTo(dst)) {
                if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.trash", "Move completed by rename")
                return@withContext StorageResult.Success(entry)
            }
            if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.trash", "Move requires verified copy")
            // Do not recursively copy and delete a directory on a cross-volume failure.
            if (src.isDirectory) throw java.io.IOException("Folder cannot be moved safely to Trash on this volume. It has not been deleted.")
            dao.deleteTrashEntry(id)
            recorded = false
            val length = src.length()
            verifiedCopy(src, partial)
            if (!partial.renameTo(dst)) throw java.io.IOException("Cannot finalize Trash copy")
            dao.upsertTrashEntry(entry.copy(sizeBytes = length))
            recorded = true
            if (!src.delete()) throw java.io.IOException("Could not remove original; original retained.")
            StorageResult.Success(entry)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // Never delete the recovery copy if the original no longer exists.
            if (src.exists()) {
                partial.delete()
                if (!dst.exists() || dst.delete()) { if (recorded) runCatching { dao.deleteTrashEntry(id) } }
            }
            StorageResult.Failure(StorageError.IoError(e.message ?: "Failed to move item to Trash."))
        }
    }

    suspend fun restore(entry: TrashEntryEntity, targetFolderOverride: String? = null): StorageResult<String> =
        withContext(Dispatchers.IO) {
            val src = File(entry.trashPath)
            if (!src.exists()) {
                dao.deleteTrashEntry(entry.id)
                return@withContext StorageResult.Failure(StorageError.NotFound("Trashed file is no longer on disk."))
            }
            val original = File(entry.originalPath)
            val destDir = targetFolderOverride?.let { File(it) } ?: original.parentFile ?: trashRoot
            if (!destDir.exists() && !destDir.mkdirs()) return@withContext StorageResult.Failure(StorageError.IoError("Cannot create restore folder"))
            val name = if (File(destDir, entry.displayName).exists())
                PathUtils.generateKeepBothName(entry.displayName) { File(destDir, it).exists() } else entry.displayName
            val dst = File(destDir, name)
            val partial = File(destDir, ".rusk-restore-${UUID.randomUUID()}.partial")
            try {
                if (dst.exists()) throw java.io.IOException("Destination already exists")
                // For files, reserve a new destination without replacing an existing file.
                if (src.isDirectory) {
                    if (!src.renameTo(dst)) throw java.io.IOException("Cannot safely restore folder across volumes. Trash copy retained.")
                } else {
                    // Reserve the destination; rename only over our own newly created empty file.
                    if (!dst.createNewFile()) throw java.io.IOException("Destination already exists")
                    if (src.renameTo(dst)) {
                        if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.trash", "Restore completed by rename")
                        dao.deleteTrashEntry(entry.id)
                        return@withContext StorageResult.Success(dst.absolutePath)
                    }
                    if (!dst.delete()) throw java.io.IOException("Cannot remove restore reservation")
                    if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.trash", "Restore requires verified copy")
                    verifiedCopy(src, partial)
                    if (!dst.createNewFile()) throw java.io.IOException("Destination already exists")
                    if (!partial.renameTo(dst)) { dst.delete(); throw java.io.IOException("Cannot finalize restore") }
                    if (!src.delete()) throw java.io.IOException("Restored file is valid but Trash copy could not be removed")
                }
                dao.deleteTrashEntry(entry.id)
                StorageResult.Success(dst.absolutePath)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                partial.delete()
                StorageResult.Failure(StorageError.IoError(e.message ?: "Failed to restore item."))
            }
        }

    suspend fun permanentlyDelete(entry: TrashEntryEntity): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(entry.trashPath)
                if (target.exists()) {
                    val deleted = if (target.isDirectory) target.deleteRecursively() else target.delete()
                    if (!deleted) throw java.io.IOException("Unable to delete trash item")
                }
                dao.deleteTrashEntry(entry.id)
                StorageResult.Success(Unit)
            }.getOrElse {
                StorageResult.Failure(StorageError.IoError(it.message ?: "Failed to permanently delete item."))
            }
        }

    suspend fun emptyTrash(): StorageResult<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = dao.getExpiredTrash(Long.MAX_VALUE)
            var failed = false
            for (entry in entries) if (permanentlyDelete(entry) is StorageResult.Failure) failed = true
            if (failed) StorageResult.Failure(StorageError.IoError("Some Trash items could not be deleted")) else StorageResult.Success(Unit)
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
