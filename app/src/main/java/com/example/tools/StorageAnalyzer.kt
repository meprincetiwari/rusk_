package com.example.tools

import androidx.compose.runtime.Immutable
import com.example.core.FileCategory
import com.example.core.PathUtils
import com.example.core.RustCoreBridge
import com.example.core.StorageCapacity
import com.example.storage.LocalStorageProvider
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class CategoryUsage(
    val category: FileCategory,
    val bytes: Long,
    val fileCount: Int
)

@Immutable
data class DuplicateGroup(
    val sha256: String,
    val fileSizeBytes: Long,
    val files: List<File>
) {
    val reclaimableBytes: Long get() = fileSizeBytes * (files.size - 1).coerceAtLeast(0)
}

@Immutable
data class StorageAnalysisReport(
    val capacity: StorageCapacity?,
    val categoryBreakdown: List<CategoryUsage>,
    val largestFiles: List<File>,
    val emptyDirectories: List<File>,
    val duplicateGroups: List<DuplicateGroup>,
    val scannedFiles: Int,
    val isComplete: Boolean
)

/**
 * Real storage analyzer. Never auto-deletes files and never performs fake RAM/cache cleaning.
 * Duplicate detection strictly uses 3 stages:
 *   1) Exact file size match
 *   2) Partial fingerprint (size + head/tail 64 KiB)
 *   3) Full SHA-256 content checksum
 */
object StorageAnalyzer {
    suspend fun analyze(
        rootDir: File,
        scanDuplicates: Boolean = true,
        maxFiles: Int = 20_000
    ): StorageAnalysisReport = withContext(Dispatchers.IO) {
        val capacity = LocalStorageProvider.queryCapacity(rootDir.absolutePath)
        val catBytes = mutableMapOf<FileCategory, Long>()
        val catCounts = mutableMapOf<FileCategory, Int>()
        val largest = mutableListOf<Pair<File, Long>>()
        val emptyDirs = mutableListOf<File>()
        val bySize = mutableMapOf<Long, MutableList<File>>()
        var scanned = 0
        var complete = true

        val stack = ArrayDeque<File>()
        if (rootDir.exists() && rootDir.canRead()) stack.add(rootDir)

        while (stack.isNotEmpty()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (scanned >= maxFiles) {
                complete = false
                break
            }
            val dir = stack.removeFirst()
            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && dir != rootDir) {
                emptyDirs.add(dir)
            }
            for (f in children) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (scanned >= maxFiles) { complete = false; break }
                if (f.name == ".rusk-trash-v1" || !f.exists() || !runCatching { !android.system.OsConstants.S_ISLNK(android.system.Os.lstat(f.absolutePath).st_mode) }.getOrDefault(false)) continue
                if (f.isDirectory) {
                    if (!f.absolutePath.contains("/Android/data") && !f.absolutePath.contains("/Android/obb")) {
                        stack.addLast(f)
                    }
                    continue
                }
                scanned++
                val size = f.length()
                val mime = PathUtils.guessMimeType(f.name, false)
                val cat = FileCategory.entries.firstOrNull { SearchEngine.matchesCategory(f.name, mime, it) }
                if (cat != null) {
                    catBytes[cat] = (catBytes[cat] ?: 0L) + size
                    catCounts[cat] = (catCounts[cat] ?: 0) + 1
                }
                if (size > 0L) {
                    largest.add(f to size)
                    if (scanDuplicates && size >= 1024L) {
                        bySize.getOrPut(size) { mutableListOf() }.add(f)
                    }
                }
            }
        }

        val topLargest = largest.sortedByDescending { it.second }.take(30).map { it.first }
        val duplicates = if (scanDuplicates) detectDuplicatesThreeStage(bySize) else emptyList()
        val breakdown = FileCategory.entries.map { cat ->
            CategoryUsage(cat, catBytes[cat] ?: 0L, catCounts[cat] ?: 0)
        }.sortedByDescending { it.bytes }

        StorageAnalysisReport(
            capacity = capacity,
            categoryBreakdown = breakdown,
            largestFiles = topLargest,
            emptyDirectories = emptyDirs.take(50),
            duplicateGroups = duplicates,
            scannedFiles = scanned,
            isComplete = complete
        )
    }

    /** Public helper for unit testing the 3-stage duplicate verification pipeline directly. */
    fun detectDuplicatesFromFiles(files: List<File>): List<DuplicateGroup> {
        val bySize = files.filter { it.isFile && it.length() > 0L }
            .groupBy { it.length() }
            .mapValues { it.value.toMutableList() }
        return detectDuplicatesThreeStage(bySize)
    }

    private fun detectDuplicatesThreeStage(bySize: Map<Long, MutableList<File>>): List<DuplicateGroup> {
        val confirmed = mutableListOf<DuplicateGroup>()
        // Stage 1: Exact file size collisions
        for ((size, sameSize) in bySize) {
            if (sameSize.size < 2) continue
            // Stage 2: Partial fingerprint (head/tail 64 KiB + size)
            val byPartial = sameSize.groupBy { f ->
                runCatching { RustCoreBridge.partialFingerprint(f) }.getOrNull()
            }.filterKeys { it != null }
            for ((_, partialGroup) in byPartial) {
                if (partialGroup.size < 2) continue
                // Stage 3: Full SHA-256 checksum
                val byFull = partialGroup.groupBy { f ->
                    runCatching { RustCoreBridge.fileSha256(f) }.getOrNull()
                }.filterKeys { it != null }
                for ((hash, exactGroup) in byFull) {
                    if (exactGroup.size >= 2 && hash != null) {
                        confirmed.add(DuplicateGroup(hash, size, exactGroup))
                    }
                }
            }
        }
        return confirmed.sortedByDescending { it.reclaimableBytes }
    }
}
