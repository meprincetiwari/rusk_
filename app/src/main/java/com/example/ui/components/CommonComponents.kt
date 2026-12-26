package com.example.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.BreadcrumbSegment
import com.example.core.ConflictPolicy
import com.example.core.FileProperties
import com.example.core.PathUtils
import com.example.core.StorageError
import com.example.ui.theme.RuskMonoSmallStyle
import com.example.ui.theme.RuskMonoStyle
import com.example.ui.theme.RuskWarnAmber

@Composable
fun RuskHairline(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outline
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        trailing?.invoke()
    }
}

@Composable
fun BreadcrumbBar(
    segments: List<BreadcrumbSegment>,
    onSegmentClick: (BreadcrumbSegment) -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, seg ->
            val isLast = idx == segments.lastIndex
            Row(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clickable(enabled = !isLast) { onSegmentClick(seg) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = seg.label,
                    style = if (isLast) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                    color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isLast) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun ErrorBanner(
    error: StorageError,
    onRetry: (() -> Unit)? = null,
    onSecondary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = "Error",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = error.message,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (error.recoveryHint.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = error.recoveryHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                )
            }
            if (onRetry != null || (onSecondary != null && secondaryLabel != null)) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onRetry != null) {
                        TextButton(onClick = onRetry) { Text("Retry") }
                    }
                    if (onSecondary != null && secondaryLabel != null) {
                        TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                    }
                }
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    initialValue: String = "",
    label: String = "Name",
    confirmLabel: String = "Confirm",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    RuskDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("text_input_dialog_field")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("text_input_dialog_confirm")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun BatchRenameDialog(
    itemCount: Int,
    onConfirm: (prefix: String, suffix: String, startNumber: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var prefix by remember { mutableStateOf("item_") }
    var suffix by remember { mutableStateOf("") }
    var startText by remember { mutableStateOf("1") }
    RuskDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch rename ($itemCount items)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it },
                    label = { Text("Prefix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = suffix,
                    onValueChange = { suffix = it },
                    label = { Text("Suffix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it.filter(Char::isDigit) },
                    label = { Text("Start number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Preview: ${prefix}${startText.toIntOrNull() ?: 1}${suffix}.ext",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(prefix, suffix, startText.toIntOrNull() ?: 1) }) {
                Text("Rename all")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ConflictPolicyDialog(
    count: Int,
    allowReplace: Boolean,
    onSelect: (ConflictPolicy) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    RuskDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1) "Name already exists" else "$count name conflicts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose how to handle matching names. Other items will be pasted normally.", color = colors.onSurfaceVariant)
                val options = listOf(ConflictPolicy.KEEP_BOTH, ConflictPolicy.REPLACE, ConflictPolicy.SKIP)
                for (policy in options) {
                    if (policy == ConflictPolicy.REPLACE && !allowReplace) continue
                    val accent = if (policy == ConflictPolicy.REPLACE) colors.error else colors.primary
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(policy) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (policy == ConflictPolicy.KEEP_BOTH) accent.copy(alpha = 0.08f) else colors.surface,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(policy.displayName, style = MaterialTheme.typography.titleSmall, color = accent)
                                Text(when (policy) {
                                    ConflictPolicy.KEEP_BOTH -> "Use a unique name for the incoming item"
                                    ConflictPolicy.REPLACE -> "Overwrite the matching destination file"
                                    else -> "Leave matching items unchanged"
                                }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
                if (!allowReplace) Text("Replace is unavailable for folders, duplicate incoming names or an item copied onto itself.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PropertiesDialog(
    props: FileProperties,
    onComputeSha256: () -> Unit,
    onDismiss: () -> Unit
) {
    val node = props.node
    RuskDialog(
        onDismissRequest = onDismiss,
        title = { Text(node.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PropertyRow("Location", props.storageLabel)
                PropertyRow("Type", if (node.isDirectory) "Folder" else node.mimeType)
                if (!node.isDirectory) {
                    PropertyRow("Size", "${PathUtils.formatBytes(node.sizeBytes)} (${node.sizeBytes} B)", mono = true)
                    if (node.extension.isNotEmpty()) PropertyRow("Extension", ".${node.extension}", mono = true)
                }
                PropertyRow("Modified", PathUtils.formatTimestamp(node.modifiedAtMs), mono = true)
                node.createdAtMs?.let { PropertyRow("Created", PathUtils.formatTimestamp(it), mono = true) }
                node.permissions?.let { PropertyRow("Permissions", it, mono = true) }
                PropertyRow("Path", node.uri, mono = true)
                if (!node.isDirectory) {
                    Spacer(Modifier.height(4.dp))
                    RuskHairline()
                    Spacer(Modifier.height(4.dp))
                    if (props.sha256 != null) {
                        Text("SHA-256", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(props.sha256, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.primary)
                    } else {
                        OutlinedButton(onClick = onComputeSha256, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Calculate SHA-256 checksum")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun PropertyRow(label: String, value: String, mono: Boolean = false) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = if (mono) RuskMonoStyle else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HostKeyVerificationDialog(
    error: StorageError,
    onTrust: () -> Unit,
    onCancel: () -> Unit
) {
    val isChanged = error is StorageError.HostKeyChanged
    RuskDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = "Security Warning",
                tint = if (isChanged) MaterialTheme.colorScheme.error else RuskWarnAmber
            )
        },
        title = {
            Text(if (isChanged) "SSH Host Key Changed" else "Verify SSH Host Key")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(error.recoveryHint, style = MaterialTheme.typography.bodyMedium)
                when (error) {
                    is StorageError.HostKeyUntrusted -> {
                        Text("Server: ${error.host}:${error.port} (${error.keyType})", style = RuskMonoSmallStyle)
                        Text(error.fingerprint, style = RuskMonoStyle, color = MaterialTheme.colorScheme.primary)
                    }
                    is StorageError.HostKeyChanged -> {
                        Text("Previous:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(error.previousFingerprint, style = RuskMonoSmallStyle)
                        Text("New:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        Text(error.newFingerprint, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.error)
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onTrust,
                colors = if (isChanged) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                else ButtonDefaults.buttonColors()
            ) {
                Text(if (isChanged) "Replace & Trust" else "Trust & Continue")
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
    )
}

@Composable
fun UnencryptedProtocolWarningDialog(
    protocolName: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    RuskDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(Icons.Outlined.WarningAmber, contentDescription = "Unencrypted", tint = RuskWarnAmber)
        },
        title = { Text("Unencrypted Connection") },
        text = {
            Text(
                "$protocolName transmits usernames, passwords, and file contents without encryption. " +
                    "Use SMB 2/3, SFTP, HTTPS WebDAV, or FTPS whenever available.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text("Proceed Anyway", fontWeight = FontWeight.Medium) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}
