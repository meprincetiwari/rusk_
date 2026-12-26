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
    private var concurrencySemaphore = Semaphore(2)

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
        concurrencySemaphore = Semaphore(maxConcurrent.coerceIn(1, 6))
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
            val current = dao.getTransfer(taskId) ?: return@launch
            val reset = current.copy(
                status = TransferStatus.QUEUED.name,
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
        val job = scope.launch {
            concurrencySemaphore.withPermit {
                executeTask(task, paused, wifiOnly)
            }
            jobs.remove(task.id)
            pauseFlags.remove(task.id)
            updateForegroundNotification()
        }
        jobs[task.id] = job
    }

    private suspend fun executeTask(
        initialTask: TransferTaskEntity,
        pauseFlag: AtomicBoolean,
        wifiOnly: Boolean
    ) {
        var task = initialTask
        val operation = runCatching { TransferOperation.valueOf(task.operation) }
            .getOrDefault(TransferOperation.COPY)

        try {
            // Wi-Fi-only guard for network transfers
            if (wifiOnly && (task.sourceProviderId != "local" || task.destinationProviderId != "local") && !isOnWifi()) {
                failTask(task, "Waiting for Wi-Fi (Wi-Fi-only transfers enabled in Settings).")
                return
            }

            task = updateStatus(task, TransferStatus.CONNECTING)
            val srcProvider = providerResolver(task.sourceProviderId)
                ?: return failTask(task, "Source storage provider unavailable.")
            val dstProvider = providerResolver(task.destinationProviderId)
                ?: return failTask(task, "Destination storage provider unavailable.")

            // Pre-flight server-side move shortcut when same provider supports it
            if (operation == TransferOperation.MOVE &&
                task.sourceProviderId == task.destinationProviderId &&
                dstProvider.getCapabilities().supportsServerMove
            ) {
                val parentUri = task.destinationUri.substringBeforeLast('/')
                val moveRes = dstProvider.move(task.sourceUri, parentUri, task.displayName)
                if (moveRes is StorageResult.Success) {
                    dao.upsertTransfer(
                        task.copy(
                            status = TransferStatus.COMPLETED.name,
                            transferredBytes = task.totalBytes,
                            speedBytesPerSec = 0L,
                            errorMessage = null,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    return
                }
            }

            // Pre-flight capacity & FAT32 file size checks
            val dstCaps = dstProvider.getCapabilities()
            if (dstCaps.maxFileSizeBytes != null && task.totalBytes > dstCaps.maxFileSizeBytes) {
                failTask(task, "File exceeds destination filesystem limit (${PathUtils.formatBytes(dstCaps.maxFileSizeBytes)}).")
                return
            }
            val cap = dstProvider.getCapacity().getOrNull()
            if (cap != null && task.totalBytes > 0L && task.totalBytes > cap.availableBytes) {
                failTask(
                    task,
                    "Insufficient space: need ${PathUtils.formatBytes(task.totalBytes)}, available ${PathUtils.formatBytes(cap.availableBytes)}."
                )
                return
            }

            // Handle conflict resolution without silently overwriting
            val conflictPolicy = runCatching { ConflictPolicy.valueOf(task.conflictPolicy) }
                .getOrDefault(ConflictPolicy.KEEP_BOTH)
            var finalDstUri = task.destinationUri
            val dstExists = dstProvider.exists(finalDstUri).getOrNull() == true
            if (dstExists) {
                when (conflictPolicy) {
                    ConflictPolicy.SKIP -> {
                        dao.upsertTransfer(
                            task.copy(
                                status = TransferStatus.COMPLETED.name,
                                errorMessage = "Skipped (file already exists).",
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                        return
                    }
                    ConflictPolicy.CANCEL -> {
                        dao.upsertTransfer(
                            task.copy(
                                status = TransferStatus.CANCELLED.name,
                                errorMessage = "Cancelled due to name conflict.",
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                        return
                    }
                    ConflictPolicy.KEEP_BOTH, ConflictPolicy.RENAME -> {
                        val parent = finalDstUri.substringBeforeLast('/')
                        val newName = PathUtils.generateKeepBothName(task.displayName) { false }
                        finalDstUri = if (dstProvider.storageKind == StorageKind.LOCAL) {
                            File(parent, newName).absolutePath
                        } else {
                            "$parent/$newName"
                        }
                        task = task.copy(destinationUri = finalDstUri, displayName = newName)
                    }
                    ConflictPolicy.REPLACE -> Unit
                }
            }

            if (task.isDirectory) {
                transferDirectoryRecursive(task, srcProvider, dstProvider, operation, pauseFlag)
                return
            }

            task = updateStatus(task, TransferStatus.RUNNING)
            val useStaging = dstCaps.supportsAtomicRename && dstProvider.storageKind == StorageKind.LOCAL
            val writeUri = if (useStaging) "$finalDstUri.ruskpart" else finalDstUri

            val bufferSize = RustCoreBridge.adaptiveBufferSize(task.totalBytes)
            val srcDigest = if (task.verifyChecksum) MessageDigest.getInstance("SHA-256") else null
            var bytesDone = 0L
            var attempt = 0
            val maxAttempts = 3

            while (true) {
                attempt++
                val readRes = srcProvider.openRead(task.sourceUri, bytesDone)
                if (readRes is StorageResult.Failure) {
                    if (attempt < maxAttempts && readRes.error !is StorageError.AuthFailed && readRes.error !is StorageError.PermissionDenied) {
                        task = updateStatus(task.copy(retryCount = attempt), TransferStatus.RECONNECTING, readRes.error.message)
                        delay(400L * (1L shl (attempt - 1)))
                        continue
                    }
                    failTask(task, readRes.error.message)
                    return
                }
                val writeRes = dstProvider.openWrite(writeUri, task.totalBytes, if (dstCaps.supportsResume) bytesDone else 0L)
                if (writeRes is StorageResult.Failure) {
                    runCatching { readRes.getOrNull()?.close() }
                    failTask(task, writeRes.error.message)
                    return
                }

                val input = (readRes as StorageResult.Success).data
                val output = (writeRes as StorageResult.Success).data
                val buf = ByteArray(bufferSize)
                val startedMs = System.currentTimeMillis()
                var lastEmitMs = startedMs

                input.use { ins ->
                    output.use { outs ->
                        while (true) {
                            if (pauseFlag.get()) {
                                dao.upsertTransfer(
                                    task.copy(
                                        status = TransferStatus.PAUSED.name,
                                        transferredBytes = bytesDone,
                                        speedBytesPerSec = 0L,
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                )
                                return
                            }
                            val read = ins.read(buf)
                            if (read <= 0) break
                            outs.write(buf, 0, read)
                            srcDigest?.update(buf, 0, read)
                            bytesDone += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 250L) {
                                val elapsed = (now - startedMs).coerceAtLeast(1L)
                                val speed = (bytesDone * 1000L) / elapsed
                                task = task.copy(
                                    status = TransferStatus.RUNNING.name,
                                    transferredBytes = bytesDone,
                                    speedBytesPerSec = speed,
                                    updatedAtMs = now
                                )
                                dao.upsertTransfer(task)
                                updateForegroundNotification()
                                lastEmitMs = now
                            }
                        }
                        outs.flush()
                    }
                }
                break
            }

            // Verification phase before finalizing!
            task = updateStatus(task.copy(transferredBytes = bytesDone), TransferStatus.VERIFYING)
            val expectedHash = srcDigest?.digest()?.joinToString("") { "%02x".format(it) }
            var verifiedHash: String? = null

            if (useStaging) {
                val staged = File(writeUri)
                val finalFile = File(finalDstUri)
                if (task.totalBytes > 0L && staged.length() != task.totalBytes) {
                    staged.delete()
                    failTask(task, "Size mismatch after transfer (expected ${task.totalBytes}, got ${staged.length()}).")
                    return
                }
                if (task.verifyChecksum && expectedHash != null) {
                    verifiedHash = RustCoreBridge.fileSha256(staged)
                    if (verifiedHash != expectedHash) {
                        staged.delete()
                        failTask(task, "SHA-256 verification failed. Temporary file discarded.")
                        return
                    }
                }
                if (finalFile.exists() && conflictPolicy == ConflictPolicy.REPLACE) finalFile.delete()
                if (!staged.renameTo(finalFile)) {
                    failTask(task, "Failed to finalize staged destination file.")
                    return
                }
            } else {
                val dstStat = dstProvider.stat(finalDstUri).getOrNull()
                if (dstStat != null && task.totalBytes > 0L && dstStat.sizeBytes != task.totalBytes) {
                    failTask(task, "Remote size mismatch after upload.")
                    return
                }
            }

            // For Move: delete source ONLY AFTER destination is written and verified!
            if (operation == TransferOperation.MOVE) {
                val delRes = srcProvider.delete(task.sourceUri, recursive = false)
                if (delRes is StorageResult.Failure) {
                    DiagnosticLogger.warn("Transfer", "Destination verified, but source delete failed: ${delRes.error.message}")
                    dao.upsertTransfer(
                        task.copy(
                            status = TransferStatus.COMPLETED.name,
                            transferredBytes = bytesDone,
                            verifiedSha256 = verifiedHash,
                            expectedSha256 = expectedHash,
                            errorMessage = "Copied & verified, but source could not be removed.",
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    return
                }
            }

            dao.upsertTransfer(
                task.copy(
                    status = TransferStatus.COMPLETED.name,
                    transferredBytes = bytesDone,
                    speedBytesPerSec = 0L,
                    expectedSha256 = expectedHash,
                    verifiedSha256 = verifiedHash,
                    errorMessage = null,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            DiagnosticLogger.info("Transfer", "Completed ${task.displayName} (${PathUtils.formatBytes(bytesDone)})")
        } catch (_: CancellationException) {
            dao.upsertTransfer(
                task.copy(
                    status = TransferStatus.CANCELLED.name,
                    speedBytesPerSec = 0L,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        } catch (ex: Throwable) {
            DiagnosticLogger.error("Transfer", "Failed ${task.displayName}: ${ex.message}")
            failTask(task, ex.message ?: "Transfer failed.")
        }
    }

    private suspend fun transferDirectoryRecursive(
        task: TransferTaskEntity,
        srcProvider: StorageProvider,
        dstProvider: StorageProvider,
        operation: TransferOperation,
        pauseFlag: AtomicBoolean
    ) {
        val parentUri = task.destinationUri.substringBeforeLast('/')
        dstProvider.createDirectory(parentUri, task.displayName)
        val listing = srcProvider.list(task.sourceUri, showHidden = true, limit = 5000)
        if (listing is StorageResult.Failure) {
            failTask(task, listing.error.message)
            return
        }
        val items = (listing as StorageResult.Success).data.items
        var done = 0
        for (child in items) {
            if (pauseFlag.get()) {
                updateStatus(task, TransferStatus.PAUSED)
                return
            }
            val childTask = task.copy(
                sourceUri = child.uri,
                destinationUri = "${task.destinationUri}/${child.name}",
                displayName = child.name,
                totalBytes = child.sizeBytes,
                isDirectory = child.isDirectory
            )
            if (child.isDirectory) {
                transferDirectoryRecursive(childTask, srcProvider, dstProvider, operation, pauseFlag)
            } else {
                executeTask(childTask, pauseFlag, wifiOnly = false)
            }
            done++
            dao.upsertTransfer(
                task.copy(
                    status = TransferStatus.RUNNING.name,
                    fileCount = items.size,
                    completedFileCount = done,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        if (operation == TransferOperation.MOVE) {
            srcProvider.delete(task.sourceUri, recursive = false)
        }
        dao.upsertTransfer(
            task.copy(
                status = TransferStatus.COMPLETED.name,
                fileCount = items.size,
                completedFileCount = done,
                updatedAtMs = System.currentTimeMillis()
            )
        )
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
