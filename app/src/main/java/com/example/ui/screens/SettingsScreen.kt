package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AppSettings
import com.example.core.PathUtils
import com.example.core.RustCoreBridge
import com.example.core.SortField
import com.example.core.ThemeMode
import com.example.core.ViewMode
import com.example.ui.components.RuskHairline
import com.example.ui.components.SectionHeader
import com.example.ui.theme.RuskMonoSmallStyle

@Composable
fun SettingsScreen(
    settings: AppSettings,
    hasAllFilesAccess: Boolean,
    cacheSizeBytes: Long,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onClearCache: () -> Unit,
    onClearCredentials: () -> Unit,
    onExportSettingsJson: () -> String,
    onImportSettingsJson: (String) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showExportDialog by remember { mutableStateOf(false) }
    var exportedJson by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Local-only configuration · Zero telemetry",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RuskHairline()
        }

        item {
            SectionHeader("Appearance")
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("Theme", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.displayName) },
                            modifier = Modifier.testTag("theme_chip_${mode.name}")
                        )
                    }
                }
            }
            ToggleSettingRow(
                title = "Compact density",
                subtitle = "Higher file-row density for faster scanning",
                checked = settings.compactDensity,
                onCheckedChange = { v -> onUpdateSettings { it.copy(compactDensity = v) } }
            )
            RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
        }

        item {
            SectionHeader("File Browser")
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Default view mode", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ViewMode.entries.forEach { vm ->
                        FilterChip(
                            selected = settings.defaultViewMode == vm,
                            onClick = { onUpdateSettings { it.copy(defaultViewMode = vm) } },
                            label = { Text(vm.displayName) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Default sort field", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SortField.entries.forEach { sf ->
                        FilterChip(
                            selected = settings.defaultSortField == sf,
                            onClick = { onUpdateSettings { it.copy(defaultSortField = sf) } },
                            label = { Text(sf.displayName) }
                        )
                    }
                }
            }
            ToggleSettingRow(
                title = "Folders first",
                subtitle = "Always group directories before files",
                checked = settings.foldersFirst,
                onCheckedChange = { v -> onUpdateSettings { it.copy(foldersFirst = v) } }
            )
            ToggleSettingRow(
                title = "Show hidden files",
                subtitle = "Display dotfiles starting with '.'",
                checked = settings.showHiddenFiles,
                onCheckedChange = { v -> onUpdateSettings { it.copy(showHiddenFiles = v) } }
            )
            RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
        }

        item {
            SectionHeader("Transfers & Network")
            ToggleSettingRow(
                title = "Wi-Fi only transfers",
                subtitle = "Pause network transfers on metered mobile connections",
                checked = settings.wifiOnlyTransfers,
                onCheckedChange = { v -> onUpdateSettings { it.copy(wifiOnlyTransfers = v) } }
            )
            ToggleSettingRow(
                title = "Auto-reconnect",
                subtitle = "Retry transient read failures with exponential backoff",
                checked = settings.autoReconnect,
                onCheckedChange = { v -> onUpdateSettings { it.copy(autoReconnect = v) } }
            )
            ToggleSettingRow(
                title = "Verify SHA-256 checksums",
                subtitle = "Validate transferred files before finalizing move/copy",
                checked = settings.verifyTransferChecksum,
                onCheckedChange = { v -> onUpdateSettings { it.copy(verifyTransferChecksum = v) } }
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Max concurrent transfers: ${settings.maxConcurrentTransfers}", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 4).forEach { n ->
                        FilterChip(
                            selected = settings.maxConcurrentTransfers == n,
                            onClick = { onUpdateSettings { it.copy(maxConcurrentTransfers = n) } },
                            label = { Text("$n") }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Network timeout: ${settings.networkTimeoutSeconds}s", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10, 20, 30, 60).forEach { s ->
                        FilterChip(
                            selected = settings.networkTimeoutSeconds == s,
                            onClick = { onUpdateSettings { it.copy(networkTimeoutSeconds = s) } },
                            label = { Text("${s}s") }
                        )
                    }
                }
            }
            RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
        }

        item {
            SectionHeader("Security & Storage")
            ActionSettingRow(
                title = "All Files Access",
                subtitle = if (hasAllFilesAccess) "Granted" else "Not granted — tap to configure in Android settings",
                onClick = onRequestAllFilesAccess
            )
            ToggleSettingRow(
                title = "Biometric app lock",
                subtitle = "Require device biometrics or PIN to open RUSK (disabled by default)",
                checked = settings.biometricLockEnabled,
                onCheckedChange = { v -> onUpdateSettings { it.copy(biometricLockEnabled = v) } }
            )
            ActionSettingRow(
                title = "Clear temporary cache",
                subtitle = "Current usage: ${PathUtils.formatBytes(cacheSizeBytes)}",
                onClick = onClearCache
            )
            ActionSettingRow(
                title = "Clear saved credentials",
                subtitle = "Removes encrypted passwords and SSH keys from Android Keystore",
                onClick = onClearCredentials
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Trash retention: ${settings.trashRetentionDays} days", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 14, 30, 90).forEach { days ->
                        FilterChip(
                            selected = settings.trashRetentionDays == days,
                            onClick = { onUpdateSettings { it.copy(trashRetentionDays = days) } },
                            label = { Text("${days}d") }
                        )
                    }
                }
            }
            RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
        }

        item {
            SectionHeader("Configuration & Diagnostics")
            ActionSettingRow(
                title = "Export settings (JSON)",
                subtitle = "Excludes all passwords, keys, and host-key entries",
                onClick = {
                    exportedJson = onExportSettingsJson()
                    showExportDialog = true
                }
            )
            ActionSettingRow(
                title = "Import settings (JSON)",
                subtitle = "Restore exported preferences",
                onClick = { importText = ""; showImportDialog = true }
            )
            ToggleSettingRow(
                title = "Local diagnostic logs",
                subtitle = "Redacts credentials automatically; never sent externally",
                checked = settings.diagnosticLoggingEnabled,
                onCheckedChange = { v -> onUpdateSettings { it.copy(diagnosticLoggingEnabled = v) } }
            )
            ActionSettingRow(
                title = "View diagnostic logs",
                subtitle = "Inspect redacted local event log",
                onClick = onOpenDiagnostics
            )
            ActionSettingRow(
                title = "Open-source licenses",
                subtitle = "SMBJ, JSch (mwiede), Commons Net/Compress, OkHttp, Media3, Coil, Room",
                onClick = onOpenLicenses
            )
            RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
        }

        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text("RUSK ${BuildConfig.VERSION_NAME}", style = RuskMonoSmallStyle)
                Text(
                    "Engine: ${RustCoreBridge.engineDescription()}",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Package: ${BuildConfig.APPLICATION_ID}",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Exported Settings (No Secrets)") },
            text = {
                OutlinedTextField(
                    value = exportedJson,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 14,
                    textStyle = RuskMonoSmallStyle,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = { TextButton(onClick = { showExportDialog = false }) { Text("Close") } }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Settings JSON") },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text("Paste exported JSON") },
                    minLines = 5,
                    maxLines = 10,
                    textStyle = RuskMonoSmallStyle,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportDialog = false
                        onImportSettingsJson(importText)
                    },
                    enabled = importText.isNotBlank()
                ) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionSettingRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
