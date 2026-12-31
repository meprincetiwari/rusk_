package com.example.ui.screens

import com.example.core.SortOrder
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AppSettings
import com.example.core.PathUtils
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
    onChangeBiometric: (Boolean) -> Unit,
    onAuthorizeFolder: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onClearCache: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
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
                    listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode || (mode == ThemeMode.DARK && settings.themeMode == ThemeMode.AMOLED),
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.displayName) },
                            modifier = Modifier.testTag("theme_chip_${mode.name}")
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Color theme", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("sage" to "Sage", "slate" to "Slate", "ocean" to "Ocean", "bronze" to "Bronze", "iris" to "Iris", "rose" to "Rose").forEach { (key, label) ->
                        FilterChip(selected = settings.accentStyle == key,
                            onClick = { onUpdateSettings { it.copy(accentStyle = key) } },
                            label = { Text(label) },
                            leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Folder, contentDescription = null, tint = com.example.ui.theme.ruskAccent(key, MaterialTheme.colorScheme.background.red < 0.5f), modifier = Modifier.size(20.dp)) })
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
                Text("Default view mode (file browser)", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                Spacer(Modifier.height(8.dp))
                Text("Default sort order", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortOrder.entries.forEach { order -> FilterChip(selected = settings.defaultSortOrder == order,
                        onClick = { onUpdateSettings { it.copy(defaultSortOrder = order) } }, label = { Text(order.displayName) }) }
                }
                Text("Images and Videos start newest-first. Change their order from the gallery menu.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                title = "Avoid mobile data",
                subtitle = "Network copies require Wi-Fi or Ethernet. If disconnected, retry when connected.",
                checked = settings.wifiOnlyTransfers,
                onCheckedChange = { v -> onUpdateSettings { it.copy(wifiOnlyTransfers = v) } }
            )
            ToggleSettingRow(
                title = "Extra file verification",
                subtitle = "Compare file contents after copying. Slower but safer. File moves are always verified when copied.",
                checked = settings.verifyTransferChecksum,
                onCheckedChange = { v -> onUpdateSettings { it.copy(verifyTransferChecksum = v) } }
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Network timeout: ${settings.networkTimeoutSeconds.coerceAtLeast(60)}s", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(60, 90, 120).forEach { s ->
                        FilterChip(
                            selected = settings.networkTimeoutSeconds.coerceAtLeast(60) == s,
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
            ActionSettingRow(title = "Authorize additional folder", subtitle = "Use Android’s folder picker only for a storage permission grant", onClick = onAuthorizeFolder)
            ToggleSettingRow(
                title = "App lock",
                subtitle = "Authenticate when enabling or disabling the lock and when returning to rusk_.",
                checked = settings.biometricLockEnabled,
                onCheckedChange = onChangeBiometric
            )
            ActionSettingRow(
                title = "Clear temporary cache",
                subtitle = "Current usage: ${PathUtils.formatBytes(cacheSizeBytes)}",
                onClick = onClearCache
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
            SectionHeader("About")
            ActionSettingRow(
                title = "Privacy Policy",
                subtitle = "How rusk_ handles files, credentials and privacy",
                onClick = { uriHandler.openUri("https://meprincetiwari.github.io/rusk_/privacy.html") }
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
                Text("rusk_ ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                Text("Private by design. No accounts or analytics.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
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
