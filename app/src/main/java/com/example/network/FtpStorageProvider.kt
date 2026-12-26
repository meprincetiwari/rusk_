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
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Real FTP and FTPS storage provider powered by `commons-net`.
 * Plain FTP displays an explicit security warning prior to connecting.
 */
class FtpStorageProvider(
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

    override val storageKind: StorageKind = if (useTls) StorageKind.FTPS else StorageKind.FTP
    private val scheme = if (useTls) "ftps" else "ftp"
    override val rootUri: String = "$scheme://$providerId${PathUtils.normalizeRemotePath(rootPath)}"

    override fun getCapabilities(): ProviderCapabilities = ProviderCapabilities(
        supportsAtomicRename = true,
        supportsResume = true,
        supportsRandomAccess = false,
        supportsServerCopy = false,
        supportsServerMove = true,
        supportsTrash = false,
        supportsChecksums = false,
        isEncrypted = useTls,
        isReadOnly = false
    )

    private fun toRemotePath(uri: String): String {
        val prefix = "$scheme://$providerId"
        return PathUtils.normalizeRemotePath(if (uri.startsWith(prefix)) uri.removePrefix(prefix) else uri)
    }

    private fun toUri(remotePath: String): String =
        "$scheme://$providerId${PathUtils.normalizeRemotePath(remotePath)}"

    private fun connectClient(): FTPClient {
        val client: FTPClient = if (useTls) FTPSClient("TLS", false).apply {
            setTrustManager(null) // Platform default CA validation.
            setEndpointCheckingEnabled(true)
        } else FTPClient()
        client.connectTimeout = timeoutSeconds * 1000
        client.defaultTimeout = timeoutSeconds * 1000
        client.controlEncoding = "UTF-8"
        client.connect(host, port)
        val reply = client.replyCode
        if (!FTPReply.isPositiveCompletion(reply)) {
            client.disconnect()
            throw IllegalStateException("FTP server refused connection (code $reply)")
        }
        val user = if (authMethod == AuthMethod.ANONYMOUS) "anonymous" else username
        val pass = if (authMethod == AuthMethod.ANONYMOUS) "rusk@local" else password
        if (!client.login(user, pass)) {
            client.disconnect()
            throw SecurityException("FTP login failed.")
        }
        if (client is FTPSClient) {
            client.execPBSZ(0)
            client.execPROT("P")
        }
        client.setFileType(FTP.BINARY_FILE_TYPE)
        client.enterLocalPassiveMode()
        client.soTimeout = timeoutSeconds * 1000
        return client
    }

    private inline fun <T> withClient(block: (FTPClient) -> T): T {
        val client = connectClient()
        return try {
            block(client)
        } finally {
            runCatching {
                if (client.isConnected) {
                    client.logout()
                    client.disconnect()
                }
            }
        }
    }

    override suspend fun testConnection(): StorageResult<String> = withContext(Dispatchers.IO) {
        runCatching {
            withClient { client ->
                client.listFiles(toRemotePath(rootUri))
                StorageResult.Success("Connected via ${if (useTls) "FTPS (TLS)" else "FTP (unencrypted)"}")
            }
        }.getOrElse { StorageResult.Failure(mapError(it)) }
    }

    override suspend fun list(
        uri: String,
        showHidden: Boolean,
        offset: Int,
        limit: Int
    ): StorageResult<DirectoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            withClient { client ->
                val remotePath = toRemotePath(uri)
                val files = client.listFiles(remotePath)
                    .filter { f ->
                        val n = f.name ?: return@filter false
                        n != "." && n != ".." && (showHidden || !n.startsWith("."))
                    }
                val start = offset.coerceIn(0, files.size)
                val end = (start + limit).coerceIn(start, files.size)
                val nodes = files.subList(start, end).map { f ->
                    val name = f.name ?: "Unnamed"
                    val childPath = PathUtils.joinRemotePath(remotePath, name)
                    val childUri = toUri(childPath)
                    StorageNode(
                        id = childUri,
                        uri = childUri,
                        parentUri = uri,
                        name = name,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isDirectory) 0L else f.size,
                        mimeType = PathUtils.guessMimeType(name, f.isDirectory),
                        modifiedAtMs = f.timestamp?.timeInMillis ?: 0L,
                        isHidden = name.startsWith("."),
                        isSymlink = f.isSymbolicLink,
                        providerId = providerId,
                        storageKind = storageKind
                    )
                }
                StorageResult.Success(DirectoryPage(nodes, hasMore = end < files.size, totalHint = files.size))
            }
        }.getOrElse { StorageResult.Failure(mapError(it)) }
    }

    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            withClient { client ->
                val remotePath = toRemotePath(uri)
                val f = client.mlistFile(remotePath)
                    ?: return@withContext StorageResult.Failure(StorageError.NotFound("Remote item not found."))
                val name = remotePath.substringAfterLast('/').ifEmpty { "/" }
                StorageResult.Success(
                    StorageNode(
                        id = uri,
                        uri = uri,
                        parentUri = PathUtils.parentOfRemotePath(remotePath)?.let { toUri(it) },
                        name = name,
                        isDirectory = f.isDirectory,
                        sizeBytes = if (f.isDirectory) 0L else f.size,
                        mimeType = PathUtils.guessMimeType(name, f.isDirectory),
                        modifiedAtMs = f.timestamp?.timeInMillis ?: 0L,
                        providerId = providerId,
                        storageKind = storageKind
                    )
                )
            }
        }.getOrElse { StorageResult.Failure(mapError(it)) }
    }

    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = connectClient()
                if (offsetBytes > 0L) client.restartOffset = offsetBytes
                val raw = client.retrieveFileStream(toRemotePath(uri))
                    ?: run {
                        client.disconnect()
                        return@withContext StorageResult.Failure(StorageError.NotFound("Unable to read remote file."))
                    }
                StorageResult.Success<InputStream>(object : FilterInputStream(raw) {
                    override fun close() {
                        runCatching { super.close() }
                        runCatching { client.completePendingCommand() }
                        runCatching { client.logout(); client.disconnect() }
                    }
                })
            }.getOrElse { StorageResult.Failure(mapError(it)) }
        }

    override suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long,
        appendOffsetBytes: Long
    ): StorageResult<OutputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val client = connectClient()
            val raw = if (appendOffsetBytes > 0L) {
                client.appendFileStream(toRemotePath(uri))
            } else {
                client.storeFileStream(toRemotePath(uri))
            } ?: run {
                client.disconnect()
                return@withContext StorageResult.Failure(StorageError.PermissionDenied("Unable to write remote file."))
            }
            StorageResult.Success<OutputStream>(object : FilterOutputStream(raw) {
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                override fun close() {
                    runCatching { super.close() }
                    runCatching { client.completePendingCommand() }
                    runCatching { client.logout(); client.disconnect() }
                }
            })
        }.getOrElse { StorageResult.Failure(mapError(it)) }
    }

    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                withClient { client ->
                    val path = PathUtils.joinRemotePath(toRemotePath(parentUri), name)
                    if (!client.makeDirectory(path)) {
                        return@withContext StorageResult.Failure(StorageError.PermissionDenied("Could not create folder '$name'."))
                    }
                    StorageResult.Success(
                        StorageNode(
                            id = toUri(path),
                            uri = toUri(path),
                            parentUri = parentUri,
                            name = name,
                            isDirectory = true,
                            providerId = providerId,
                            storageKind = storageKind
                        )
                    )
                }
            }.getOrElse { StorageResult.Failure(mapError(it)) }
        }

    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                withClient { client ->
                    val path = PathUtils.joinRemotePath(toRemotePath(parentUri), name)
                    client.storeFile(path, ByteArray(0).inputStream())
                    StorageResult.Success(
                        StorageNode(
                            id = toUri(path),
                            uri = toUri(path),
                            parentUri = parentUri,
                            name = name,
                            isDirectory = false,
                            providerId = providerId,
                            storageKind = storageKind
                        )
                    )
                }
            }.getOrElse { StorageResult.Failure(mapError(it)) }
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
            withClient { client ->
                val oldPath = toRemotePath(sourceUri)
                val newPath = PathUtils.joinRemotePath(toRemotePath(destinationParentUri), targetName)
                if (!client.rename(oldPath, newPath)) {
                    return@withContext StorageResult.Failure(StorageError.PermissionDenied("Rename/move failed on FTP server."))
                }
                StorageResult.Success(
                    StorageNode(
                        id = toUri(newPath),
                        uri = toUri(newPath),
                        parentUri = destinationParentUri,
                        name = targetName,
                        isDirectory = false,
                        providerId = providerId,
                        storageKind = storageKind
                    )
                )
            }
        }.getOrElse { StorageResult.Failure(mapError(it)) }
    }

    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                withClient { client ->
                    val path = toRemotePath(uri)
                    if (!client.deleteFile(path) && !client.removeDirectory(path)) {
                        return@withContext StorageResult.Failure(StorageError.PermissionDenied("Could not delete remote item."))
                    }
                    StorageResult.Success(Unit)
                }
            }.getOrElse { StorageResult.Failure(mapError(it)) }
        }

    override suspend fun exists(uri: String): StorageResult<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            withClient { client ->
                val path = toRemotePath(uri)
                StorageResult.Success(client.mlistFile(path) != null || client.listNames(path)?.isNotEmpty() == true)
            }
        }.getOrElse { StorageResult.Failure(mapError(it)) }
    }

    private fun mapError(ex: Throwable): StorageError = when (ex) {
        is SecurityException -> StorageError.AuthFailed(ex.message ?: "FTP authentication failed.")
        is UnknownHostException -> StorageError.NetworkUnavailable("Host not found: $host")
        is ConnectException -> StorageError.ConnectionRefused("Connection refused by $host:$port")
        is SocketTimeoutException -> StorageError.Timeout("Timed out connecting to $host:$port")
        else -> StorageError.IoError(ex.message ?: "FTP operation failed.")
    }
}
