package com.example.ui.components

import java.io.InputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.staticCompositionLocalOf
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.ThumbnailUtils
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.core.PathUtils
import com.example.core.StorageKind
import com.example.core.StorageNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

// Scoped to the browser; no network work when a thumbnail is used elsewhere.
val LocalRemoteImageThumbnail = staticCompositionLocalOf<(suspend (StorageNode) -> Bitmap?)?> { null }

object RuskMediaDecoder {
    private const val REMOTE_LIMIT = 16L * 1024 * 1024
    private val remotePermit = Semaphore(1)
    fun isRemoteImage(node: StorageNode): Boolean = !node.isDirectory &&
        node.storageKind == StorageKind.SMB && PathUtils.isImage(node) &&
        node.sizeBytes in 1L..REMOTE_LIMIT
    fun canShowThumbnail(node: StorageNode): Boolean = isLocalMedia(node) || isRemoteImage(node)

    // Read only the existing memory cache; never start a second network request.
    fun cachedRemoteImage(node: StorageNode): Bitmap? {
        if (!isRemoteImage(node)) return null
        return thumbnails.get("smb|${node.providerId}|${node.uri}|${node.modifiedAtMs}|${node.sizeBytes}")
    }

    suspend fun remoteThumbnail(node: StorageNode, cacheDir: File, open: suspend () -> InputStream?): Bitmap? {
        if (!isRemoteImage(node)) return null
        val key = "smb|${node.providerId}|${node.uri}|${node.modifiedAtMs}|${node.sizeBytes}"
        thumbnails.get(key)?.let { return it }
        // Avoid starting requests for tiles that are only briefly visible during a fling.
        delay(120)
        return remotePermit.withPermit {
            thumbnails.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                var temporary: File? = null
                try {
                    currentCoroutineContext().ensureActive()
                    val file = File.createTempFile("rusk-thumb-", ".img", cacheDir)
                    temporary = file
                    val input = open() ?: return@withContext null
                    var count = 0L
                    input.use { source ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = source.read(buffer)
                                if (n < 0) break
                                if (n == 0) continue
                                count += n
                                if (count > REMOTE_LIMIT || count > node.sizeBytes) return@withContext null
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    if (count != node.sizeBytes) return@withContext null
                    currentCoroutineContext().ensureActive()
                    decodeImage(file, 320, logFailure = false)?.also { thumbnails.put(key, it) }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { null }
                finally { temporary?.delete() }
            }
        }
    }

    private val permits = Semaphore(2)
    private val thumbnails = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun isLocalMedia(node: StorageNode): Boolean = !node.isDirectory &&
        (node.storageKind == StorageKind.LOCAL || node.storageKind == StorageKind.REMOVABLE) &&
        (PathUtils.isImage(node) || PathUtils.isVideo(node))

    private val durations = LruCache<String, Long>(2048)
    suspend fun videoDuration(node: StorageNode): Long? = withContext(Dispatchers.IO) {
        if (!isLocalMedia(node) || !PathUtils.isVideo(node)) return@withContext null
        val key = "${node.uri}|${node.modifiedAtMs}|${node.sizeBytes}"
        durations.get(key)?.let { return@withContext it.takeIf { ms -> ms > 0 } }
        permits.withPermit {
            val retriever = MediaMetadataRetriever()
            val ms = try {
                retriever.setDataSource(node.uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (e: Exception) { 0L }
            finally { runCatching { retriever.release() } }
            durations.put(key, ms)
            ms.takeIf { it > 0 }
        }
    }

    private val previews = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    suspend fun preview(file: File): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${file.absolutePath}|${file.lastModified()}|${file.length()}"
        previews.get(key)?.let { return@withContext it }
        permits.withPermit {
            previews.get(key) ?: decodeImage(file, 2048, logFailure = true)?.also { previews.put(key, it) }
        }
    }

    suspend fun thumbnail(node: StorageNode): Bitmap? {
        if (!isLocalMedia(node)) return null
        val key = "${node.uri}|${node.modifiedAtMs}|${node.sizeBytes}"
        thumbnails.get(key)?.let { return it }
        return permits.withPermit {
            thumbnails.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                val file = File(node.uri)
                val bitmap = if (PathUtils.isVideo(node)) {
                    try {
                        if (Build.VERSION.SDK_INT >= 29)
                            ThumbnailUtils.createVideoThumbnail(file, Size(320, 320), null)
                        else {
                            @Suppress("DEPRECATION")
                            ThumbnailUtils.createVideoThumbnail(file.absolutePath, MediaStore.Video.Thumbnails.MINI_KIND)
                        }
                    } catch (e: Exception) { null }
                } else decodeImage(file, 320, logFailure = false)
                bitmap?.let { thumbnails.put(key, it) }
                bitmap
            }
        }
    }

    private fun decodeImage(file: File, maxEdge: Int, logFailure: Boolean): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width.coerceAtLeast(1)
                    val h = info.size.height.coerceAtLeast(1)
                    val ratio = (maxEdge.toFloat() / max(w, h)).coerceAtMost(1f)
                    decoder.setTargetSize((w * ratio).roundToInt().coerceAtLeast(1),
                        (h * ratio).roundToInt().coerceAtLeast(1))
                }
            } catch (e: Exception) {
                if (logFailure) if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "ImageDecoder failed; trying BitmapFactory", e)
            }
        }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (e: Exception) {
            if (logFailure) if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "BitmapFactory failed", e)
            null
        }
    }
}

@Composable
fun MediaThumbnail(node: StorageNode, modifier: Modifier = Modifier) {
    val remoteLoader = LocalRemoteImageThumbnail.current
    val bitmap by produceState<Bitmap?>(null, node, remoteLoader) {
        value = null
        value = if (RuskMediaDecoder.isRemoteImage(node)) remoteLoader?.invoke(node)
            else RuskMediaDecoder.thumbnail(node)
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(image.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(iconForNode(node), contentDescription = null, tint = tintForNode(node),
                modifier = Modifier.fillMaxSize(0.5f))
        }
    }
}
