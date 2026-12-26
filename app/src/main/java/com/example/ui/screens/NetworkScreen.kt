package com.example.ui.screens

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Switch
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "Close") }
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(if (initial == null) "New connection" else "Edit connection", style = MaterialTheme.typography.headlineSmall)
                        Text("Network storage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Outlined.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                RuskHairline()
                Column(Modifier.weight(1f).fillMaxWidth().widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ConnectionSection("Protocol", "Choose how to connect to your server.")
                    ConnectionChoice(protocol.displayName, NetworkProtocol.entries, { it.displayName }, enabled = !isTesting) { proto ->
                        if (protocol != proto) {
                            protocol = proto
                            portText = proto.defaultPort.toString()
                            if (proto != NetworkProtocol.SFTP && authMethod == AuthMethod.SSH_KEY) authMethod = AuthMethod.PASSWORD
                        }
                    }
                    if (protocol.requiresUnencryptedWarning) {
                        Text("Unencrypted connection. Credentials and files travel in plaintext.", style = MaterialTheme.typography.bodySmall, color = RuskWarnAmber)
                    }
                    RuskHairline()
                    ConnectionSection("Server", "Address and location")
                    ConnectionField(name, { name = it }, "Connection name (optional)", enabled = !isTesting)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ConnectionField(host, { host = it }, "Host / IP", Modifier.weight(1f).testTag("network_host_field"), enabled = !isTesting, isError = host.isNotBlank() && !validHost)
                        ConnectionField(portText, { portText = it.filter(Char::isDigit).take(5) }, "Port", Modifier.width(96.dp), enabled = !isTesting, isError = !validPort, keyboardType = KeyboardType.Number)
                    }
                    if (host.isNotBlank() && !validHost) Text("Enter a hostname or IP address without a URL scheme.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (!validPort) Text("Port must be between 1 and 65535.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (protocol == NetworkProtocol.SMB) {
                        ConnectionField(shareName, { shareName = it }, "Share name", enabled = !isTesting)
                        Text("Use the Samba share name, not the server filesystem path.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ConnectionField(domain, { domain = it }, "Domain / Workgroup (optional)", enabled = !isTesting)
                    }
                    ConnectionField(rootPath, { rootPath = it }, "Root path", enabled = !isTesting)
                    RuskHairline()
                    ConnectionSection("Authentication", "Credentials for this connection")
                    ConnectionChoice(authMethod.displayName, AuthMethod.entries.filter { it != AuthMethod.SSH_KEY || protocol == NetworkProtocol.SFTP }, { it.displayName }, enabled = !isTesting) { authMethod = it }
                    if (authMethod != AuthMethod.ANONYMOUS) {
                        ConnectionField(username, { username = it }, "Username", enabled = !isTesting)
                    }
                    if (authMethod == AuthMethod.PASSWORD) {
                        ConnectionField(password, { password = it }, if (initial != null) "Password (blank to keep)" else "Password", enabled = !isTesting, secret = true)
                    }
                    if (authMethod == AuthMethod.SSH_KEY && protocol == NetworkProtocol.SFTP) {
                        OutlinedTextField(value = sshKey, onValueChange = { sshKey = it }, label = { Text("SSH private key (PEM/OpenSSH)") }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth(), enabled = !isTesting, shape = RoundedCornerShape(12.dp))
                        ConnectionField(sshPassphrase, { sshPassphrase = it }, "Key passphrase (optional)", enabled = !isTesting, secret = true)
                    }
                    RuskHairline()
                    ConnectionSection("Security", "Connection and credential protection")
                    if (protocol == NetworkProtocol.SMB) {
                        ConnectionToggle("Require SMB 3 encryption", "Require encryption and signing (recommended)", requireEncryption, !isTesting) { requireEncryption = it }
                    }
                    ConnectionToggle("Save credentials", "Protected by Android Keystore", saveCreds, !isTesting) { saveCreds = it }
                    if (isTesting) LinearProgressIndicator(Modifier.fillMaxWidth())
                    testResult?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    testError?.let { ErrorBanner(error = it) }
                }
                RuskHairline()
                Row(Modifier.fillMaxWidth().widthIn(max = 640.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { guardEncryption { onTest(buildEntity(), password, sshKey, sshPassphrase) } }, enabled = validForm && !isTesting, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text(if (isTesting) "Testing…" else "Test connection") }
                    Button(onClick = { guardEncryption { onSave(buildEntity(), password, sshKey, sshPassphrase) } }, enabled = validForm && !isTesting, modifier = Modifier.weight(1f).testTag("network_save_button"), shape = RoundedCornerShape(12.dp)) { Text("Save server") }
                }
            }
        }
    }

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

@Composable
private fun ConnectionSection(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConnectionField(value: String, onChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, isError: Boolean = false,
    secret: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, modifier = modifier,
        enabled = enabled, isError = isError, singleLine = true, shape = RoundedCornerShape(12.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType))
}

@Composable
private fun <T> ConnectionChoice(selected: String, options: List<T>, label: (T) -> String, enabled: Boolean, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
            Text(selected, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { expanded = false; onSelect(option) })
            }
        }
    }
}

@Composable
private fun ConnectionToggle(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
