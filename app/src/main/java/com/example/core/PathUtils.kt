package com.example.core

import android.webkit.MimeTypeMap
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PathUtils {
    const val FAT32_MAX_FILE_BYTES: Long = 4_294_967_295L // 4 GiB - 1

    /**
     * Resolves [entryName] beneath [baseDir] and rejects absolute paths, `..` traversal,
     * and canonical escape attempts (e.g., ZIP Slip).
     */
    fun resolveConfined(baseDir: File, entryName: String): File {
        val cleaned = entryName.replace('\\', '/')
        if (cleaned.startsWith("/") || cleaned.startsWith("~") || cleaned.contains('\u0000')) {
            throw SecurityException("Blocked unsafe path: $entryName")
        }
        val baseCanonical = baseDir.canonicalFile
        val target = File(baseCanonical, cleaned).canonicalFile
        val basePrefix = if (baseCanonical.path.endsWith(File.separator)) {
            baseCanonical.path
        } else {
            baseCanonical.path + File.separator
        }
        if (target.path != baseCanonical.path && !target.path.startsWith(basePrefix)) {
            throw SecurityException("Path escapes target directory: $entryName")
        }
        return target
    }

    /** Generates a non-colliding sibling name like `report (1).pdf`. */
    fun generateKeepBothName(originalName: String, exists: (String) -> Boolean): String {
        if (!exists(originalName)) return originalName
        val dotIndex = originalName.lastIndexOf('.')
        val hasExt = dotIndex > 0 && dotIndex < originalName.length - 1
        val stem = if (hasExt) originalName.substring(0, dotIndex) else originalName
        val ext = if (hasExt) originalName.substring(dotIndex) else ""
        var counter = 1
        while (counter < 10_000) {
            val candidate = "$stem ($counter)$ext"
            if (!exists(candidate)) return candidate
            counter++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    fun normalizeRemotePath(path: String): String {
        val replaced = path.replace('\\', '/').trim()
        if (replaced.isEmpty()) return "/"
        val parts = mutableListOf<String>()
        for (segment in replaced.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
    }

    fun parentOfRemotePath(path: String): String? {
        val normalized = normalizeRemotePath(path)
        if (normalized == "/") return null
        val idx = normalized.lastIndexOf('/')
        return if (idx <= 0) "/" else normalized.substring(0, idx)
    }

    fun joinRemotePath(parent: String, child: String): String {
        val cleanChild = child.trim().trim('/').replace('\\', '/')
        require(cleanChild.isNotEmpty() && !cleanChild.contains("..")) { "Invalid child name" }
        val base = normalizeRemotePath(parent)
        return if (base == "/") "/$cleanChild" else "$base/$cleanChild"
    }

    fun guessMimeType(name: String, isDirectory: Boolean = false): String {
        if (isDirectory) return "vnd.android.document/directory"
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "application/octet-stream"
        return when (ext) {
            "md", "markdown" -> "text/markdown"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "csv" -> "text/csv"
            "log", "txt", "ini", "cfg", "conf", "toml", "yaml", "yml" -> "text/plain"
            "kt", "kts", "java", "rs", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp",
            "go", "sh", "gradle", "sql", "html", "css" -> "text/plain"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            "bz2" -> "application/x-bzip2"
            "xz" -> "application/x-xz"
            "7z" -> "application/x-7z-compressed"
            "apk" -> "application/vnd.android.package-archive"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            "avif" -> "image/avif"
            "mkv" -> "video/x-matroska"
            "flac" -> "audio/flac"
            "opus" -> "audio/opus"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: "application/octet-stream"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB", "PB")
        var value = bytes.toDouble()
        var idx = -1
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return if (value >= 100.0) {
            String.format(Locale.US, "%.0f %s", value, units[idx])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[idx])
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(remainingBytes: Long, bytesPerSec: Long): String {
        if (remainingBytes <= 0L || bytesPerSec <= 0L) return "—"
        val secs = (remainingBytes / bytesPerSec).coerceAtLeast(1L)
        return when {
            secs < 60 -> "${secs}s"
            secs < 3600 -> "${secs / 60}m ${secs % 60}s"
            else -> "${secs / 3600}h ${(secs % 3600) / 60}m"
        }
    }

    fun formatTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return sdf.format(Date(epochMs))
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSecs = durationMs / 1000L
        val h = totalSecs / 3600
        val m = (totalSecs % 3600) / 60
        val s = totalSecs % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun isArchive(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".zip") || lower.endsWith(".tar") || lower.endsWith(".tar.gz") ||
            lower.endsWith(".tgz") || lower.endsWith(".gz") || lower.endsWith(".bz2") ||
            lower.endsWith(".tar.bz2") || lower.endsWith(".xz") || lower.endsWith(".tar.xz") ||
            lower.endsWith(".7z")
    }

    fun isTextLike(node: StorageNode): Boolean {
        if (node.mimeType.startsWith("text/")) return true
        return node.extension in setOf(
            "txt", "log", "json", "xml", "csv", "md", "markdown", "ini", "cfg", "conf",
            "yaml", "yml", "toml", "properties", "kt", "kts", "java", "rs", "py", "js",
            "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "go", "sh", "sql", "html", "css", "gradle"
        )
    }

    fun isImage(node: StorageNode): Boolean =
        node.mimeType.startsWith("image/") ||
            node.extension in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "svg")

    fun isVideo(node: StorageNode): Boolean =
        node.mimeType.startsWith("video/") ||
            node.extension in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")

    fun isAudio(node: StorageNode): Boolean =
        node.mimeType.startsWith("audio/") ||
            node.extension in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")

    fun isPdf(node: StorageNode): Boolean =
        node.mimeType == "application/pdf" || node.extension == "pdf"

    fun sortNodes(
        nodes: List<StorageNode>,
        field: SortField,
        order: SortOrder,
        foldersFirst: Boolean
    ): List<StorageNode> {
        val comparator = Comparator<StorageNode> { a, b ->
            if (foldersFirst && a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val raw = when (field) {
                SortField.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                SortField.DATE -> a.modifiedAtMs.compareTo(b.modifiedAtMs)
                SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortField.TYPE -> a.extension.compareTo(b.extension, ignoreCase = true)
                    .takeIf { it != 0 } ?: a.name.compareTo(b.name, ignoreCase = true)
            }
            if (order == SortOrder.ASC) raw else -raw
        }
        return nodes.sortedWith(comparator)
    }

    fun buildBreadcrumbs(uri: String, rootUri: String, rootLabel: String): List<BreadcrumbSegment> {
        val segments = mutableListOf(BreadcrumbSegment(rootLabel, rootUri))
        val normalized = uri.trimEnd('/')
        val normRoot = rootUri.trimEnd('/')
        if (normalized == normRoot || !normalized.startsWith(normRoot)) {
            if (normalized != normRoot) {
                val tail = normalized.substringAfterLast('/').ifEmpty { normalized }
                segments.add(BreadcrumbSegment(tail, uri))
            }
            return segments
        }
        val relative = normalized.removePrefix(normRoot).trim('/')
        if (relative.isEmpty()) return segments
        var current = normRoot
        for (part in relative.split('/')) {
            if (part.isEmpty()) continue
            current = if (current.endsWith('/')) "$current$part" else "$current/$part"
            segments.add(BreadcrumbSegment(part, current))
        }
        return segments
    }
}
