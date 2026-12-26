package com.example.platform

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Point
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.example.R
import com.example.core.PathUtils
import com.example.core.StorageResult
import com.example.database.RuskDatabase
import com.example.network.NetworkProviderFactory
import com.example.security.CredentialVault
import com.example.security.DiagnosticLogger
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import android.util.Base64

/**
 * Exposes authorized RUSK local and saved network storage locations through Android's
 * system DocumentsProvider API so other apps can read/pick files even when MainActivity is closed.
 *
 * Security invariants:
 * - Never embeds credentials or host keys in document IDs or cursor columns.
 * - Uses stable Base64URL-encoded document IDs scoped strictly to configured roots.
 */
class RuskDocumentsProvider : DocumentsProvider() {
    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val ctx = context ?: return result
        val localRoot = Environment.getExternalStorageDirectory()
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_LOCAL)
            add(Root.COLUMN_DOCUMENT_ID, encodeDocId("local", localRoot.absolutePath))
            add(Root.COLUMN_TITLE, ctx.getString(R.string.documents_provider_name))
            add(Root.COLUMN_SUMMARY, "Internal Storage")
            add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD)
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(Root.COLUMN_AVAILABLE_BYTES, localRoot.usableSpace)
        }

        val connections = runCatching {
            runBlocking { RuskDatabase.getInstance(ctx).dao().getAllConnections() }
        }.getOrDefault(emptyList())

        for (conn in connections) {
            result.newRow().apply {
                add(Root.COLUMN_ROOT_ID, "net_${conn.id}")
                add(Root.COLUMN_DOCUMENT_ID, encodeDocId(conn.id, conn.rootPath))
                add(Root.COLUMN_TITLE, conn.name)
                add(Root.COLUMN_SUMMARY, "${conn.protocol} · ${conn.host}")
                add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD)
                add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            }
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val (scope, rawPath) = decodeDocId(documentId) ?: throw FileNotFoundException("Invalid document ID")
        if (scope == "local") {
            val file = File(rawPath)
            if (!file.exists()) throw FileNotFoundException("File not found")
            includeLocalRow(result, file)
        } else {
            val ctx = context ?: throw FileNotFoundException("Unavailable")
            runBlocking {
                val conn = RuskDatabase.getInstance(ctx).dao().getConnectionById(scope)
                    ?: throw FileNotFoundException("Connection removed")
                val factory = NetworkProviderFactory(RuskDatabase.getInstance(ctx).dao(), CredentialVault(ctx))
                val provider = factory.createProvider(conn)
                try {
                    val uri = providerUri(conn.protocol, conn.id, rawPath)
                    val node = provider.stat(uri).getOrNull() ?: throw FileNotFoundException("Remote item not found")
                    result.newRow().apply {
                        add(Document.COLUMN_DOCUMENT_ID, encodeDocId(scope, rawPath))
                        add(Document.COLUMN_DISPLAY_NAME, node.name)
                        add(Document.COLUMN_SIZE, node.sizeBytes)
                        add(Document.COLUMN_MIME_TYPE, if (node.isDirectory) Document.MIME_TYPE_DIR else node.mimeType)
                        add(Document.COLUMN_LAST_MODIFIED, node.modifiedAtMs)
                        add(Document.COLUMN_FLAGS, if (node.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else 0)
                    }
                } finally {
                    provider.close()
                }
            }
        }
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val (scope, rawPath) = decodeDocId(parentDocumentId) ?: return result
        if (scope == "local") {
            val dir = File(rawPath)
            dir.listFiles()?.forEach { includeLocalRow(result, it) }
        } else {
            val ctx = context ?: return result
            runBlocking {
                val conn = RuskDatabase.getInstance(ctx).dao().getConnectionById(scope) ?: return@runBlocking
                val factory = NetworkProviderFactory(RuskDatabase.getInstance(ctx).dao(), CredentialVault(ctx))
                val provider = factory.createProvider(conn)
                try {
                    val uri = providerUri(conn.protocol, conn.id, rawPath)
                    val page = provider.list(uri, showHidden = false, limit = 500).getOrNull() ?: return@runBlocking
                    for (node in page.items) {
                        val childPath = PathUtils.joinRemotePath(rawPath, node.name)
                        result.newRow().apply {
                            add(Document.COLUMN_DOCUMENT_ID, encodeDocId(scope, childPath))
                            add(Document.COLUMN_DISPLAY_NAME, node.name)
                            add(Document.COLUMN_SIZE, node.sizeBytes)
                            add(Document.COLUMN_MIME_TYPE, if (node.isDirectory) Document.MIME_TYPE_DIR else node.mimeType)
                            add(Document.COLUMN_LAST_MODIFIED, node.modifiedAtMs)
                            add(Document.COLUMN_FLAGS, if (node.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else 0)
                        }
                    }
                } finally {
                    provider.close()
                }
            }
        }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val (scope, rawPath) = decodeDocId(documentId) ?: throw FileNotFoundException("Invalid document ID")
        if (scope == "local") {
            val file = File(rawPath)
            if (!file.exists() && !mode.contains("w")) throw FileNotFoundException("File not found")
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }
        // Stream remote file through a temporary cache file (works reliably for seekable media & documents)
        val ctx = context ?: throw FileNotFoundException("Context unavailable")
        val cacheDir = File(ctx.cacheDir, "doc_provider").apply { mkdirs() }
        val tempFile = File(cacheDir, "${scope}_${rawPath.hashCode()}_${rawPath.substringAfterLast('/')}")
        val downloaded = runBlocking {
            val conn = RuskDatabase.getInstance(ctx).dao().getConnectionById(scope)
                ?: return@runBlocking false
            val factory = NetworkProviderFactory(RuskDatabase.getInstance(ctx).dao(), CredentialVault(ctx))
            val provider = factory.createProvider(conn)
            try {
                val uri = providerUri(conn.protocol, conn.id, rawPath)
                val res = provider.openRead(uri)
                if (res is StorageResult.Success) {
                    res.data.use { ins ->
                        FileOutputStream(tempFile).use { outs ->
                            ins.copyTo(outs, 64 * 1024)
                        }
                    }
                    true
                } else {
                    false
                }
            } catch (ex: Exception) {
                DiagnosticLogger.warn("DocumentsProvider", "Failed opening remote document: ${ex.message}")
                false
            } finally {
                provider.close()
            }
        }
        if (!downloaded) throw FileNotFoundException("Unable to fetch remote document.")
        return ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun openDocumentThumbnail(
        documentId: String,
        sizeHint: Point?,
        signal: CancellationSignal?
    ): AssetFileDescriptor {
        val pfd = openDocument(documentId, "r", signal)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parent = decodeDocId(parentDocumentId) ?: return false
        val child = decodeDocId(documentId) ?: return false
        return parent.first == child.first && child.second.startsWith(parent.second.trimEnd('/') + "/")
    }

    private fun includeLocalRow(cursor: MatrixCursor, file: File) {
        val isDir = file.isDirectory
        val flags = if (isDir) {
            Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_DELETE
        } else {
            Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_RENAME or Document.FLAG_SUPPORTS_DELETE
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, encodeDocId("local", file.absolutePath))
            add(Document.COLUMN_DISPLAY_NAME, file.name)
            add(Document.COLUMN_SIZE, if (isDir) 0L else file.length())
            add(Document.COLUMN_MIME_TYPE, if (isDir) Document.MIME_TYPE_DIR else PathUtils.guessMimeType(file.name, false))
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun providerUri(protocolName: String, id: String, path: String): String {
        val scheme = when (protocolName) {
            "SMB" -> "smb"
            "SFTP" -> "sftp"
            "WEBDAV_HTTPS", "WEBDAV_HTTP" -> "webdav"
            "FTPS" -> "ftps"
            else -> "ftp"
        }
        return "$scheme://$id${PathUtils.normalizeRemotePath(path)}"
    }

    companion object {
        private const val ROOT_LOCAL = "rusk_local"
        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_AVAILABLE_BYTES
        )
        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_SIZE,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS
        )

        /** Stable, credential-free document ID encoder exposed for unit testing. */
        fun encodeDocId(scope: String, path: String): String {
            val payload = "$scope\n$path"
            return Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        }

        fun decodeDocId(documentId: String): Pair<String, String>? = runCatching {
            val decoded = String(Base64.decode(documentId, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8)
            val idx = decoded.indexOf('\n')
            if (idx <= 0) return null
            val scope = decoded.substring(0, idx)
            val path = decoded.substring(idx + 1)
            if (scope.isEmpty() || path.isEmpty()) null else scope to path
        }.getOrNull()
    }
}
