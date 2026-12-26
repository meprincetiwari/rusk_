package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.StorageKind
import com.example.core.StorageNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private object ApkIconCache {
    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val permits = Semaphore(2)
    fun supports(node: StorageNode): Boolean = !node.isDirectory && node.extension == "apk" &&
        (node.storageKind == StorageKind.LOCAL || node.storageKind == StorageKind.REMOVABLE)
    @Suppress("DEPRECATION")
    suspend fun load(context: Context, node: StorageNode): Bitmap? {
        if (!supports(node)) return null
        val key = "${node.uri}|${node.modifiedAtMs}|${node.sizeBytes}"
        cache.get(key)?.let { return it }
        return permits.withPermit {
            cache.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                try {
                    val pm = context.packageManager
                    val info = pm.getPackageArchiveInfo(node.uri, 0)?.applicationInfo ?: return@withContext null
                    info.sourceDir = node.uri
                    info.publicSourceDir = node.uri
                    if (info.icon == 0) return@withContext null
                    val drawable = info.loadIcon(pm)
                    val bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
                    drawable.setBounds(0, 0, 144, 144)
                    drawable.draw(Canvas(bitmap))
                    cache.put(key, bitmap)
                    bitmap
                } catch (e: Exception) { null }
            }
        }
    }
}

@Composable
fun CompactFileVisual(node: StorageNode, grid: Boolean, modifier: Modifier = Modifier, allowThumbnail: Boolean = true) {
    val context = LocalContext.current.applicationContext
    val apk = allowThumbnail && ApkIconCache.supports(node)
    val media = allowThumbnail && RuskMediaDecoder.canShowThumbnail(node)
    val bitmap by produceState<Bitmap?>(null, node.uri, node.modifiedAtMs, node.sizeBytes, apk) {
        value = null
        if (apk) value = ApkIconCache.load(context, node)
    }
    val tint = tintForNode(node)
    val edge = if (grid) { if (media) 76.dp else 60.dp } else 40.dp
    Box(modifier.size(edge).clip(RoundedCornerShape(if (grid) 14.dp else 10.dp))
        .background(tint.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
        val loaded = bitmap
        when {
            media -> MediaThumbnail(node, Modifier.fillMaxSize())
            loaded != null -> Image(loaded.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Fit, modifier = Modifier.size(if (grid) 48.dp else 34.dp))
            else -> Icon(iconForNode(node), contentDescription = null, tint = tint,
                modifier = Modifier.size(if (grid) 38.dp else 26.dp))
        }
    }
}
