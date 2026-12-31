package com.example.network

import com.example.core.AuthMethod
import com.example.core.DirectoryPage
import com.example.core.PathUtils
import com.example.core.ProviderCapabilities
import com.example.core.StorageError
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.core.StorageProvider
import com.example.core.StorageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.io.StringReader
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException

/**
 * Real WebDAV client powered by OkHttp + Android's built-in XmlPullParser.
 * Supports HTTPS (recommended) and HTTP (only after explicit user warning acceptance).
 */
class WebDavStorageProvider(
    override val providerId: String,
    override val displayName: String,
    private val host: String,
    private val port: Int,
    private val useTls: Boolean,
    private val rootPath: String,
    private val authMethod: AuthMethod,
    private val username: String,
    private val password: String,
    private val timeoutSeconds: Int = 20
) : StorageProvider {

    override val storageKind: StorageKind = StorageKind.WEBDAV
    private val scheme = if (useTls) "https" else "http"
    // Canonical origin (including non-default ports); use the same authority
    // for request URLs and the MOVE/COPY Destination header.
    private val baseOrigin = HttpUrl.Builder().scheme(scheme).host(host).port(port)
        .build().toString().trimEnd('/')
    override val rootUri: String = "webdav://$providerId${PathUtils.normalizeRemotePath(rootPath)}"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        .writeTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    // Do not turn a redirected PUT into a GET, or replay a consumed upload stream.
    // Report redirects so the user can configure the actual DAV endpoint.
    private val mutationClient = client.newBuilder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    private val ioExecutor = Executors.newCachedThreadPool()

    override fun getCapabilities(): ProviderCapabilities = ProviderCapabilities(
        supportsAtomicRename = true,
        supportsResume = true,
        supportsRandomAccess = true,
        supportsServerCopy = true,
        supportsServerMove = true,
        supportsTrash = false,
        supportsChecksums = false,
        isEncrypted = useTls,
        isReadOnly = false
    )

    private fun toRemotePath(uri: String): String {
        val prefix = "webdav://$providerId"
        return PathUtils.normalizeRemotePath(if (uri.startsWith(prefix)) uri.removePrefix(prefix) else uri)
    }

    private fun toUri(remotePath: String): String =
        "webdav://$providerId${PathUtils.normalizeRemotePath(remotePath)}"

    private fun toHttpUrl(uri: String, trailingSlash: Boolean = false): String {
        val normalized = toRemotePath(uri)
        val encoded = normalized.split('/').joinToString("/") { seg ->
            if (seg.isEmpty()) "" else java.net.URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        val suffix = if (trailingSlash && !encoded.endsWith("/")) "/" else ""
        return "$baseOrigin$encoded$suffix"
    }

    private fun authRequestBuilder(url: String): Request.Builder {
        val builder = Request.Builder().url(url)
        if (authMethod == AuthMethod.PASSWORD && username.isNotEmpty()) {
            builder.header("Authorization", Credentials.basic(username, password))
        }
        return builder
    }

    override suspend fun testConnection(): StorageResult<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authRequestBuilder(toHttpUrl(rootUri, trailingSlash = true))
                .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml".toMediaType()))
                .header("Depth", "0")
                .build()
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    200, 207 -> StorageResult.Success("Connected via WebDAV (${if (useTls) "HTTPS" else "HTTP"})")
                    401, 403 -> StorageResult.Failure(mapHttpError(resp.code, "PROPFIND"))
                    404 -> StorageResult.Failure(StorageError.NotFound("WebDAV path not found (${resp.code})."))
                    else -> StorageResult.Failure(StorageError.ProtocolError("WebDAV returned HTTP ${resp.code}"))
                }
            }
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun list(
        uri: String,
        showHidden: Boolean,
        offset: Int,
        limit: Int
    ): StorageResult<DirectoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            val currentPath = toRemotePath(uri)
            val req = authRequestBuilder(toHttpUrl(uri, trailingSlash = true))
                .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml".toMediaType()))
                .header("Depth", "1")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code !in listOf(200, 207)) {
                    return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
                }
                val xml = resp.body?.string().orEmpty()
                val parsed = parsePropfind(xml, currentPath)
                    .filter { showHidden || !it.name.startsWith(".") }
                val start = offset.coerceIn(0, parsed.size)
                val end = (start + limit).coerceIn(start, parsed.size)
                StorageResult.Success(DirectoryPage(parsed.subList(start, end), hasMore = end < parsed.size, totalHint = parsed.size))
            }
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val currentPath = toRemotePath(uri)
            val req = authRequestBuilder(toHttpUrl(uri))
                .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml".toMediaType()))
                .header("Depth", "0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code !in listOf(200, 207)) return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
                val xml = resp.body?.string().orEmpty()
                val node = parsePropfind(xml, parentOf = null).firstOrNull()
                    ?: return@withContext StorageResult.Failure(StorageError.NotFound("Remote item not found: $currentPath"))
                StorageResult.Success(node)
            }
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val builder = authRequestBuilder(toHttpUrl(uri)).get()
                if (offsetBytes > 0L) builder.header("Range", "bytes=$offsetBytes-")
                val resp = client.newCall(builder.build()).execute()
                if (!resp.isSuccessful) {
                    val code = resp.code
                    resp.close()
                    return@withContext StorageResult.Failure(mapHttpError(code, "GET"))
                }
                val body = resp.body ?: run {
                    resp.close()
                    return@withContext StorageResult.Failure(StorageError.IoError("Empty WebDAV response."))
                }
                StorageResult.Success(body.byteStream())
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long,
        appendOffsetBytes: Long
    ): StorageResult<OutputStream> = withContext(Dispatchers.IO) {
        runCatching {
            if (appendOffsetBytes != 0L) {
                return@withContext StorageResult.Failure(
                    StorageError.UnsupportedCapability("WebDAV PUT cannot safely append to an existing file.")
                )
            }
            val url = toHttpUrl(uri)
            val pipedIn = PipedInputStream(64 * 1024)
            val pipedOut = PipedOutputStream(pipedIn)
            val body = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun contentLength(): Long = if (sizeHintBytes >= 0L) sizeHintBytes else -1L
                override fun isOneShot(): Boolean = true
                override fun writeTo(sink: BufferedSink) {
                    val buf = ByteArray(64 * 1024)
                    pipedIn.use { input ->
                        while (true) {
                            val r = input.read(buf)
                            if (r < 0) break
                            if (r > 0) sink.write(buf, 0, r)
                        }
                    }
                }
            }
            val call = mutationClient.newCall(authRequestBuilder(url).put(body).build())
            val future = try {
                ioExecutor.submit<Int> {
                    try {
                        call.execute().use { it.code }
                    } finally {
                        // Also unblock the producer when the server rejects PUT before consuming the body.
                        pipedIn.close()
                    }
                }
            } catch (ex: Exception) {
                pipedIn.close()
                pipedOut.close()
                throw ex
            }
            fun stopUpload() {
                call.cancel()
                future.cancel(true)
                runCatching { pipedIn.close() }
            }
            fun awaitUpload() {
                val code = try {
                    future.get(timeoutSeconds.toLong() * 3, TimeUnit.SECONDS)
                } catch (ex: TimeoutException) {
                    stopUpload()
                    throw IOException("WebDAV PUT timed out waiting for the server response.", ex)
                } catch (ex: InterruptedException) {
                    stopUpload()
                    Thread.currentThread().interrupt()
                    throw IOException("WebDAV PUT interrupted.", ex)
                } catch (ex: ExecutionException) {
                    val cause = ex.cause ?: ex
                    throw IOException("WebDAV PUT failed: ${mapError(cause).message}", cause)
                }
                if (code !in 200..299 || code == 207) {
                    throw IOException(mapHttpError(code, "PUT").message)
                }
            }
            val wrapped = object : OutputStream() {
                private var closed = false
                private fun send(action: () -> Unit) {
                    if (closed) throw IOException("WebDAV upload stream is closed.")
                    try {
                        action()
                    } catch (ex: IOException) {
                        // If the producer sees a broken pipe, preserve the actual server error.
                        closed = true
                        runCatching { pipedOut.close() }
                        awaitUpload()
                        throw ex
                    }
                }
                override fun write(b: Int) = send { pipedOut.write(b) }
                override fun write(b: ByteArray, off: Int, len: Int) = send { pipedOut.write(b, off, len) }
                override fun flush() = send { pipedOut.flush() }
                override fun close() {
                    if (closed) return
                    closed = true
                    try {
                        pipedOut.close()
                    } finally {
                        awaitUpload()
                    }
                }
            }
            StorageResult.Success<OutputStream>(wrapped)
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val newPath = PathUtils.joinRemotePath(toRemotePath(parentUri), name)
                val req = authRequestBuilder(toHttpUrl(toUri(newPath), trailingSlash = true))
                    .method("MKCOL", null)
                    .build()
                mutationClient.newCall(req).execute().use { resp ->
                    if (resp.code !in 200..299 || resp.code == 207) return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
                }
                stat(toUri(newPath))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val newPath = PathUtils.joinRemotePath(toRemotePath(parentUri), name)
                val req = authRequestBuilder(toHttpUrl(toUri(newPath)))
                    .put(ByteArray(0).toRequestBody("application/octet-stream".toMediaType()))
                    .build()
                mutationClient.newCall(req).execute().use { resp ->
                    if (resp.code !in 200..299 || resp.code == 207) return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
                }
                stat(toUri(newPath))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun rename(uri: String, newName: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            val oldPath = toRemotePath(uri)
            val parent = PathUtils.parentOfRemotePath(oldPath) ?: "/"
            move(uri, toUri(parent), newName)
        }

    override suspend fun move(
        sourceUri: String,
        destinationParentUri: String,
        targetName: String
    ): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val dstPath = PathUtils.joinRemotePath(toRemotePath(destinationParentUri), targetName)
            val req = authRequestBuilder(toHttpUrl(sourceUri))
                .method("MOVE", null)
                .header("Destination", toHttpUrl(toUri(dstPath)))
                .header("Overwrite", "F")
                .build()
            mutationClient.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299 || resp.code == 207) return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
            }
            stat(toUri(dstPath))
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun copy(
        sourceUri: String,
        destinationParentUri: String,
        targetName: String
    ): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val dstPath = PathUtils.joinRemotePath(toRemotePath(destinationParentUri), targetName)
            val req = authRequestBuilder(toHttpUrl(sourceUri))
                .method("COPY", null)
                .header("Destination", toHttpUrl(toUri(dstPath)))
                .header("Overwrite", "F")
                .build()
            mutationClient.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299 || resp.code == 207) return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
            }
            stat(toUri(dstPath))
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authRequestBuilder(toHttpUrl(uri)).delete().build()
                mutationClient.newCall(req).execute().use { resp ->
                    if (resp.code !in listOf(200, 204, 404)) {
                        return@withContext StorageResult.Failure(mapHttpError(resp.code, req.method))
                    }
                }
                StorageResult.Success(Unit)
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun exists(uri: String): StorageResult<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val url = toHttpUrl(uri)
            val head = authRequestBuilder(url).head().build()
            val headCode = client.newCall(head).execute().use { it.code }
            when {
                headCode in 200..299 -> return@withContext StorageResult.Success(true)
                headCode == 404 -> return@withContext StorageResult.Success(false)
                headCode !in setOf(403, 405, 501) ->
                    return@withContext StorageResult.Failure(mapHttpError(headCode, "HEAD"))
            }
            // Some WebDAV servers allow DAV metadata requests but reject HEAD.
            // A denied HEAD is NOT evidence of absence. Ask DAV directly.
            val req = authRequestBuilder(url)
                .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml".toMediaType()))
                .header("Depth", "0")
                .build()
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    404 -> StorageResult.Success(false)
                    200, 207 -> {
                        val xml = resp.body?.string().orEmpty()
                        val target = toRemotePath(uri)
                        val found = parsePropfind(xml, parentOf = null)
                            .any { toRemotePath(it.uri) == target }
                        if (found) StorageResult.Success(true)
                        else StorageResult.Failure(StorageError.ProtocolError(
                            "WebDAV PROPFIND did not identify the requested item; existence is unknown."
                        ))
                    }
                    else -> StorageResult.Failure(mapHttpError(resp.code, "PROPFIND"))
                }
            }
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    private fun parsePropfind(xml: String, parentOf: String?): List<StorageNode> {
        val result = mutableListOf<StorageNode>()
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var inResponse = false
        var href = ""
        var isDir = false
        var contentLength = 0L
        var contentType: String? = null
        var lastModifiedMs = 0L
        var currentTag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.lowercase(Locale.ROOT)
                    if (currentTag == "response") {
                        inResponse = true
                        href = ""
                        isDir = false
                        contentLength = 0L
                        contentType = null
                        lastModifiedMs = 0L
                    } else if (inResponse && currentTag == "collection") {
                        isDir = true
                    }
                }
                XmlPullParser.TEXT -> if (inResponse) {
                    val text = parser.text.trim()
                    if (text.isNotEmpty()) {
                        when (currentTag) {
                            "href" -> href = text
                            "getcontentlength" -> contentLength = text.toLongOrNull() ?: 0L
                            "getcontenttype" -> contentType = text
                            "getlastmodified" -> lastModifiedMs = parseHttpDate(text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase(Locale.ROOT)
                    if (name == "response" && inResponse) {
                        inResponse = false
                        val decodedPath = runCatching {
                            URLDecoder.decode(href.substringAfter("://").substringAfter('/', href).replace("+", "%2B"), "UTF-8")
                        }.getOrDefault(href)
                        val normalized = PathUtils.normalizeRemotePath(decodedPath)
                        if (parentOf == null || normalized != PathUtils.normalizeRemotePath(parentOf)) {
                            val itemName = normalized.substringAfterLast('/').ifEmpty { "/" }
                            val uri = toUri(normalized)
                            result.add(
                                StorageNode(
                                    id = uri,
                                    uri = uri,
                                    parentUri = PathUtils.parentOfRemotePath(normalized)?.let { toUri(it) },
                                    name = itemName,
                                    isDirectory = isDir,
                                    sizeBytes = if (isDir) 0L else contentLength,
                                    mimeType = contentType ?: PathUtils.guessMimeType(itemName, isDir),
                                    modifiedAtMs = lastModifiedMs,
                                    providerId = providerId,
                                    storageKind = StorageKind.WEBDAV
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseHttpDate(value: String): Long = runCatching {
        val sdf = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("GMT")
        sdf.parse(value)?.time ?: 0L
    }.getOrDefault(0L)

    private fun mapHttpError(code: Int, method: String): StorageError = when (code) {
        401 -> StorageError.AuthFailed("WebDAV $method authentication failed (HTTP 401).")
        403 -> StorageError.PermissionDenied(
            "WebDAV $method forbidden (HTTP 403). Server denied this operation.",
            "Check write permissions, WebDAV endpoint and allowed HTTP methods on the server."
        )
        404 -> StorageError.NotFound("WebDAV $method: item not found (HTTP 404).")
        405, 501 -> StorageError.UnsupportedCapability("WebDAV $method is not supported (HTTP $code).")
        409 -> StorageError.ProtocolError("WebDAV $method conflict (HTTP 409). Check the parent directory.")
        412 -> StorageError.AlreadyExists("WebDAV $method precondition failed (HTTP 412).")
        423 -> StorageError.PermissionDenied("WebDAV $method: resource is locked (HTTP 423).")
        507 -> StorageError.StorageFull(0L, 0L, "WebDAV $method: server reported insufficient storage (HTTP 507).")
        207 -> StorageError.ProtocolError("WebDAV $method returned multi-status (HTTP 207); operation may be incomplete. Refresh before retrying.")
        in 300..399 -> StorageError.ProtocolError("WebDAV $method redirected (HTTP $code). Configure the final WebDAV endpoint.")
        else -> StorageError.ProtocolError("WebDAV $method failed (HTTP $code).")
    }

    private fun mapError(ex: Throwable): StorageError = when (ex) {
        is UnknownHostException -> StorageError.NetworkUnavailable("Host not found: $host")
        is ConnectException -> StorageError.ConnectionRefused("Connection refused by $host:$port")
        is SocketTimeoutException -> StorageError.Timeout("Timed out connecting to $host:$port")
        is SSLHandshakeException -> StorageError.CertificateUntrusted(host, ex.message ?: "TLS validation failed")
        else -> StorageError.IoError(ex.message ?: "WebDAV operation failed.")
    }

    override suspend fun close() {
        ioExecutor.shutdownNow()
    }

    companion object {
        private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8" ?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:resourcetype/>
    <D:getcontentlength/>
    <D:getcontenttype/>
    <D:getlastmodified/>
  </D:prop>
</D:propfind>"""

        /** Pure helper exposed for unit testing WebDAV XML parsing without a network call. */
        fun parsePropfindXmlForTest(xml: String, providerId: String = "test", parentPath: String = "/"): List<StorageNode> {
            return WebDavStorageProvider(
                providerId = providerId,
                displayName = "Test",
                host = "localhost",
                port = 80,
                useTls = false,
                rootPath = "/",
                authMethod = AuthMethod.ANONYMOUS,
                username = "",
                password = ""
            ).parsePropfind(xml, parentPath)
        }
    }
}
