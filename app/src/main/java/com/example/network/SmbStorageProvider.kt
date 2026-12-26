package com.example.network

import com.example.core.AuthMethod
import com.example.core.DirectoryPage
import com.example.core.PathUtils
import com.example.core.ProviderCapabilities
import com.example.core.StorageCapacity
import com.example.core.StorageError
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.core.StorageProvider
import com.example.core.StorageResult
import com.example.security.DiagnosticLogger
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileAllInformation
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2Dialect
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * Real SMB 2/3 client powered by `com.hierynomus:smbj`.
 * SMB 1 is disabled completely. Supports negotiated signing and SMB 3 encryption.
 */
class SmbStorageProvider(
    override val providerId: String,
    override val displayName: String,
    private val host: String,
    private val port: Int,
    private val shareName: String,
    private val rootPath: String,
    private val authMethod: AuthMethod,
    private val username: String,
    private val password: String,
    private val domain: String,
    private val requireEncryption: Boolean = false,
    private val timeoutSeconds: Int = 20
) : StorageProvider {

    override val storageKind: StorageKind = StorageKind.SMB
    override val rootUri: String = "smb://$providerId${PathUtils.normalizeRemotePath(rootPath)}"

    private val client: SMBClient by lazy {
        val builder = SmbConfig.builder()
            .withSecurityProvider(com.hierynomus.security.bc.BCSecurityProvider())
            .withDialects(
                SMB2Dialect.SMB_3_1_1,
                SMB2Dialect.SMB_3_0_2,
                SMB2Dialect.SMB_3_0,
                SMB2Dialect.SMB_2_1,
                SMB2Dialect.SMB_2_0_2
            )
            .withSigningRequired(requireEncryption)
            .withEncryptData(requireEncryption)
            // Request deadlines are separate from an idle TCP socket. An idle socket
            // timeout can terminate an otherwise healthy session between operations.
            .withTimeout(timeoutSeconds.toLong().coerceAtLeast(60L), TimeUnit.SECONDS)
            .withSoTimeout(0L, TimeUnit.SECONDS)
        SMBClient(builder.build())
    }

    @Volatile
    private var connection: Connection? = null
    @Volatile
    private var session: Session? = null
    @Volatile
    private var share: DiskShare? = null

    override fun getCapabilities(): ProviderCapabilities = ProviderCapabilities(
        supportsAtomicRename = true,
        supportsResume = true,
        supportsRandomAccess = true,
        supportsServerCopy = false,
        supportsServerMove = true,
        supportsTrash = false,
        supportsChecksums = false,
        supportsShareEnumeration = false,
        isEncrypted = requireEncryption,
        isReadOnly = false
    )

    private fun toRelativeSmbPath(uri: String): String {
        val prefix = "smb://$providerId"
        val path = if (uri.startsWith(prefix)) uri.removePrefix(prefix) else uri
        return PathUtils.normalizeRemotePath(path).trimStart('/').replace('/', '\\')
    }

    private fun toUri(relativePath: String): String {
        val clean = relativePath.replace('\\', '/').trim('/')
        return if (clean.isEmpty()) "smb://$providerId/" else "smb://$providerId/$clean"
    }

    @Synchronized
    private fun ensureConnected(): DiskShare {
        val activeShare = share
        if (activeShare != null && activeShare.isConnected && session?.connection?.isConnected == true) {
            return activeShare
        }
        closeSync()
        if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.network", "SMB connecting to $host:$port")
        val conn = client.connect(host.trim(), port)
        connection = conn
        try {
        val auth = if (authMethod == AuthMethod.ANONYMOUS) {
            AuthenticationContext.anonymous()
        } else {
            AuthenticationContext(username, password.toCharArray(), domain.ifBlank { null })
        }
        if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.network", "SMB TCP/session negotiation succeeded; authenticating")
        val sess = conn.authenticate(auth)
        session = sess
        if (com.example.BuildConfig.DEBUG) android.util.Log.i("rusk.network", "SMB authentication succeeded; opening share $shareName")
        val diskShare = sess.connectShare(shareName) as? DiskShare
            ?: throw IllegalStateException("'$shareName' is not a file share.")
        connection = conn
        session = sess
        share = diskShare
        DiagnosticLogger.info("SMB", "Connected to $host:$port/$shareName")
        return diskShare
        } catch (e: Exception) {
            closeSync()
            throw e
        }
    }

    override suspend fun testConnection(): StorageResult<String> = withContext(Dispatchers.IO) {
        runCatching {
            val s = ensureConnected()
            val dirPath = toRelativeSmbPath(rootUri)
            s.list(dirPath)
            val encryptedLabel = if (requireEncryption) "encrypted" else "SMB 2/3"
            StorageResult.Success("Connected to $shareName ($encryptedLabel)")
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun list(
        uri: String,
        showHidden: Boolean,
        offset: Int,
        limit: Int
    ): StorageResult<DirectoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            val s = ensureConnected()
            val smbPath = toRelativeSmbPath(uri)
            val entries = s.list(smbPath)
                .filter { info ->
                    val name = info.fileName
                    name != "." && name != ".." && (showHidden || !name.startsWith("."))
                }
            val start = offset.coerceIn(0, entries.size)
            val end = (start + limit).coerceIn(start, entries.size)
            val nodes = entries.subList(start, end).map { info -> toNode(uri, smbPath, info) }
            StorageResult.Success(DirectoryPage(nodes, hasMore = end < entries.size, totalHint = entries.size))
        }.getOrElse { ex ->
            // Do not close a shared session on a directory error while a transfer may be using it.
            StorageResult.Failure(mapError(ex))
        }
    }

    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val s = ensureConnected()
            val smbPath = toRelativeSmbPath(uri)
            val info: FileAllInformation = s.getFileInformation(smbPath)
            val isDir = info.standardInformation.isDirectory
            val name = smbPath.substringAfterLast('\\').ifEmpty { shareName }
            StorageResult.Success(
                StorageNode(
                    id = uri,
                    uri = uri,
                    parentUri = PathUtils.parentOfRemotePath(uri.removePrefix("smb://$providerId"))
                        ?.let { "smb://$providerId$it" },
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else info.standardInformation.endOfFile,
                    mimeType = PathUtils.guessMimeType(name, isDir),
                    createdAtMs = info.basicInformation.creationTime.toEpochMillis(),
                    modifiedAtMs = info.basicInformation.lastWriteTime.toEpochMillis(),
                    isHidden = name.startsWith(".") ||
                        (info.basicInformation.fileAttributes and FileAttributes.FILE_ATTRIBUTE_HIDDEN.value) != 0L,
                    providerId = providerId,
                    storageKind = StorageKind.SMB
                )
            )
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = ensureConnected()
                val smbPath = toRelativeSmbPath(uri)
                val smbFile: SmbFile = s.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                )
                val raw = smbFile.inputStream
                if (offsetBytes > 0L) raw.skip(offsetBytes)
                val wrapped = object : FilterInputStream(raw) {
                    override fun close() {
                        runCatching { super.close() }
                        runCatching { smbFile.close() }
                    }
                }
                StorageResult.Success<InputStream>(wrapped)
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long,
        appendOffsetBytes: Long
    ): StorageResult<OutputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val s = ensureConnected()
            val smbPath = toRelativeSmbPath(uri)
            val disposition = if (appendOffsetBytes > 0L) {
                SMB2CreateDisposition.FILE_OPEN_IF
            } else {
                SMB2CreateDisposition.FILE_OVERWRITE_IF
            }
            val smbFile: SmbFile = s.openFile(
                smbPath,
                EnumSet.of(AccessMask.GENERIC_WRITE),
                EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                SMB2ShareAccess.ALL,
                disposition,
                null
            )
            val raw = smbFile.getOutputStream(appendOffsetBytes > 0L)
            val wrapped = object : FilterOutputStream(raw) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    out.write(b, off, len)
                }

                override fun close() {
                    try { super.close() } finally { smbFile.close() }
                }
            }
            StorageResult.Success<OutputStream>(wrapped)
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = ensureConnected()
                val parentRel = toRelativeSmbPath(parentUri)
                val targetRel = if (parentRel.isEmpty()) name else "$parentRel\\$name"
                s.mkdir(targetRel)
                stat(toUri(targetRel))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = ensureConnected()
                val parentRel = toRelativeSmbPath(parentUri)
                val targetRel = if (parentRel.isEmpty()) name else "$parentRel\\$name"
                val f = s.openFile(
                    targetRel,
                    EnumSet.of(AccessMask.GENERIC_WRITE),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_CREATE,
                    null
                )
                f.close()
                stat(toUri(targetRel))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun rename(uri: String, newName: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = ensureConnected()
                val oldRel = toRelativeSmbPath(uri)
                val parentRel = oldRel.substringBeforeLast('\\', "")
                val newRel = if (parentRel.isEmpty()) newName else "$parentRel\\$newName"
                val f = s.open(
                    oldRel,
                    EnumSet.of(AccessMask.DELETE, AccessMask.FILE_WRITE_ATTRIBUTES),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                )
                try {
                    f.rename(newRel, false)
                } finally {
                    f.close()
                }
                stat(toUri(newRel))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun move(
        sourceUri: String,
        destinationParentUri: String,
        targetName: String
    ): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val s = ensureConnected()
            val oldRel = toRelativeSmbPath(sourceUri)
            val dstParentRel = toRelativeSmbPath(destinationParentUri)
            val newRel = if (dstParentRel.isEmpty()) targetName else "$dstParentRel\\$targetName"
            val f = s.open(
                oldRel,
                EnumSet.of(AccessMask.DELETE, AccessMask.FILE_WRITE_ATTRIBUTES),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            try {
                f.rename(newRel, false)
            } finally {
                f.close()
            }
            stat(toUri(newRel))
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = ensureConnected()
                val rel = toRelativeSmbPath(uri)
                if (s.folderExists(rel)) s.rmdir(rel, recursive) else if (s.fileExists(rel)) s.rm(rel)
                StorageResult.Success(Unit)
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun exists(uri: String): StorageResult<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val s = ensureConnected()
            val rel = toRelativeSmbPath(uri)
            StorageResult.Success(s.fileExists(rel) || s.folderExists(rel))
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun getCapacity(uri: String): StorageResult<StorageCapacity?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = ensureConnected()
                val shareInfo = s.shareInformation
                val total = shareInfo.totalSpace
                val avail = shareInfo.freeSpace
                StorageResult.Success(
                    StorageCapacity(total, (total - avail).coerceAtLeast(0L), avail)
                )
            }.getOrElse { StorageResult.Success(null) }
        }

    private fun toNode(parentUri: String, parentRel: String, info: FileIdBothDirectoryInformation): StorageNode {
        val name = info.fileName
        val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
        val childRel = if (parentRel.isEmpty()) name else "$parentRel\\$name"
        val childUri = toUri(childRel)
        return StorageNode(
            id = childUri,
            uri = childUri,
            parentUri = parentUri,
            name = name,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else info.endOfFile,
            mimeType = PathUtils.guessMimeType(name, isDir),
            createdAtMs = info.creationTime.toEpochMillis(),
            modifiedAtMs = info.lastWriteTime.toEpochMillis(),
            isHidden = name.startsWith(".") ||
                (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_HIDDEN.value) != 0L,
            providerId = providerId,
            storageKind = StorageKind.SMB
        )
    }

    private fun mapError(ex: Throwable): StorageError {
        if (com.example.BuildConfig.DEBUG) android.util.Log.w("rusk.network", "SMB operation failed (${ex.javaClass.simpleName}): ${ex.message}")
        val cause = generateSequence(ex) { it.cause }.take(12).firstOrNull {
            it is UnknownHostException || it is ConnectException || it is SocketTimeoutException || it is SMBApiException
        } ?: ex
        return when (cause) {
        is UnknownHostException -> StorageError.NetworkUnavailable("Host not found: $host")
        is ConnectException -> StorageError.ConnectionRefused("Connection refused by $host:$port")
        is SocketTimeoutException -> StorageError.Timeout("Timed out connecting to $host:$port")
        is SMBApiException -> {
            val code = cause.statusCode.toString()
            when {
                cause.message?.contains("LOGON_FAILURE", ignoreCase = true) == true ->
                    StorageError.AuthFailed("SMB login failed. Check username, password, and domain.")
                cause.message?.contains("ACCESS_DENIED", ignoreCase = true) == true ->
                    StorageError.PermissionDenied("Access denied on SMB share '$shareName'.")
                cause.message?.contains("BAD_NETWORK_NAME", ignoreCase = true) == true ->
                    StorageError.NotFound("SMB rejected share '$shareName' on $host. Check the exact share name and enable SMB 3 encryption if required by the server.")
                cause.message?.contains("OBJECT_NAME_COLLISION", ignoreCase = true) == true ->
                    StorageError.AlreadyExists("An item with that name already exists.")
                cause.message?.contains("OBJECT_NAME_NOT_FOUND", ignoreCase = true) == true ->
                    StorageError.NotFound("Remote item was not found.")
                else -> StorageError.ProtocolError("The server rejected the SMB request (status $code). Check permissions and available space.")
            }
        }
        else -> if (generateSequence(ex) { it.cause }.take(12).any { it is java.io.EOFException || it is java.net.SocketException || it.javaClass.simpleName == "TransportException" })
            StorageError.NetworkUnavailable("SMB connection interrupted. Check Wi-Fi and reconnect, then retry.")
        else StorageError.IoError("SMB request failed. Check the connection and server permissions.")
    }

    }

    @Synchronized
    private fun resetConnection() = closeSync()

    @Synchronized
    private fun closeSync() {
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        share = null
        session = null
        connection = null
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        closeSync()
    }
}
