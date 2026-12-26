package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Stop
import com.example.ui.components.RuskDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AuthMethod
import com.example.core.DiscoveredService
import com.example.core.NetworkProtocol
import com.example.core.StorageError
import com.example.database.HostKeyEntity
import com.example.database.NetworkConnectionEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.RuskHairline
import com.example.ui.components.SectionHeader
import com.example.ui.components.UnencryptedProtocolWarningDialog
import com.example.ui.components.protocolShortLabel
import com.example.ui.theme.RuskMonoSmallStyle
import com.example.ui.theme.RuskMonoStyle
import com.example.ui.theme.RuskWarnAmber

@Composable
fun NetworkScreen(
    connections: List<NetworkConnectionEntity>,
    hostKeys: List<HostKeyEntity>,
    discoveredServices: List<DiscoveredService>,
    isScanning: Boolean,
    discoveryError: String?,
    isTesting: Boolean,
    testResult: String?,
    testError: StorageError?,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onConnect: (NetworkConnectionEntity) -> Unit,
    onSave: (NetworkConnectionEntity, String, String, String) -> Unit,
    onTest: (NetworkConnectionEntity, String, String, String) -> Unit,
    onClearTestResult: () -> Unit,
    onRemove: (NetworkConnectionEntity) -> Unit,
    onForgetHostKey: (String) -> Unit,
    newIdProvider: () -> String,
    modifier: Modifier = Modifier
) {
    var editingEntity by remember { mutableStateOf<NetworkConnectionEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var prefillService by remember { mutableStateOf<DiscoveredService?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Network", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "SMB 2/3 · SFTP · WebDAV · FTP/FTPS",
                        style = RuskMonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(
                        onClick = { if (isScanning) onStopDiscovery() else onStartDiscovery() },
                        modifier = Modifier.testTag("network_scan_button")
                    ) {
                        Icon(
                            imageVector = if (isScanning) Icons.Outlined.Stop else Icons.Outlined.Radar,
                            contentDescription = if (isScanning) "Stop discovery" else "Discover local servers"
                        )
                    }
                    IconButton(
                        onClick = {
                            onClearTestResult()
                            editingEntity = null
                            prefillService = null
                            showForm = true
                        },
                        modifier = Modifier.testTag("network_add_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add server")
                    }
                }
            }
            RuskHairline()
            if (isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }

        if (discoveryError != null) {
            item {
                Text(
                    text = discoveryError,
                    style = MaterialTheme.typography.bodySmall,
                    color = RuskWarnAmber,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        if (discoveredServices.isNotEmpty()) {
            item { SectionHeader("Discovered on Local Network") }
            items(discoveredServices, key = { "${it.host}:${it.port}:${it.protocol}" }) { svc ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClearTestResult()
                            editingEntity = null
                            prefillService = svc
                            showForm = true
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Radar, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(svc.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${protocolShortLabel(svc.protocol)} · ${svc.host}:${svc.port}", style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        onClearTestResult()
                        editingEntity = null
                        prefillService = svc
                        showForm = true
                    }) {
                        Text("Add")
                    }
                }
                RuskHairline(modifier = Modifier.padding(start = 48.dp))
            }
        }

        item { SectionHeader("Saved Connections") }

        if (connections.isEmpty()) {
            item {
                EmptyStateView(
                    title = "No saved servers",
                    subtitle = "Connect manually to any SMB 2/3, SFTP, WebDAV, FTP, or FTPS server — or scan your local network.",
                    actionLabel = "Add Server",
                    onAction = {
                        onClearTestResult()
                        editingEntity = null
                        prefillService = null
                        showForm = true
                    }
                )
            }
        } else {
            items(connections, key = { it.id }) { conn ->
                var menuOpen by remember { mutableStateOf(false) }
                val protocol = runCatching { NetworkProtocol.valueOf(conn.protocol) }.getOrDefault(NetworkProtocol.SMB)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onConnect(conn) }
                        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
                        .testTag("network_conn_${conn.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lan,
                        contentDescription = protocol.displayName,
                        tint = if (protocol.isEncrypted) MaterialTheme.colorScheme.primary else RuskWarnAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(conn.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = if (protocol.isEncrypted) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = if (protocol.isEncrypted) "Encrypted" else "Unencrypted",
                                modifier = Modifier.size(13.dp),
                                tint = if (protocol.isEncrypted) MaterialTheme.colorScheme.primary else RuskWarnAmber
                            )
                        }
                        val endpoint = buildString {
                            append(protocolShortLabel(protocol))
                            append(" · ")
                            append(conn.host)
                            append(":")
                            append(conn.port)
                            if (conn.shareName.isNotBlank()) append("/${conn.shareName}")
                        }
                        Text(endpoint, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Connect") }, onClick = { menuOpen = false; onConnect(conn) })
                            DropdownMenuItem(
                                text = { Text("Edit") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                onClick = {
                                    menuOpen = false
                                    onClearTestResult()
                                    editingEntity = conn
                                    prefillService = null
                                    showForm = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Remove") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                                onClick = { menuOpen = false; onRemove(conn) }
                            )
                        }
                    }
                }
                RuskHairline(modifier = Modifier.padding(start = 52.dp))
            }
        }

        if (hostKeys.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                SectionHeader("Trusted SSH Host Keys")
            }
            items(hostKeys, key = { it.hostPort }) { key ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(key.hostPort, style = RuskMonoStyle)
                        Text(key.fingerprintSha256, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onForgetHostKey(key.hostPort) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Forget host key", modifier = Modifier.size(18.dp))
                    }
                }
                RuskHairline(modifier = Modifier.padding(start = 46.dp))
            }
        }
    }

    if (showForm) {
        NetworkConnectionDialog(
            initial = editingEntity,
            prefill = prefillService,
            newIdProvider = newIdProvider,
            isTesting = isTesting,
            testResult = testResult,
            testError = testError,
            onTest = onTest,
            onSave = { entity, pw, key, pass ->
                showForm = false
                onSave(entity, pw, key, pass)
            },
            onDismiss = { showForm = false; onClearTestResult() }
        )
    }
}

