package com.example.tools

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Safe, bounded preview helpers for large text/code/log files and PDF documents.
 */
object MediaPreviewHelper {
    const val DEFAULT_TEXT_PREVIEW_BYTES = 256 * 1024 // 256 KiB incremental window

    data class TextChunk(
        val content: String,
        val truncated: Boolean,
        val bytesRead: Long
    )

    suspend fun readTextChunk(
        file: File,
        maxBytes: Int = DEFAULT_TEXT_PREVIEW_BYTES
    ): TextChunk = withContext(Dispatchers.IO) {
        FileInputStream(file).use { readTextChunk(it, maxBytes) }
    }

    fun readTextChunk(
        stream: InputStream,
        maxBytes: Int = DEFAULT_TEXT_PREVIEW_BYTES
    ): TextChunk {
        val buffered = BufferedInputStream(stream)
        val buffer = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
            val read = buffered.read(buffer, total, maxBytes - total)
            if (read <= 0) break
            total += read
        }
        val hasMore = buffered.read() != -1
        return TextChunk(
            content = String(buffer, 0, total, Charsets.UTF_8),
            truncated = hasMore,
            bytesRead = total.toLong()
        )
    }

    suspend fun renderPdfPage(file: File, pageIndex: Int, maxWidth: Int = 1200): Pair<Bitmap, Int>? =
        withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount
                        if (count <= 0) return@withContext null
                        val safeIdx = pageIndex.coerceIn(0, count - 1)
                        renderer.openPage(safeIdx).use { page ->
                            val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1).toFloat()
                            val h = (page.height * scale).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(maxWidth, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp to count
                        }
                    }
                }
            }.getOrNull()
        }
}
