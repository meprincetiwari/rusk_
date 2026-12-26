package com.example.tools

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import com.example.core.FileCategory
import com.example.core.PathUtils
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.database.FileIndexEntity
import com.example.database.RuskDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File

enum class SearchSort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name A–Z"), SIZE("Largest first")
}

data class SearchFilters(
    val query: String = "",
    val category: FileCategory? = null,
    val minSizeBytes: Long? = null,
    val maxAgeDays: Int? = null,
    val extension: String? = null,
    val includeHidden: Boolean = false,
    val sort: SearchSort = SearchSort.NEWEST
)

/**
 * Incremental local file search & SQLite indexing.
 * Never scans remote network servers automatically.
 */
class SearchEngine(private val dao: RuskDao) {

    fun searchLocalIncremental(
        rootDir: File,
        filters: SearchFilters,
        maxResults: Int = 300
    ): Flow<List<StorageNode>> = flow {
        val queryLower = filters.query.trim().lowercase()
        val extFilter = filters.extension?.trim()?.trimStart('.')?.lowercase()
        val minAgeMs = filters.maxAgeDays?.let { System.currentTimeMillis() - (it * 86_400_000L) }
        val results = mutableListOf<StorageNode>()
        val mediaGallery = filters.category == FileCategory.IMAGES || filters.category == FileCategory.VIDEOS
        val canonicalRoot = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val visitedDirs = HashSet<String>()

        // Emit cached index hits immediately when a text query is present
        if (queryLower.isNotEmpty() && filters.category == null && filters.minSizeBytes == null) {
            val cached = dao.searchIndex(queryLower, maxResults)
            if (cached.isNotEmpty()) {
                val cachedNodes = cached
                    .filter { File(it.path).exists() }
                    .map { e ->
                        StorageNode(
                            id = e.path,
                            uri = e.path,
                            parentUri = File(e.path).parentFile?.absolutePath,
                            name = e.name,
                            isDirectory = e.isDirectory,
                            sizeBytes = e.sizeBytes,
                            mimeType = e.mimeType,
                            modifiedAtMs = e.modifiedAtMs,
                            storageKind = StorageKind.LOCAL
                        )
                    }
                if (cachedNodes.isNotEmpty()) emit(cachedNodes)
            }
        }

        val indexBatch = mutableListOf<FileIndexEntity>()
        val stack = ArrayDeque<File>()
        if (rootDir.exists() && rootDir.canRead()) stack.add(rootDir)
        var visited = 0

        while (stack.isNotEmpty() && (mediaGallery || (results.size < maxResults && visited < 40_000))) {
            currentCoroutineContext().ensureActive()
            val current = stack.removeFirst()
            val canonical = runCatching { current.canonicalPath }.getOrNull() ?: continue
            if (canonical != canonicalRoot && !canonical.startsWith(canonicalRoot + File.separator)) continue
            if (!visitedDirs.add(canonical)) continue
            val children = current.listFiles() ?: continue
            for (f in children) {
                currentCoroutineContext().ensureActive()
                if (!mediaGallery && (results.size >= maxResults || visited >= 40_000)) break
                if (f.name == ".rusk-trash-v1" || (!filters.includeHidden && f.name.startsWith("."))) continue
                visited++
                val isDir = f.isDirectory
                val nameLower = f.name.lowercase()
                val mime = PathUtils.guessMimeType(f.name, isDir)
                val size = if (isDir) 0L else f.length()
                val mod = f.lastModified()
                val ext = if (isDir) "" else f.name.substringAfterLast('.', "").lowercase()

                if (!mediaGallery && indexBatch.size < 200) {
                    indexBatch.add(
                        FileIndexEntity(
                            path = f.absolutePath,
                            name = f.name,
                            nameLower = nameLower,
                            extension = ext,
                            sizeBytes = size,
                            modifiedAtMs = mod,
                            isDirectory = isDir,
                            mimeType = mime
                        )
                    )
                }

                val matchesQuery = queryLower.isEmpty() || nameLower.contains(queryLower) || f.absolutePath.lowercase().contains(queryLower)
                val matchesExt = extFilter.isNullOrEmpty() || ext == extFilter
                val matchesSize = filters.minSizeBytes == null || (!isDir && size >= filters.minSizeBytes)
                val matchesAge = minAgeMs == null || mod >= minAgeMs
                val matchesCat = filters.category == null || (!isDir && matchesCategory(f.name, mime, filters.category))

                if (matchesQuery && matchesExt && matchesSize && matchesAge && matchesCat) {
                    results.add(
                        StorageNode(
                            id = f.absolutePath,
                            uri = f.absolutePath,
                            parentUri = f.parentFile?.absolutePath,
                            name = f.name,
                            isDirectory = isDir,
                            sizeBytes = size,
                            mimeType = mime,
                            modifiedAtMs = mod,
                            isHidden = f.name.startsWith("."),
                            storageKind = StorageKind.LOCAL
                        )
                    )
                    if (results.size % (if (mediaGallery) 128 else 25) == 0) emit(results.toList())
                }
                if (isDir && f.canRead() &&
                    f.absolutePath != File(rootDir, "Android/data").absolutePath &&
                    f.absolutePath != File(rootDir, "Android/obb").absolutePath) {
                    stack.addLast(f)
                }
            }
            if (indexBatch.size >= 150) {
                dao.upsertIndexBatch(indexBatch.toList())
                indexBatch.clear()
            }
        }
        if (indexBatch.isNotEmpty()) dao.upsertIndexBatch(indexBatch)
        emit(results.toList())
    }.flowOn(Dispatchers.IO)

    companion object {
        fun matchesCategory(name: String, mime: String, category: FileCategory): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (category) {
                FileCategory.IMAGES -> mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "svg")
                FileCategory.VIDEOS -> mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")
                FileCategory.AUDIO -> mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")
                FileCategory.DOCUMENTS -> mime.startsWith("text/") || mime == "application/pdf" ||
                    ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml", "rtf", "odt")
                FileCategory.ARCHIVES -> PathUtils.isArchive(name)
                FileCategory.APKS -> ext == "apk" || ext == "apks" || ext == "xapk"
            }
        }
    }
}
