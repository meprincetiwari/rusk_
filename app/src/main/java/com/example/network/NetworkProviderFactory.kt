package com.example.network

import com.example.core.AuthMethod
import com.example.core.NetworkProtocol
import com.example.core.StorageProvider
import com.example.database.NetworkConnectionEntity
import com.example.database.RuskDao
import com.example.security.CredentialVault

class NetworkProviderFactory(
    private val dao: RuskDao,
    private val vault: CredentialVault
) {
    suspend fun createProvider(
        entity: NetworkConnectionEntity,
        timeoutSeconds: Int = 20,
        passwordOverride: String? = null,
        sshKeyOverride: String? = null,
        sshPassphraseOverride: String? = null
    ): StorageProvider {
        val protocol = runCatching { NetworkProtocol.valueOf(entity.protocol) }.getOrDefault(NetworkProtocol.SMB)
        val auth = runCatching { AuthMethod.valueOf(entity.authMethod) }.getOrDefault(AuthMethod.PASSWORD)
        val password = passwordOverride ?: vault.readSecret(CredentialVault.passwordKey(entity.id)).orEmpty()
        val sshKey = sshKeyOverride ?: vault.readSecret(CredentialVault.sshKeyKey(entity.id))
        val sshPass = sshPassphraseOverride ?: vault.readSecret(CredentialVault.sshPassphraseKey(entity.id))

        return when (protocol) {
            NetworkProtocol.SMB -> SmbStorageProvider(
                providerId = entity.id,
                displayName = entity.name,
                host = entity.host,
                port = entity.port,
                shareName = entity.shareName,
                rootPath = entity.rootPath,
                authMethod = auth,
                username = entity.username,
                password = password,
                domain = entity.domain,
                requireEncryption = entity.requireEncryption,
                timeoutSeconds = timeoutSeconds
            )
            NetworkProtocol.SFTP -> SftpStorageProvider(
                providerId = entity.id,
                displayName = entity.name,
                host = entity.host,
                port = entity.port,
                rootPath = entity.rootPath,
                authMethod = auth,
                username = entity.username,
                password = password,
                privateKeyPem = sshKey,
                keyPassphrase = sshPass,
                trustedHostKey = dao.getHostKey("${entity.host}:${entity.port}"),
                timeoutSeconds = timeoutSeconds
            )
            NetworkProtocol.WEBDAV_HTTPS, NetworkProtocol.WEBDAV_HTTP -> WebDavStorageProvider(
                providerId = entity.id,
                displayName = entity.name,
                host = entity.host,
                port = entity.port,
                useTls = protocol == NetworkProtocol.WEBDAV_HTTPS,
                rootPath = entity.rootPath,
                authMethod = auth,
                username = entity.username,
                password = password,
                timeoutSeconds = timeoutSeconds
            )
            NetworkProtocol.FTP, NetworkProtocol.FTPS -> FtpStorageProvider(
                providerId = entity.id,
                displayName = entity.name,
                host = entity.host,
                port = entity.port,
                useTls = protocol == NetworkProtocol.FTPS,
                rootPath = entity.rootPath,
                authMethod = auth,
                username = entity.username,
                password = password,
                timeoutSeconds = timeoutSeconds
            )
        }
    }
}
