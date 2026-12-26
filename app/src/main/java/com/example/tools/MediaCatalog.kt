package com.example.tools

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.core.FileCategory
import com.example.core.PathUtils
import com.example.core.StorageNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.io.File

object MediaCatalog {
    fun supports(category: FileCategory?) = category == FileCategory.IMAGES || category == FileCategory.VIDEOS

    suspend fun query(context: Context, category: FileCategory): List<StorageNode>? = withContext(Dispatchers.IO) {
        val uri = if (category == FileCategory.IMAGES) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        val columns = arrayOf("_data", "_display_name", "mime_type", "_size", "date_modified", "datetaken")
        try {
            val result = ArrayList<StorageNode>()
            val cursor = context.contentResolver.query(uri, columns, null, null, "date_modified DESC")
                ?: return@withContext null
            cursor.use { c ->
                while (c.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val path = c.getString(0) ?: continue
                    // Current local provider manages primary shared storage. No inaccessible private paths.
                    if (!path.startsWith(root) || path.removePrefix(root).split('/').any { it.startsWith('.') }) continue
                    val relative = path.removePrefix(root)
                    if (relative.startsWith("Android/data/") || relative.startsWith("Android/obb/")) continue
                    val file = File(path)
                    val name = c.getString(1) ?: file.name
                    val modified = c.getLong(4) * 1000L
                    val taken = c.getLong(5).takeIf { it > 0L }
                    result.add(StorageNode(id = path, uri = path, parentUri = file.parent,
                        name = name, isDirectory = false, sizeBytes = c.getLong(3).coerceAtLeast(0),
                        mimeType = c.getString(2) ?: PathUtils.guessMimeType(name, false),
                        createdAtMs = taken, modifiedAtMs = modified))
                }
            }
            result.distinctBy { it.uri }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { if (com.example.BuildConfig.DEBUG) Log.w("rusk.catalog", "MediaStore unavailable; using local scan", e); null }
    }
}

fun sortSearchResults(nodes: List<StorageNode>, sort: SearchSort, media: Boolean): List<StorageNode> {
    val date: (StorageNode) -> Long = { if (media) it.createdAtMs ?: it.modifiedAtMs else it.modifiedAtMs }
    val comparator = when (sort) {
        SearchSort.NEWEST -> compareByDescending<StorageNode>(date)
        SearchSort.OLDEST -> compareBy<StorageNode>(date)
        SearchSort.NAME -> compareBy<StorageNode> { it.name.lowercase() }
        SearchSort.SIZE -> compareByDescending<StorageNode> { it.sizeBytes }
    }.thenBy { it.uri }
    return if (media) nodes.sortedWith(comparator) else nodes.sortedWith(compareByDescending<StorageNode> { it.isDirectory }.then(comparator))
}
