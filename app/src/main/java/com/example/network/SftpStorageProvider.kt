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
import com.example.database.HostKeyEntity
import com.example.security.DiagnosticLogger
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import android.util.Base64
import java.util.Properties

/**
 * Real SFTP storage provider powered by `com.github.mwiede:jsch`.
 * Enforces Trust-On-First-Use (TOFU) host-key verification and blocks changed keys until
 * the user explicitly confirms replacement.
 */
class SftpStorageProvider(
    override val providerId: String,
    override val displayName: String,
    private val host: String,
    private val port: Int,
    private val rootPath: String,
    private val authMethod: AuthMethod,
    private val username: String,
    private val password: String,
    private val privateKeyPem: String?,
    private val keyPassphrase: String?,
    private val trustedHostKey: HostKeyEntity?,
    private val timeoutSeconds: Int = 20
) : StorageProvider {

    override val storageKind: StorageKind = StorageKind.SFTP
    override val rootUri: String = "sftp://$providerId${PathUtils.normalizeRemotePath(rootPath)}"

    @Volatile
    private var session: Session? = null
    @Volatile
    private var sftpChannel: ChannelSftp? = null

    override fun getCapabilities(): ProviderCapabilities = ProviderCapabilities(
        supportsAtomicRename = true,
        supportsResume = true,
        supportsRandomAccess = true,
        supportsServerCopy = false,
        supportsServerMove = true,
        supportsTrash = false,
        supportsChecksums = false,
        isEncrypted = true,
        isReadOnly = false
    )

    private fun toRemotePath(uri: String): String {
        val prefix = "sftp://$providerId"
        return PathUtils.normalizeRemotePath(if (uri.startsWith(prefix)) uri.removePrefix(prefix) else uri)
    }

    private fun toUri(remotePath: String): String = "sftp://$providerId${PathUtils.normalizeRemotePath(remotePath)}"

    @Synchronized
    private fun ensureConnected(): Pair<Session, ChannelSftp> {
        val existingSess = session
        val existingChan = sftpChannel
        if (existingSess != null && existingSess.isConnected && existingChan != null && existingChan.isConnected) {
            return existingSess to existingChan
        }
        closeSync()

        val jsch = JSch()
        if (authMethod == AuthMethod.SSH_KEY && !privateKeyPem.isNullOrBlank()) {
            val keyBytes = privateKeyPem.toByteArray(Charsets.UTF_8)
            val passBytes = keyPassphrase?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
            jsch.addIdentity("rusk_$providerId", keyBytes, null, passBytes)
        }

        var verificationFailure: StorageError? = null
        jsch.setHostKeyRepository(object : HostKeyRepository {
            override fun check(hostname: String, key: ByteArray): Int {
                val fingerprint = "SHA256:" + Base64.encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(key),
                    Base64.NO_PADDING or Base64.NO_WRAP
                )
                val keyType = HostKey(hostname, key).type
                val trusted = trustedHostKey
                verificationFailure = when {
                    trusted == null -> StorageError.HostKeyUntrusted(host, port, keyType, fingerprint)
                    trusted.fingerprintSha256 != fingerprint -> StorageError.HostKeyChanged(
                        host, port, keyType, trusted.fingerprintSha256, fingerprint
                    )
                    else -> null
                }
                return when {
                    verificationFailure == null -> HostKeyRepository.OK
                    trusted == null -> HostKeyRepository.NOT_INCLUDED
                    else -> HostKeyRepository.CHANGED
                }
            }
            override fun add(key: HostKey?, userinfo: UserInfo?) = Unit
            override fun remove(host: String?, type: String?) = Unit
            override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
            override fun getKnownHostsRepositoryID(): String = "rusk-pinned-host"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        })
        val sess = jsch.getSession(username, host, port)
        if (authMethod == AuthMethod.PASSWORD) {
            sess.setPassword(password)
        }

        val config = Properties().apply {
            put("StrictHostKeyChecking", "yes")
            put("PreferredAuthentications", when (authMethod) {
                AuthMethod.SSH_KEY -> "publickey"
                AuthMethod.ANONYMOUS -> "none,password"
                AuthMethod.PASSWORD -> "password,keyboard-interactive"
            })
        }
        sess.setConfig(config)
        sess.timeout = timeoutSeconds * 1000
        val chan = try {
            sess.connect(timeoutSeconds * 1000)
            (sess.openChannel("sftp") as ChannelSftp).also { it.connect(timeoutSeconds * 1000) }
        } catch (ex: Exception) {
            sess.disconnect()
            verificationFailure?.let { throw HostKeyVerificationException(it) }
            throw ex
        }
        session = sess
        sftpChannel = chan
        DiagnosticLogger.info("SFTP", "Connected to $host:$port")
        return sess to chan
    }

    override suspend fun testConnection(): StorageResult<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, ch) = ensureConnected()
            ch.ls(toRemotePath(rootUri))
            StorageResult.Success("Connected via SFTP (host key verified)")
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun list(
        uri: String,
        showHidden: Boolean,
        offset: Int,
        limit: Int
    ): StorageResult<DirectoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, ch) = ensureConnected()
            val remotePath = toRemotePath(uri)
            val entries = ch.ls(remotePath)
                .filter { entry ->
                    val name = entry.filename
                    name != "." && name != ".." && (showHidden || !name.startsWith("."))
                }
            val start = offset.coerceIn(0, entries.size)
            val end = (start + limit).coerceIn(start, entries.size)
            val nodes = entries.subList(start, end).map { entry ->
                val name = entry.filename
                val attrs = entry.attrs
                val childPath = PathUtils.joinRemotePath(remotePath, name)
                val childUri = toUri(childPath)
                StorageNode(
                    id = childUri,
                    uri = childUri,
                    parentUri = uri,
                    name = name,
                    isDirectory = attrs.isDir,
                    sizeBytes = if (attrs.isDir) 0L else attrs.size,
                    mimeType = PathUtils.guessMimeType(name, attrs.isDir),
                    modifiedAtMs = attrs.mTime * 1000L,
                    permissions = attrs.permissionsString,
                    isHidden = name.startsWith("."),
                    isSymlink = attrs.isLink,
                    providerId = providerId,
                    storageKind = StorageKind.SFTP
                )
            }
            StorageResult.Success(DirectoryPage(nodes, hasMore = end < entries.size, totalHint = entries.size))
        }.getOrElse { ex ->
            resetConnection()
            StorageResult.Failure(mapError(ex))
        }
    }

    override suspend fun stat(uri: String): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, ch) = ensureConnected()
            val remotePath = toRemotePath(uri)
            val attrs = ch.lstat(remotePath)
            val name = remotePath.substringAfterLast('/').ifEmpty { "/" }
            StorageResult.Success(
                StorageNode(
                    id = uri,
                    uri = uri,
                    parentUri = PathUtils.parentOfRemotePath(remotePath)?.let { toUri(it) },
                    name = name,
                    isDirectory = attrs.isDir,
                    sizeBytes = if (attrs.isDir) 0L else attrs.size,
                    mimeType = PathUtils.guessMimeType(name, attrs.isDir),
                    modifiedAtMs = attrs.mTime * 1000L,
                    permissions = attrs.permissionsString,
                    isHidden = name.startsWith("."),
                    isSymlink = attrs.isLink,
                    providerId = providerId,
                    storageKind = StorageKind.SFTP
                )
            )
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun openRead(uri: String, offsetBytes: Long): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (sess, _) = ensureConnected()
                val dedicated = sess.openChannel("sftp") as ChannelSftp
                dedicated.connect(timeoutSeconds * 1000)
                val raw = dedicated.get(toRemotePath(uri), null, offsetBytes)
                StorageResult.Success<InputStream>(object : FilterInputStream(raw) {
                    override fun close() {
                        runCatching { super.close() }
                        runCatching { dedicated.disconnect() }
                    }
                })
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun openWrite(
        uri: String,
        sizeHintBytes: Long,
        appendOffsetBytes: Long
    ): StorageResult<OutputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val (sess, _) = ensureConnected()
            val dedicated = sess.openChannel("sftp") as ChannelSftp
            dedicated.connect(timeoutSeconds * 1000)
            val mode = if (appendOffsetBytes > 0L) ChannelSftp.RESUME else ChannelSftp.OVERWRITE
            val raw = dedicated.put(toRemotePath(uri), null, mode, appendOffsetBytes)
            StorageResult.Success<OutputStream>(object : FilterOutputStream(raw) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    out.write(b, off, len)
                }

                override fun close() {
                    runCatching { super.close() }
                    runCatching { dedicated.disconnect() }
                }
            })
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun createDirectory(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (_, ch) = ensureConnected()
                val path = PathUtils.joinRemotePath(toRemotePath(parentUri), name)
                ch.mkdir(path)
                stat(toUri(path))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun createFile(parentUri: String, name: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (_, ch) = ensureConnected()
                val path = PathUtils.joinRemotePath(toRemotePath(parentUri), name)
                ch.put(path).close()
                stat(toUri(path))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun rename(uri: String, newName: String): StorageResult<StorageNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (_, ch) = ensureConnected()
                val oldPath = toRemotePath(uri)
                val parent = PathUtils.parentOfRemotePath(oldPath) ?: "/"
                val newPath = PathUtils.joinRemotePath(parent, newName)
                ch.rename(oldPath, newPath)
                stat(toUri(newPath))
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    override suspend fun move(
        sourceUri: String,
        destinationParentUri: String,
        targetName: String
    ): StorageResult<StorageNode> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, ch) = ensureConnected()
            val oldPath = toRemotePath(sourceUri)
            val newPath = PathUtils.joinRemotePath(toRemotePath(destinationParentUri), targetName)
            ch.rename(oldPath, newPath)
            stat(toUri(newPath))
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    override suspend fun delete(uri: String, recursive: Boolean): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (_, ch) = ensureConnected()
                val path = toRemotePath(uri)
                val attrs = ch.lstat(path)
                if (attrs.isDir) {
                    if (recursive) deleteRecursive(ch, path) else ch.rmdir(path)
                } else {
                    ch.rm(path)
                }
                StorageResult.Success(Unit)
            }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
        }

    private fun deleteRecursive(ch: ChannelSftp, path: String) {
        for (entry in ch.ls(path)) {
            if (entry.filename == "." || entry.filename == "..") continue
            val child = PathUtils.joinRemotePath(path, entry.filename)
            if (entry.attrs.isDir) deleteRecursive(ch, child) else ch.rm(child)
        }
        ch.rmdir(path)
    }

    override suspend fun exists(uri: String): StorageResult<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, ch) = ensureConnected()
            try {
                ch.lstat(toRemotePath(uri))
                StorageResult.Success(true)
            } catch (e: SftpException) {
                if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) StorageResult.Success(false)
                else throw e
            }
        }.getOrElse { ex -> StorageResult.Failure(mapError(ex)) }
    }

    private fun mapError(ex: Throwable): StorageError = when (ex) {
        is HostKeyVerificationException -> ex.storageError
        is UnknownHostException -> StorageError.NetworkUnavailable("Host not found: $host")
        is ConnectException -> StorageError.ConnectionRefused("Connection refused by $host:$port")
        is SocketTimeoutException -> StorageError.Timeout("Timed out connecting to $host:$port")
        is JSchException -> when {
            ex.message?.contains("Auth fail", ignoreCase = true) == true ->
                StorageError.AuthFailed("SFTP authentication failed. Check username, password, or SSH key.")
            else -> StorageError.ProtocolError("SSH error: ${ex.message ?: "Connection failed"}")
        }
        is SftpException -> when (ex.id) {
            ChannelSftp.SSH_FX_NO_SUCH_FILE -> StorageError.NotFound("Remote item not found.")
            ChannelSftp.SSH_FX_PERMISSION_DENIED -> StorageError.PermissionDenied("Permission denied by SFTP server.")
            else -> StorageError.ProtocolError("SFTP error (${ex.id}): ${ex.message ?: "Operation failed"}")
        }
        else -> StorageError.IoError(ex.message ?: "SFTP operation failed.")
    }

    @Synchronized
    private fun resetConnection() = closeSync()

    @Synchronized
    private fun closeSync() {
        runCatching { sftpChannel?.disconnect() }
        runCatching { session?.disconnect() }
        sftpChannel = null
        session = null
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        closeSync()
    }

    private class HostKeyVerificationException(val storageError: StorageError) : RuntimeException(storageError.message)
}
