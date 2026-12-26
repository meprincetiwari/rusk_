package com.example.tools

import androidx.compose.runtime.Immutable
import com.example.core.PathUtils
import com.example.core.StorageError
import com.example.core.StorageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.Deflater

@Immutable
data class ArchiveItem(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAtMs: Long
)

/**
 * Archive browser, extractor, and creator supporting ZIP, TAR, TAR.GZ, GZIP, BZIP2, XZ, and 7Z.
 * Enforces strict path confinement (ZIP Slip protection), symlink rejection, and archive-bomb
 * expansion byte limits.
 */
object ArchiveEngine {
    const val DEFAULT_MAX_EXTRACTED_BYTES: Long = 2L * 1024L * 1024L * 1024L // 2 GiB safety limit
    const val DEFAULT_MAX_ENTRIES: Int = 50_000

    suspend fun listEntries(archiveFile: File): StorageResult<List<ArchiveItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val lower = archiveFile.name.lowercase()
                val items = mutableListOf<ArchiveItem>()
                when {
                    lower.endsWith(".7z") -> {
                        SevenZFile.builder().setFile(archiveFile).get().use { sz ->
                            var entry = sz.nextEntry
                            while (entry != null && items.size < DEFAULT_MAX_ENTRIES) {
                                items.add(
                                    ArchiveItem(
                                        name = entry.name,
                                        isDirectory = entry.isDirectory,
                                        sizeBytes = entry.size,
                                        modifiedAtMs = runCatching { entry.lastModifiedDate?.time ?: 0L }.getOrDefault(0L)
                                    )
                                )
                                entry = sz.nextEntry
                            }
                        }
                    }
                    lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                        GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { gz ->
                            TarArchiveInputStream(gz).use { tar -> collectEntries(tar, items) }
                        }
                    }
                    lower.endsWith(".tar.bz2") -> {
                        BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { bz ->
                            TarArchiveInputStream(bz).use { tar -> collectEntries(tar, items) }
                        }
                    }
                    lower.endsWith(".tar.xz") -> {
                        XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { xz ->
                            TarArchiveInputStream(xz).use { tar -> collectEntries(tar, items) }
                        }
                    }
                    lower.endsWith(".tar") -> {
                        TarArchiveInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { tar ->
                            collectEntries(tar, items)
                        }
                    }
                    lower.endsWith(".zip") -> {
                        ZipArchiveInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zip ->
                            collectEntries(zip, items)
                        }
                    }
                    else -> {
                        val stripped = archiveFile.name.substringBeforeLast('.')
                        items.add(ArchiveItem(stripped, false, archiveFile.length(), archiveFile.lastModified()))
                    }
                }
                StorageResult.Success(items)
            }.getOrElse { ex ->
                StorageResult.Failure(StorageError.IoError("Unable to read archive: ${ex.message}"))
            }
        }

    suspend fun extract(
        archiveFile: File,
        destinationDir: File,
        selectedEntryNames: Set<String>? = null,
        maxExtractedBytes: Long = DEFAULT_MAX_EXTRACTED_BYTES,
        onProgress: (extractedEntries: Int, totalBytes: Long) -> Unit = { _, _ -> }
    ): StorageResult<Int> = withContext(Dispatchers.IO) {
        runCatching {
            destinationDir.mkdirs()
            val lower = archiveFile.name.lowercase()
            var extractedCount = 0
            var visitedCount = 0
            var totalBytes = 0L

            fun writeBounded(entryName: String, isDir: Boolean, readChunk: (ByteArray) -> Int) {
                if (++visitedCount > DEFAULT_MAX_ENTRIES) throw SecurityException("Archive exceeded maximum entry limit.")
                if (selectedEntryNames != null && entryName !in selectedEntryNames) return
                // Reject path traversal / ZIP Slip before touching disk!
                val safeTarget = PathUtils.resolveConfined(destinationDir, entryName)
                if (isDir) {
                    safeTarget.mkdirs()
                    return
                }
                safeTarget.parentFile?.mkdirs()
                val buf = ByteArray(64 * 1024)
                BufferedOutputStream(FileOutputStream(safeTarget)).use { out ->
                    while (true) {
                        val read = readChunk(buf)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > maxExtractedBytes) {
                            throw SecurityException("Archive expansion exceeded safety limit (${PathUtils.formatBytes(maxExtractedBytes)}).")
                        }
                        out.write(buf, 0, read)
                    }
                }
                extractedCount++
                onProgress(extractedCount, totalBytes)
            }

            when {
                lower.endsWith(".7z") -> {
                    SevenZFile.builder().setFile(archiveFile).get().use { sz ->
                        var entry = sz.nextEntry
                        while (entry != null) {
                            if (extractedCount >= DEFAULT_MAX_ENTRIES) {
                                throw SecurityException("Archive exceeded maximum entry limit.")
                            }
                            writeBounded(entry.name, entry.isDirectory) { buf -> sz.read(buf) }
                            entry = sz.nextEntry
                        }
                    }
                }
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { gz ->
                        TarArchiveInputStream(gz).use { tar ->
                            extractTar(tar, ::writeBounded)
                        }
                    }
                }
                lower.endsWith(".tar.bz2") -> {
                    BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { bz ->
                        TarArchiveInputStream(bz).use { tar ->
                            extractTar(tar, ::writeBounded)
                        }
                    }
                }
                lower.endsWith(".tar.xz") -> {
                    XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { xz ->
                        TarArchiveInputStream(xz).use { tar ->
                            extractTar(tar, ::writeBounded)
                        }
                    }
                }
                lower.endsWith(".tar") -> {
                    TarArchiveInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { tar ->
                        extractTar(tar, ::writeBounded)
                    }
                }
                lower.endsWith(".zip") -> {
                    ZipArchiveInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zip ->
                        var entry = zip.nextEntry
                        while (entry != null) {
                            if (entry.isUnixSymlink) {
                                throw SecurityException("Blocked symbolic link inside archive: ${entry.name}")
                            }
                            writeBounded(entry.name, entry.isDirectory) { buf -> zip.read(buf) }
                            entry = zip.nextEntry
                        }
                    }
                }
                lower.endsWith(".gz") -> {
                    val outName = archiveFile.name.removeSuffix(".gz").ifBlank { "output" }
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { gz ->
                        writeBounded(outName, false) { buf -> gz.read(buf) }
                    }
                }
                lower.endsWith(".bz2") -> {
                    val outName = archiveFile.name.removeSuffix(".bz2").ifBlank { "output" }
                    BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { bz ->
                        writeBounded(outName, false) { buf -> bz.read(buf) }
                    }
                }
                lower.endsWith(".xz") -> {
                    val outName = archiveFile.name.removeSuffix(".xz").ifBlank { "output" }
                    XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { xz ->
                        writeBounded(outName, false) { buf -> xz.read(buf) }
                    }
                }
                else -> return@withContext StorageResult.Failure(
                    StorageError.UnsupportedCapability("Archive format not supported: ${archiveFile.name}")
                )
            }
            StorageResult.Success(extractedCount)
        }.getOrElse { ex ->
            StorageResult.Failure(StorageError.IoError(ex.message ?: "Archive extraction failed."))
        }
    }

    suspend fun createZip(
        sources: List<File>,
        outputFile: File,
        compressionLevel: Int = Deflater.DEFAULT_COMPRESSION
    ): StorageResult<File> = withContext(Dispatchers.IO) {
        runCatching {
            val buf = ByteArray(64 * 1024)
            ZipArchiveOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
                zos.setLevel(compressionLevel.coerceIn(0, 9))
                for (src in sources) {
                    val base = src.parentFile ?: src
                    if (src.isDirectory) {
                        src.walkTopDown().forEach { f ->
                            val rel = f.relativeTo(base).path.replace(File.separatorChar, '/')
                            val entry = ZipArchiveEntry(f, if (f.isDirectory) "$rel/" else rel)
                            zos.putArchiveEntry(entry)
                            if (f.isFile) {
                                FileInputStream(f).use { ins ->
                                    while (true) {
                                        val r = ins.read(buf)
                                        if (r <= 0) break
                                        zos.write(buf, 0, r)
                                    }
                                }
                            }
                            zos.closeArchiveEntry()
                        }
                    } else if (src.isFile) {
                        val entry = ZipArchiveEntry(src, src.name)
                        zos.putArchiveEntry(entry)
                        FileInputStream(src).use { ins ->
                            while (true) {
                                val r = ins.read(buf)
                                if (r <= 0) break
                                zos.write(buf, 0, r)
                            }
                        }
                        zos.closeArchiveEntry()
                    }
                }
                zos.finish()
            }
            StorageResult.Success(outputFile)
        }.getOrElse { ex ->
            StorageResult.Failure(StorageError.IoError("Failed to create ZIP archive: ${ex.message}"))
        }
    }

    suspend fun createTarGz(sources: List<File>, outputFile: File): StorageResult<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val buf = ByteArray(64 * 1024)
                GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { gz ->
                    TarArchiveOutputStream(gz).use { tos ->
                        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        for (src in sources) {
                            val base = src.parentFile ?: src
                            src.walkTopDown().forEach { f ->
                                val rel = f.relativeTo(base).path.replace(File.separatorChar, '/')
                                val entry = TarArchiveEntry(f, if (f.isDirectory) "$rel/" else rel)
                                tos.putArchiveEntry(entry)
                                if (f.isFile) {
                                    FileInputStream(f).use { ins ->
                                        while (true) {
                                            val r = ins.read(buf)
                                            if (r <= 0) break
                                            tos.write(buf, 0, r)
                                        }
                                    }
                                }
                                tos.closeArchiveEntry()
                            }
                        }
                        tos.finish()
                    }
                }
                StorageResult.Success(outputFile)
            }.getOrElse { ex ->
                StorageResult.Failure(StorageError.IoError("Failed to create TAR.GZ archive: ${ex.message}"))
            }
        }

    private fun extractTar(
        tar: TarArchiveInputStream,
        writeBounded: (String, Boolean, (ByteArray) -> Int) -> Unit
    ) {
        var entry = tar.nextEntry
        while (entry != null) {
            if (entry.isSymbolicLink || entry.isLink) {
                throw SecurityException("Blocked symbolic link inside TAR archive: ${entry.name}")
            }
            writeBounded(entry.name, entry.isDirectory) { buf -> tar.read(buf) }
            entry = tar.nextEntry
        }
    }

    private fun collectEntries(stream: ArchiveInputStream<out ArchiveEntry>, target: MutableList<ArchiveItem>) {
        var entry = stream.nextEntry
        while (entry != null && target.size < DEFAULT_MAX_ENTRIES) {
            target.add(
                ArchiveItem(
                    name = entry.name,
                    isDirectory = entry.isDirectory,
                    sizeBytes = entry.size.coerceAtLeast(0L),
                    modifiedAtMs = runCatching { entry.lastModifiedDate?.time ?: 0L }.getOrDefault(0L)
                )
            )
            entry = stream.nextEntry
        }
    }
}
