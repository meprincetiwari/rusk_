package com.example.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.ConflictPolicy
import com.example.core.PathUtils
import com.example.core.RustCoreBridge
import com.example.core.StorageError
import com.example.core.StorageKind
import com.example.core.StorageProvider
import com.example.core.StorageResult
import com.example.core.TransferOperation
import com.example.core.TransferStatus
import com.example.database.RuskDao
import com.example.database.TransferTaskEntity
import com.example.security.DiagnosticLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Integrity-first unified transfer engine supporting the 10-state transfer lifecycle:
 * Queued, Connecting, Running, Paused, Reconnecting, Verifying, Completed, Failed, Cancelled, Interrupted.
 */
class TransferEngine(
    private val context: Context,
    private val dao: RuskDao,
    private val providerResolver: suspend (String) -> StorageProvider?
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val concurrencySemaphore = Semaphore(1)

    val transfers: Flow<List<TransferTaskEntity>> = dao.observeTransfers()

    suspend fun recoverInterruptedOnStartup() {
        val active = dao.getActiveOrQueuedTransfers()
        for (task in active) {
            dao.upsertTransfer(
                task.copy(
                    status = TransferStatus.INTERRUPTED.name,
                    speedBytesPerSec = 0L,
                    errorMessage = "Interrupted when app stopped. Tap Retry to continue safely.",
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun updateConcurrency(maxConcurrent: Int) {
        // Serial transfers until destination reservation and parallel commit are verified.
    }

    suspend fun enqueue(
        operation: TransferOperation,
        sourceUri: String,
        sourceProviderId: String,
        destinationParentUri: String,
        destinationProviderId: String,
        displayName: String,
        totalBytes: Long,
        isDirectory: Boolean = false,
        conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_BOTH,
        verifyChecksum: Boolean = false,
        wifiOnly: Boolean = false
    ): TransferTaskEntity {
        val id = UUID.randomUUID().toString()
        val destUri = if (destinationParentUri.startsWith("smb://") ||
            destinationParentUri.startsWith("sftp://") ||
            destinationParentUri.startsWith("webdav://") ||
            destinationParentUri.startsWith("ftp://") ||
            destinationParentUri.startsWith("ftps://")
        ) {
            val base = destinationParentUri.trimEnd('/')
            "$base/$displayName"
        } else {
            File(destinationParentUri, displayName).absolutePath
        }

        val task = TransferTaskEntity(
            id = id,
            operation = operation.name,
            sourceUri = sourceUri,
            destinationUri = destUri,
            displayName = displayName,
            sourceProviderId = sourceProviderId,
            destinationProviderId = destinationProviderId,
            totalBytes = totalBytes,
            status = TransferStatus.QUEUED.name,
            conflictPolicy = conflictPolicy.name,
            verifyChecksum = verifyChecksum,
            isDirectory = isDirectory
        )
        dao.upsertTransfer(task)
        launchTask(task, wifiOnly)
        return task
    }

    fun pause(taskId: String) {
        pauseFlags[taskId]?.set(true)
    }

    fun cancel(taskId: String) {
        pauseFlags[taskId]?.set(false)
        jobs[taskId]?.cancel()
        scope.launch {
            val current = dao.getTransfer(taskId) ?: return@launch
            dao.upsertTransfer(
                current.copy(
                    status = TransferStatus.CANCELLED.name,
                    speedBytesPerSec = 0L,
                    errorMessage = "Cancelled by user.",
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            updateForegroundNotification()
        }
    }

    fun retry(taskId: String, wifiOnly: Boolean = false) {
        scope.launch {
            if (jobs[taskId]?.isActive == true) return@launch
            val current = dao.getTransfer(taskId) ?: return@launch
            val reset = current.copy(
                status = TransferStatus.QUEUED.name,
                transferredBytes = 0L,
                completedFileCount = 0,
                errorMessage = null,
                speedBytesPerSec = 0L,
                updatedAtMs = System.currentTimeMillis()
            )
            dao.upsertTransfer(reset)
            launchTask(reset, wifiOnly)
        }
    }

    fun remove(taskId: String) {
        jobs[taskId]?.cancel()
        scope.launch { dao.deleteTransfer(taskId) }
    }

    fun clearFinished() {
        scope.launch { dao.clearFinishedTransfers() }
    }

    private fun launchTask(task: TransferTaskEntity, wifiOnly: Boolean) {
        val paused = AtomicBoolean(false)
        pauseFlags[task.id] = paused
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                concurrencySemaphore.withPermit { executeTask(task, paused, wifiOnly) }
            } finally {
                jobs.remove(task.id)
                pauseFlags.remove(task.id)
                withContext(NonCancellable) { updateForegroundNotification() }
            }
        }
        jobs[task.id] = job
        job.start()
    }

    private class Paused : Exception()
    private class Skipped : Exception()
    private fun <T> requireSuccess(result: StorageResult<T>): T = when (result) {
        is StorageResult.Success -> result.data
        is StorageResult.Failure -> throw java.io.IOException(result.error.message)
    }
    private fun child(parent: String, name: String): String {
        require(name.isNotBlank() && name != "." && name != ".." && !name.contains('/') && !name.contains('\\')) { "Invalid file name" }
        return parent.trimEnd('/') + "/" + name
    }
    private suspend fun exists(provider: StorageProvider, uri: String): Boolean = requireSuccess(provider.exists(uri))
    private suspend fun uniqueName(provider: StorageProvider, parent: String, name: String): String {
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        for (i in 1..10000) {
            val candidate = "$stem ($i)$ext"
            if (!exists(provider, child(parent, candidate))) return candidate
        }
        throw java.io.IOException("Could not find an unused destination name")
    }
    private suspend fun executeTask(initialTask: TransferTaskEntity, pauseFlag: AtomicBoolean, wifiOnly: Boolean) {
        var task = initialTask
        try {
            val operation = TransferOperation.valueOf(task.operation)
            val policy = ConflictPolicy.valueOf(task.conflictPolicy)
            task = updateStatus(task, TransferStatus.CONNECTING)
            updateForegroundNotification()
            val src = providerResolver(task.sourceProviderId) ?: throw java.io.IOException("Source unavailable")
            val dst = providerResolver(task.destinationProviderId) ?: throw java.io.IOException("Destination unavailable")
            val networkKinds = setOf(StorageKind.SMB, StorageKind.SFTP, StorageKind.WEBDAV, StorageKind.FTP, StorageKind.FTPS)
            val requireWifi = wifiOnly && (src.storageKind in networkKinds || dst.storageKind in networkKinds)
            fun checkNetwork() {
                if (requireWifi && !isOnWifi()) throw java.io.IOException("Wi-Fi or Ethernet required. Reconnect and retry.")
            }
            checkNetwork()
            if (dst.storageKind == StorageKind.SAF) throw java.io.IOException("Transfers into document trees are not yet supported")
            val source = requireSuccess(src.stat(task.sourceUri))
            val parent = task.destinationUri.substringBeforeLast('/').ifEmpty { "/" }
            var name = task.displayName
            var target = child(parent, name)
            val localPaths = src.storageKind in setOf(StorageKind.LOCAL, StorageKind.REMOVABLE) && dst.storageKind in setOf(StorageKind.LOCAL, StorageKind.REMOVABLE)
            val sourceIdentity = if (localPaths) File(source.uri).canonicalPath else source.uri
            val targetIdentity = if (localPaths) File(target).canonicalPath else target
            if ((localPaths || src.providerId == dst.providerId) && ((targetIdentity == sourceIdentity && (operation == TransferOperation.MOVE || policy == ConflictPolicy.REPLACE)) || (source.isDirectory && targetIdentity.startsWith(sourceIdentity.trimEnd('/') + "/"))))
                throw java.io.IOException("Cannot transfer an item onto itself or into its own folder")
            if (exists(dst, target)) {
                when (policy) {
                    ConflictPolicy.SKIP -> throw Skipped()
                    ConflictPolicy.CANCEL -> { updateStatus(task, TransferStatus.CANCELLED, "Name conflict"); return }
                    ConflictPolicy.KEEP_BOTH, ConflictPolicy.RENAME -> { name = uniqueName(dst, parent, name); target = child(parent, name) }
                    ConflictPolicy.REPLACE -> if (source.isDirectory) throw java.io.IOException("Folder replacement is not supported; choose Keep both")
                }
            }
            if (source.isSymlink) throw java.io.IOException("Symbolic links require manual handling")
            task = task.copy(totalBytes = source.sizeBytes, transferredBytes = 0, completedFileCount = 0)
            if (operation == TransferOperation.MOVE && src.providerId == dst.providerId && !exists(dst, target) && dst.getCapabilities().supportsServerMove) {
                val moved = dst.move(source.uri, parent, name)
                if (moved is StorageResult.Success) {
                    requireSuccess(dst.stat(target))
                    if (exists(src, source.uri)) throw java.io.IOException("Move did not remove source")
                    updateStatus(task.copy(destinationUri = target, transferredBytes = source.sizeBytes), TransferStatus.COMPLETED)
                    return
                }
                // Do not fall back if a remote move may have already occurred.
                if (src.storageKind != StorageKind.LOCAL && src.storageKind != StorageKind.REMOVABLE)
                    throw java.io.IOException("Server move failed; refresh both folders before retrying: ${(moved as StorageResult.Failure).error.message}")
            }
            if (operation == TransferOperation.MOVE && source.isDirectory)
                throw java.io.IOException("Cross-storage folder move is not yet supported safely. Copy the folder, verify it, then remove the source manually.")
            task = updateStatus(task, TransferStatus.RUNNING)
            var lastEmit = System.currentTimeMillis()
            val start = lastEmit
            var transferred = 0L
            var count = 0
            var lastNetworkCheck = android.os.SystemClock.elapsedRealtime()
            suspend fun check() {
                currentCoroutineContext().ensureActive()
                if (pauseFlag.get()) throw Paused()
                val now = android.os.SystemClock.elapsedRealtime()
                if (requireWifi && now - lastNetworkCheck >= 500L) {
                    checkNetwork()
                    lastNetworkCheck = now
                }
            }
            suspend fun copyFile(node: com.example.core.StorageNode, folder: String, filename: String, replace: Boolean) {
                check()
                val finalUri = child(folder, filename)
                // Some DAV gateways deny dot-prefixed files or .part extensions.
                // Keep a unique staging file and the existing verification/rename logic.
                val tempName = if (dst.storageKind == StorageKind.WEBDAV)
                    "rusk-upload-${UUID.randomUUID()}.tmp" else ".rusk-${UUID.randomUUID()}.part"
                val tempUri = child(folder, tempName)
                var committed = false
                var backupUri: String? = null
                try {
                    if (!dst.getCapabilities().supportsAtomicRename) throw java.io.IOException("Destination cannot safely finalize temporary files")
                    val limit = dst.getCapabilities().maxFileSizeBytes
                    if (limit != null && node.sizeBytes > limit) throw java.io.IOException("File exceeds destination filesystem limit")
                    val cap = dst.getCapacity(folder).getOrNull()
                    if (cap != null && node.sizeBytes > cap.availableBytes) throw java.io.IOException("Insufficient destination space")
                    val digest = if (task.verifyChecksum || operation == TransferOperation.MOVE) MessageDigest.getInstance("SHA-256") else null
                    var size = 0L
                    requireSuccess(src.openRead(node.uri)).use { input ->
                        requireSuccess(dst.openWrite(tempUri, node.sizeBytes, 0L)).use { output ->
                            val buffer = ByteArray(256 * 1024)
                            while (true) {
                                check()
                                val n = input.read(buffer)
                                if (n < 0) break
                                if (n == 0) continue
                                output.write(buffer, 0, n); digest?.update(buffer, 0, n)
                                size += n; transferred += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 300L) {
                                    task = task.copy(transferredBytes = transferred, speedBytesPerSec = transferred * 1000L / (now - start).coerceAtLeast(1), updatedAtMs = now)
                                    dao.upsertTransfer(task); lastEmit = now
                                }
                            }
                            output.flush()
                        }
                    }
                    check()
                    if (size != node.sizeBytes || requireSuccess(dst.stat(tempUri)).sizeBytes != size) throw java.io.IOException("Transferred file size mismatch")
                    val after = requireSuccess(src.stat(node.uri))
                    if (after.sizeBytes != node.sizeBytes || after.modifiedAtMs != node.modifiedAtMs) throw java.io.IOException("Source changed during transfer")
                    val expected = digest?.digest()
                    if (expected != null) {
                        task = updateStatus(task.copy(transferredBytes = transferred, speedBytesPerSec = 0), TransferStatus.VERIFYING)
                        val actual = MessageDigest.getInstance("SHA-256")
                        requireSuccess(dst.openRead(tempUri)).use { input ->
                            val buf = ByteArray(256 * 1024)
                            while (true) { check(); val n = input.read(buf); if (n < 0) break; if (n > 0) actual.update(buf, 0, n) }
                        }
                        if (!expected.contentEquals(actual.digest())) throw java.io.IOException("Destination checksum mismatch")
                    }
                    // Never remove an existing destination before the new file is verified.
                    check()
                    if (exists(dst, finalUri)) {
                        if (!replace) throw java.io.IOException("Destination name became occupied; retry with Keep both")
                        if (requireSuccess(dst.stat(finalUri)).isDirectory) throw java.io.IOException("Cannot replace a directory with a file")
                        val backupName = if (dst.storageKind == StorageKind.WEBDAV)
                            "rusk-backup-${UUID.randomUUID()}.tmp" else ".rusk-${UUID.randomUUID()}.backup"
                        backupUri = child(folder, backupName)
                        requireSuccess(dst.rename(finalUri, backupName))
                    }
                    requireSuccess(dst.rename(tempUri, filename))
                    committed = true
                    if (requireSuccess(dst.stat(finalUri)).sizeBytes != size) throw java.io.IOException("Final file could not be verified; source retained")
                    backupUri?.let { requireSuccess(dst.delete(it, false)) }
                    if (operation == TransferOperation.MOVE) {
                        check()
                        val latest = requireSuccess(src.stat(node.uri))
                        if (latest.sizeBytes != node.sizeBytes || latest.modifiedAtMs != node.modifiedAtMs) throw java.io.IOException("Source changed; copy retained but source not removed")
                        requireSuccess(src.delete(node.uri, false))
                        if (exists(src, node.uri)) throw java.io.IOException("Copy completed but source could not be removed")
                    }
                    count++
                    if (dst.storageKind in setOf(StorageKind.LOCAL, StorageKind.REMOVABLE)) {
                        runCatching { android.media.MediaScannerConnection.scanFile(context, arrayOf(finalUri), null, null) }
                    }
                    task = updateStatus(task.copy(transferredBytes = transferred, completedFileCount = count), TransferStatus.RUNNING)
                } finally {
                    withContext(NonCancellable) {
                        if (!committed) {
                            runCatching { dst.delete(tempUri, false) }
                            backupUri?.let { backup -> runCatching {
                                if (!exists(dst, finalUri) && exists(dst, backup)) requireSuccess(dst.rename(backup, filename))
                            } }
                        }
                    }
                }
            }
            suspend fun copyTree(node: com.example.core.StorageNode, folder: String, filename: String, depth: Int) {
                check(); if (depth > 128) throw java.io.IOException("Directory nesting limit reached")
                if (!node.isDirectory) { copyFile(node, folder, filename, false); return }
                val dest = requireSuccess(dst.createDirectory(folder, filename)).uri
                var offset = 0
                do {
                    check()
                    val page = requireSuccess(src.list(node.uri, showHidden = true, offset = offset, limit = 500))
                    for (entry in page.items) {
                        if (entry.isSymlink) throw java.io.IOException("Symbolic links require manual handling")
                        copyTree(entry, dest, entry.name, depth + 1)
                    }
                    offset += page.items.size
                    if (page.hasMore && page.items.isEmpty()) throw java.io.IOException("Directory pagination stopped unexpectedly")
                } while (page.hasMore)
            }
            if (source.isDirectory) copyTree(source, parent, name, 0) else copyFile(source, parent, name, policy == ConflictPolicy.REPLACE)
            task = task.copy(destinationUri = target, transferredBytes = transferred, completedFileCount = count, fileCount = count.coerceAtLeast(1), speedBytesPerSec = 0)
            updateStatus(task, TransferStatus.COMPLETED)
        } catch (_: Skipped) { updateStatus(task, TransferStatus.COMPLETED, "Skipped: destination already exists") }
        catch (_: Paused) { updateStatus(task, TransferStatus.PAUSED, "Retry restarts safely; completed copies remain") }
        catch (e: CancellationException) { withContext(NonCancellable) { updateStatus(task, TransferStatus.CANCELLED, "Cancelled; completed copies remain") }; throw e }
        catch (e: Exception) {
            if (com.example.BuildConfig.DEBUG) android.util.Log.w("rusk.transfer", "Transfer failed", e)
            val causes = generateSequence<Throwable>(e) { it.cause }.take(12).toList()
            val message = when {
                causes.any { it is java.net.SocketTimeoutException || it is java.util.concurrent.TimeoutException } ->
                    "Transfer timed out. Check Wi-Fi and retry."
                causes.any { it is java.net.SocketException || it is java.io.EOFException || it.javaClass.simpleName == "TransportException" || it.message?.contains("TransportException") == true } ->
                    "Network connection interrupted. Reconnect to the server and retry."
                causes.any { it is SecurityException } -> "Storage permission denied. Check file access."
                e.message?.contains("com.hierynomus") == true -> "SMB transfer failed. Check the server connection and permissions."
                else -> e.message ?: "Transfer failed. Check storage space and permissions."
            }
            failTask(task, message)
        }
    }

    private suspend fun updateStatus(
        task: TransferTaskEntity,
        status: TransferStatus,
        error: String? = null
    ): TransferTaskEntity {
        val next = task.copy(
            status = status.name,
            errorMessage = error,
            updatedAtMs = System.currentTimeMillis()
        )
        dao.upsertTransfer(next)
        return next
    }

    private suspend fun failTask(task: TransferTaskEntity, message: String) {
        dao.upsertTransfer(
            task.copy(
                status = TransferStatus.FAILED.name,
                speedBytesPerSec = 0L,
                errorMessage = message,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    private suspend fun updateForegroundNotification() {
        val active = dao.getActiveOrQueuedTransfers()
        if (active.isEmpty()) {
            TransferForegroundService.stop(context)
        } else {
            val first = active.first()
            val percent = if (first.totalBytes > 0L) {
                ((first.transferredBytes * 100L) / first.totalBytes).toInt().coerceIn(0, 100)
            } else -1
            TransferForegroundService.update(
                context,
                title = "${first.displayName} (${active.size} active)",
                detail = "${first.status} · ${PathUtils.formatSpeed(first.speedBytesPerSec)}",
                progressPercent = percent
            )
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