@Composable
private fun NetworkConnectionDialog(
    initial: NetworkConnectionEntity?,
    prefill: DiscoveredService?,
    newIdProvider: () -> String,
    isTesting: Boolean,
    testResult: String?,
    testError: StorageError?,
    onTest: (NetworkConnectionEntity, String, String, String) -> Unit,
    onSave: (NetworkConnectionEntity, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultProtocol = initial?.protocol?.let { runCatching { NetworkProtocol.valueOf(it) }.getOrNull() }
        ?: prefill?.protocol
        ?: NetworkProtocol.SMB

    var name by remember { mutableStateOf(initial?.name ?: prefill?.name ?: "") }
    var protocol by remember { mutableStateOf(defaultProtocol) }
    var host by remember { mutableStateOf(initial?.host ?: prefill?.host ?: "") }
    var portText by remember { mutableStateOf((initial?.port ?: prefill?.port ?: defaultProtocol.defaultPort).toString()) }
    var shareName by remember { mutableStateOf(initial?.shareName ?: "") }
    var rootPath by remember { mutableStateOf(initial?.rootPath ?: "/") }
    var authMethod by remember {
        mutableStateOf(
            initial?.authMethod?.let { runCatching { AuthMethod.valueOf(it) }.getOrNull() } ?: AuthMethod.PASSWORD
        )
    }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf(initial?.domain ?: "") }
    var sshKey by remember { mutableStateOf("") }
    var sshPassphrase by remember { mutableStateOf("") }
    var saveCreds by remember { mutableStateOf(initial?.saveCredentials ?: true) }
    var requireEncryption by remember { mutableStateOf(initial?.requireEncryption ?: true) }
    var showUnencryptedWarning by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val hostValue = host.trim()
    val validHost = hostValue.isNotEmpty() && !hostValue.contains('/') && !hostValue.any { it.isWhitespace() } &&
        (!hostValue.all { it.isDigit() || it == '.' } || (hostValue.split('.').size == 4 && hostValue.split('.').all { it.toIntOrNull()?.let { n -> n in 0..255 } == true }))
    val validPort = portText.toIntOrNull()?.let { it in 1..65535 } == true
    val validForm = validHost && validPort && (protocol != NetworkProtocol.SMB || shareName.isNotBlank())
    val connectionId = remember(initial?.id) { initial?.id ?: newIdProvider() }
    fun buildEntity(): NetworkConnectionEntity = NetworkConnectionEntity(
        id = connectionId,
        name = name.trim().ifEmpty { host.trim() },
        protocol = protocol.name,
        host = host.trim(),
        port = portText.toIntOrNull() ?: protocol.defaultPort,
        shareName = shareName.trim(),
        rootPath = rootPath.trim().ifEmpty { "/" },
        authMethod = authMethod.name,
        username = username.trim(),
        domain = domain.trim(),
        saveCredentials = saveCreds,
        requireEncryption = requireEncryption,
        allowUnencryptedWarningAccepted = initial?.allowUnencryptedWarningAccepted ?: false
    )

    fun guardEncryption(action: () -> Unit) {
        if (protocol.requiresUnencryptedWarning) {
            pendingAction = action
            showUnencryptedWarning = true
        } else {
            action()
        }
    }

    RuskDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Network Server" else "Edit Server") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NetworkProtocol.entries.forEach { proto ->
                        FilterChip(
                            selected = protocol == proto,
                            onClick = {
                                protocol = proto
                                portText = proto.defaultPort.toString()
                                if (proto != NetworkProtocol.SFTP && authMethod == AuthMethod.SSH_KEY) {
                                    authMethod = AuthMethod.PASSWORD
                                }
                            },
                            label = { Text(protocolShortLabel(proto)) }
                        )
                    }
                }
                if (protocol.requiresUnencryptedWarning) {
                    Surface(
                        color = RuskWarnAmber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RuskWarnAmber.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "${protocol.displayName} is unencrypted. Credentials and files travel in plaintext.",
                            style = MaterialTheme.typography.bodySmall,
                            color = RuskWarnAmber,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Connection name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP") }, supportingText = { Text("Example: 192.168.1.139") }, singleLine = true, modifier = Modifier.weight(1f).testTag("network_host_field"))
                    OutlinedTextField(value = portText, onValueChange = { portText = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true, modifier = Modifier.width(92.dp))
                }
                if (protocol == NetworkProtocol.SMB) {
                    OutlinedTextField(value = shareName, onValueChange = { shareName = it }, label = { Text("Shared folder name") }, supportingText = { Text("Use the Samba share name, not its Linux filesystem path.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("Domain / Workgroup (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { requireEncryption = !requireEncryption }) {
                        Checkbox(checked = requireEncryption, onCheckedChange = { requireEncryption = it })
                        Text("Require SMB 3 encryption & signing (recommended)", style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(value = rootPath, onValueChange = { rootPath = it }, label = { Text("Root path") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AuthMethod.entries
                        .filter { it != AuthMethod.SSH_KEY || protocol == NetworkProtocol.SFTP }
                        .forEach { method ->
                            FilterChip(
                                selected = authMethod == method,
                                onClick = { authMethod = method },
                                label = { Text(method.displayName) }
                            )
                        }
                }

                if (authMethod != AuthMethod.ANONYMOUS) {
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (authMethod == AuthMethod.PASSWORD) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(if (initial != null) "Password (leave blank to keep)" else "Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (authMethod == AuthMethod.SSH_KEY && protocol == NetworkProtocol.SFTP) {
                    OutlinedTextField(
                        value = sshKey,
                        onValueChange = { sshKey = it },
                        label = { Text("SSH private key (PEM/OpenSSH)") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sshPassphrase,
                        onValueChange = { sshPassphrase = it },
                        label = { Text("Key passphrase (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { saveCreds = !saveCreds }) {
                    Checkbox(checked = saveCreds, onCheckedChange = { saveCreds = it })
                    Text("Save encrypted credentials (Android Keystore)", style = MaterialTheme.typography.bodySmall)
                }

                if (host.isNotBlank() && !validHost) Text("Enter a full IP address or hostname without smb://", color = MaterialTheme.colorScheme.error)
                if (!validPort) Text("Port must be between 1 and 65535", color = MaterialTheme.colorScheme.error)
                if (isTesting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                testResult?.let {
                    Text(it, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.primary)
                }
                testError?.let {
                    ErrorBanner(error = it)
                }
                OutlinedButton(
                    onClick = { guardEncryption { onTest(buildEntity(), password, sshKey, sshPassphrase) } },
                    enabled = validForm && !isTesting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Test Connection")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { guardEncryption { onSave(buildEntity(), password, sshKey, sshPassphrase) } },
                enabled = validForm && !isTesting,
                modifier = Modifier.testTag("network_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showUnencryptedWarning) {
        UnencryptedProtocolWarningDialog(
            protocolName = protocol.displayName,
            onConfirm = {
                showUnencryptedWarning = false
                pendingAction?.invoke()
                pendingAction = null
            },
            onCancel = {
                showUnencryptedWarning = false
                pendingAction = null
            }
        )
    }
}
