package com.example.ui.screens

import com.example.ui.components.CompactFileVisual
import androidx.compose.material.icons.outlined.PlayArrow
import com.example.ui.components.FastScrollRail
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.example.ui.components.RuskMediaDecoder
import com.example.ui.components.MediaThumbnail
import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import com.example.ui.components.RuskDialog
import com.example.ui.components.RuskDeleteOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ClipboardState
import com.example.PaneState
import com.example.core.FileCategory
import com.example.core.NetworkProtocol
import com.example.core.PathUtils
import com.example.core.SortField
import com.example.core.SortOrder
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.core.StorageVolumeInfo
import com.example.core.ViewMode
import com.example.database.BookmarkEntity
import com.example.database.NetworkConnectionEntity
import com.example.database.RecentEntryEntity
import com.example.database.SafGrantEntity
import com.example.ui.components.BatchRenameDialog
import com.example.ui.components.BreadcrumbBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.RuskHairline
import com.example.ui.components.SectionHeader
import com.example.ui.components.TextInputDialog
import com.example.ui.components.iconForNode
import com.example.ui.components.protocolShortLabel
import com.example.ui.components.tintForNode
import com.example.ui.theme.RuskMonoSmallStyle
import com.example.ui.theme.RuskMonoStyle
import java.io.File

@Composable
fun FilesHubScreen(
    volumes: List<StorageVolumeInfo>,
    hasAllFilesAccess: Boolean,
    savedConnections: List<NetworkConnectionEntity>,
    bookmarks: List<BookmarkEntity>,
    recents: List<RecentEntryEntity>,
    safGrants: List<SafGrantEntity>,
    trashCount: Int,
    onRequestAllFilesAccess: () -> Unit,
    onPickSafFolder: () -> Unit,
    onOpenVolume: (StorageVolumeInfo) -> Unit,
    onOpenLocalPath: (String, String) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenNetworkConnection: (NetworkConnectionEntity) -> Unit,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onOpenSafGrant: (SafGrantEntity) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenAnalyzer: () -> Unit,
    onNavigateNetworkTab: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                    Text(
                        text = "rusk_",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Local. Network. Native.",
                        style = RuskMonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("hub_search_button")
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search files")
                    }
                }
            }
            RuskHairline()
        }

        if (!hasAllFilesAccess) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.small
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "All Files Access is off",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "RUSK needs All Files Access to browse shared folders directly. You can also authorize specific folders with the system picker.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onRequestAllFilesAccess,
                                modifier = Modifier.testTag("grant_all_files_button")
                            ) {
                                Text("Grant Access")
                            }
                            OutlinedButton(onClick = onPickSafFolder) {
                                Text("Pick Folder")
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader("Storage Volumes") }
        items(volumes, key = { it.id }) { vol ->
            VolumeRow(volume = vol, onClick = { onOpenVolume(vol) })
            RuskHairline(modifier = Modifier.padding(start = 56.dp))
        }

        if (safGrants.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                SectionHeader("Authorized Folders")
            }
            items(safGrants, key = { it.treeUri }) { grant ->
                SimpleLocationRow(
                    icon = Icons.Outlined.FolderOpen,
                    title = grant.label,
                    subtitle = "System folder grant",
                    onClick = { onOpenSafGrant(grant) }
                )
                RuskHairline(modifier = Modifier.padding(start = 56.dp))
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            SectionHeader("Quick Locations")
        }
        item {
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).absolutePath
            val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).absolutePath
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactCategoryCell(
                        icon = Icons.Outlined.Download,
                        label = "Downloads",
                        onClick = { onOpenLocalPath(downloads, "Downloads") },
                        modifier = Modifier.weight(1f)
                    )
                    CompactCategoryCell(
                        icon = Icons.Outlined.Description,
                        label = "Documents",
                        onClick = { onOpenLocalPath(docs, "Documents") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactCategoryCell(
                        icon = Icons.Outlined.Image,
                        label = "Images",
                        onClick = { onOpenCategory(FileCategory.IMAGES) },
                        modifier = Modifier.weight(1f)
                    )
                    CompactCategoryCell(
                        icon = Icons.Outlined.VideoFile,
                        label = "Videos",
                        onClick = { onOpenCategory(FileCategory.VIDEOS) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactCategoryCell(
                        icon = Icons.Outlined.AudioFile,
                        label = "Audio",
                        onClick = { onOpenCategory(FileCategory.AUDIO) },
                        modifier = Modifier.weight(1f)
                    )
                    CompactCategoryCell(
                        icon = Icons.Outlined.FolderZip,
                        label = "Archives",
                        onClick = { onOpenCategory(FileCategory.ARCHIVES) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactCategoryCell(
                        icon = Icons.Outlined.Android,
                        label = "APKs",
                        onClick = { onOpenCategory(FileCategory.APKS) },
                        modifier = Modifier.weight(1f)
                    )
                    CompactCategoryCell(
                        icon = Icons.Outlined.FolderOpen,
                        label = "Camera",
                        onClick = {
                            val camera = File(dcim, "Camera")
                            onOpenLocalPath(if (camera.isDirectory) camera.absolutePath else dcim, "Camera")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            SectionHeader(
                title = "Network Storage",
                trailing = {
                    TextButton(onClick = onNavigateNetworkTab) { Text("Manage") }
                }
            )
        }
        if (savedConnections.isEmpty()) {
            item {
                SimpleLocationRow(
                    icon = Icons.Outlined.Lan,
                    title = "Add SMB, SFTP, WebDAV, or FTP server",
                    subtitle = "No saved servers yet",
                    onClick = onNavigateNetworkTab
                )
            }
        } else {
            items(savedConnections.take(4), key = { it.id }) { conn ->
                val proto = runCatching { NetworkProtocol.valueOf(conn.protocol) }.getOrDefault(NetworkProtocol.SMB)
                SimpleLocationRow(
                    icon = Icons.Outlined.Lan,
                    title = conn.name,
                    subtitle = "${protocolShortLabel(proto)} · ${conn.host}:${conn.port}",
                    monoSubtitle = true,
                    onClick = { onOpenNetworkConnection(conn) }
                )
                RuskHairline(modifier = Modifier.padding(start = 56.dp))
            }
        }

        if (bookmarks.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                SectionHeader("Favorites")
            }
            items(bookmarks.take(6), key = { it.uri }) { bm ->
                SimpleLocationRow(
                    icon = Icons.Outlined.BookmarkBorder,
                    title = bm.label,
                    subtitle = bm.uri,
                    monoSubtitle = true,
                    onClick = { onOpenBookmark(bm) }
                )
                RuskHairline(modifier = Modifier.padding(start = 56.dp))
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            SectionHeader("Tools")
            SimpleLocationRow(
                icon = Icons.Outlined.Analytics,
                title = "Storage Analysis",
                subtitle = "Breakdown, large files, empty folders, duplicates",
                onClick = onOpenAnalyzer
            )
            RuskHairline(modifier = Modifier.padding(start = 56.dp))
            SimpleLocationRow(
                icon = Icons.Outlined.DeleteOutline,
                title = "Trash",
                subtitle = if (trashCount == 0) "Empty" else "$trashCount item(s)",
                onClick = onOpenTrash
            )
            RuskHairline(modifier = Modifier.padding(start = 56.dp))
            SimpleLocationRow(
                icon = Icons.Outlined.History,
                title = "Recent Files",
                subtitle = if (recents.isEmpty()) "No recently opened files" else "${recents.size} recent item(s)",
                onClick = {
                    val downloads = File(Environment.getExternalStorageDirectory().absolutePath).absolutePath
                    onOpenLocalPath(downloads, "Internal Storage")
                }
            )
        }
    }
}

@Composable
private fun VolumeRow(volume: StorageVolumeInfo, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("volume_row_${volume.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (volume.isRemovable) Icons.Outlined.SdStorage else Icons.Outlined.Storage,
            contentDescription = volume.label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = volume.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                volume.capacity?.let { cap ->
                    Text(
                        text = "${PathUtils.formatBytes(cap.availableBytes)} free",
                        style = RuskMonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            volume.capacity?.let { cap ->
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    drawStopIndicator = {}, gapSize = 0.dp,
                    progress = { cap.usageFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${PathUtils.formatBytes(cap.usedBytes)} / ${PathUtils.formatBytes(cap.totalBytes)}",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CompactCategoryCell(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag("category_$label"),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SimpleLocationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    monoSubtitle: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            modifier = Modifier.size(22.dp),
            tint = if (icon == Icons.Outlined.Lan || icon == Icons.Outlined.Analytics ||
                icon == Icons.Outlined.DeleteOutline || icon == Icons.Outlined.History)
                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = if (monoSubtitle) RuskMonoSmallStyle else MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun FileBrowserScreen(
    primaryPane: PaneState,
    secondaryPane: PaneState,
    dualPaneEnabled: Boolean,
    showDualPaneToggle: Boolean,
    activePaneIndex: Int,
    clipboard: ClipboardState?,
    compactDensity: Boolean,
    onBack: () -> Unit,
    onSelectActivePane: (Int) -> Unit,
    onToggleDualPane: () -> Unit,
    onOpenNode: (StorageNode, Int) -> Unit,
    onNavigateUri: (String, Int) -> Unit,
    onRefresh: (Int) -> Unit,
    onOpenSearch: () -> Unit,
    onSortChange: (SortField, SortOrder, Int) -> Unit,
    onCycleViewMode: (Int) -> Unit,
    onToggleHidden: (Int) -> Unit,
    onToggleSelect: (String, Int) -> Unit,
    onSelectAll: (Int) -> Unit,
    onInvertSelection: (Int) -> Unit,
    onClearSelection: (Int) -> Unit,
    onCreateFolder: (String, Int) -> Unit,
    onCreateFile: (String, Int) -> Unit,
    onUploadFiles: (Int) -> Unit,
    onRename: (StorageNode, String, Int) -> Unit,
    onBatchRename: (String, String, Int) -> Unit,
    onDuplicate: (StorageNode) -> Unit,
    onCopy: (List<StorageNode>) -> Unit,
    onCut: (List<StorageNode>) -> Unit,
    onPaste: (Int) -> Unit,
    onDelete: (List<StorageNode>, Boolean) -> Unit,
    onBookmark: (StorageNode) -> Unit,
    onProperties: (StorageNode) -> Unit,
    onShare: (StorageNode) -> Unit,
    onOpenWith: (StorageNode) -> Unit,
    onCompressZip: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (dualPaneEnabled && showDualPaneToggle) {
        Row(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onSelectActivePane(0) }
            ) {
                SingleBrowserPane(
                    pane = primaryPane,
                    paneIndex = 0,
                    isActivePane = activePaneIndex == 0,
                    showDualPaneToggle = true,
                    dualPaneEnabled = true,
                    clipboard = clipboard,
                    compactDensity = compactDensity,
                    onBack = onBack,
                    onToggleDualPane = onToggleDualPane,
                    onOpenNode = { onOpenNode(it, 0) },
                    onNavigateUri = { onNavigateUri(it, 0) },
                    onRefresh = { onRefresh(0) },
                    onOpenSearch = onOpenSearch,
                    onSortChange = { f, o -> onSortChange(f, o, 0) },
                    onCycleViewMode = { onCycleViewMode(0) },
                    onToggleHidden = { onToggleHidden(0) },
                    onToggleSelect = { onToggleSelect(it, 0) },
                    onSelectAll = { onSelectAll(0) },
                    onInvertSelection = { onInvertSelection(0) },
                    onClearSelection = { onClearSelection(0) },
                    onCreateFolder = { onCreateFolder(it, 0) },
                    onCreateFile = { onCreateFile(it, 0) },
                    onUploadFiles = { onUploadFiles(0) },
                    onRename = { n, s -> onRename(n, s, 0) },
                    onBatchRename = onBatchRename,
                    onDuplicate = onDuplicate,
                    onCopy = onCopy,
                    onCut = onCut,
                    onPaste = { onPaste(0) },
                    onDelete = onDelete,
                    onBookmark = onBookmark,
                    onProperties = onProperties,
                    onShare = onShare,
                    onOpenWith = onOpenWith,
                    onCompressZip = onCompressZip
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outline)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onSelectActivePane(1) }
            ) {
                SingleBrowserPane(
                    pane = secondaryPane,
                    paneIndex = 1,
                    isActivePane = activePaneIndex == 1,
                    showDualPaneToggle = false,
                    dualPaneEnabled = true,
                    clipboard = clipboard,
                    compactDensity = compactDensity,
                    onBack = onBack,
                    onToggleDualPane = onToggleDualPane,
                    onOpenNode = { onOpenNode(it, 1) },
                    onNavigateUri = { onNavigateUri(it, 1) },
                    onRefresh = { onRefresh(1) },
                    onOpenSearch = onOpenSearch,
                    onSortChange = { f, o -> onSortChange(f, o, 1) },
                    onCycleViewMode = { onCycleViewMode(1) },
                    onToggleHidden = { onToggleHidden(1) },
                    onToggleSelect = { onToggleSelect(it, 1) },
                    onSelectAll = { onSelectAll(1) },
                    onInvertSelection = { onInvertSelection(1) },
                    onClearSelection = { onClearSelection(1) },
                    onCreateFolder = { onCreateFolder(it, 1) },
                    onCreateFile = { onCreateFile(it, 1) },
                    onUploadFiles = { onUploadFiles(1) },
                    onRename = { n, s -> onRename(n, s, 1) },
                    onBatchRename = onBatchRename,
                    onDuplicate = onDuplicate,
                    onCopy = onCopy,
                    onCut = onCut,
                    onPaste = { onPaste(1) },
                    onDelete = onDelete,
                    onBookmark = onBookmark,
                    onProperties = onProperties,
                    onShare = onShare,
                    onOpenWith = onOpenWith,
                    onCompressZip = onCompressZip
                )
            }
        }
    } else {
        SingleBrowserPane(
            pane = primaryPane,
            paneIndex = 0,
            isActivePane = true,
            showDualPaneToggle = showDualPaneToggle,
            dualPaneEnabled = dualPaneEnabled,
            clipboard = clipboard,
            compactDensity = compactDensity,
            onBack = onBack,
            onToggleDualPane = onToggleDualPane,
            onOpenNode = { onOpenNode(it, 0) },
            onNavigateUri = { onNavigateUri(it, 0) },
            onRefresh = { onRefresh(0) },
            onOpenSearch = onOpenSearch,
            onSortChange = { f, o -> onSortChange(f, o, 0) },
            onCycleViewMode = { onCycleViewMode(0) },
            onToggleHidden = { onToggleHidden(0) },
            onToggleSelect = { onToggleSelect(it, 0) },
            onSelectAll = { onSelectAll(0) },
            onInvertSelection = { onInvertSelection(0) },
            onClearSelection = { onClearSelection(0) },
            onCreateFolder = { onCreateFolder(it, 0) },
            onCreateFile = { onCreateFile(it, 0) },
                    onUploadFiles = { onUploadFiles(0) },
            onRename = { n, s -> onRename(n, s, 0) },
            onBatchRename = onBatchRename,
            onDuplicate = onDuplicate,
            onCopy = onCopy,
            onCut = onCut,
            onPaste = { onPaste(0) },
            onDelete = onDelete,
            onBookmark = onBookmark,
            onProperties = onProperties,
            onShare = onShare,
            onOpenWith = onOpenWith,
            onCompressZip = onCompressZip,
            modifier = modifier
        )
    }
}

@Composable
private fun SingleBrowserPane(
    pane: PaneState,
    paneIndex: Int,
    isActivePane: Boolean,
    showDualPaneToggle: Boolean,
    dualPaneEnabled: Boolean,
    clipboard: ClipboardState?,
    compactDensity: Boolean,
    onBack: () -> Unit,
    onToggleDualPane: () -> Unit,
    onOpenNode: (StorageNode) -> Unit,
    onNavigateUri: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onSortChange: (SortField, SortOrder) -> Unit,
    onCycleViewMode: () -> Unit,
    onToggleHidden: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFile: (String) -> Unit,
    onUploadFiles: () -> Unit,
    onRename: (StorageNode, String) -> Unit,
    onBatchRename: (String, String, Int) -> Unit,
    onDuplicate: (StorageNode) -> Unit,
    onCopy: (List<StorageNode>) -> Unit,
    onCut: (List<StorageNode>) -> Unit,
    onPaste: () -> Unit,
    onDelete: (List<StorageNode>, Boolean) -> Unit,
    onBookmark: (StorageNode) -> Unit,
    onProperties: (StorageNode) -> Unit,
    onShare: (StorageNode) -> Unit,
    onOpenWith: (StorageNode) -> Unit,
    onCompressZip: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    val canUpload = !pane.isReadOnly && pane.storageKind in setOf(StorageKind.SMB, StorageKind.SFTP, StorageKind.WEBDAV, StorageKind.FTP, StorageKind.FTPS)
    var showNewFolder by remember { mutableStateOf(false) }
    var showNewFile by remember { mutableStateOf(false) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<StorageNode?>(null) }
    var deleteTargets by remember { mutableStateOf<List<StorageNode>?>(null) }
    var permanentDelete by remember { mutableStateOf(!pane.supportsTrash) }

    val selectedNodes = remember(pane.items, pane.selectedUris) {
        pane.items.filter { it.uri in pane.selectedUris }
    }
    val hasSelection = selectedNodes.isNotEmpty()
    val gridState = key(pane.currentUri, pane.sortField, pane.sortOrder) { rememberLazyGridState() }
    val listState = key(pane.currentUri, pane.sortField, pane.sortOrder) { rememberLazyListState() }
    val breadcrumbs = remember(pane.currentUri, pane.rootUri, pane.providerLabel) {
        PathUtils.buildBreadcrumbs(pane.currentUri, pane.rootUri, pane.providerLabel)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Active toolbar (switches to contextual multi-select bar when items are selected)
        Surface(
            color = if (hasSelection) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ) {
            if (hasSelection) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClearSelection) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                    }
                    Text(
                        text = "${selectedNodes.size}",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onCopy(selectedNodes) }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy")
                    }
                    IconButton(onClick = { onCut(selectedNodes) }) {
                        Icon(Icons.Outlined.ContentCut, contentDescription = "Cut")
                    }
                    IconButton(onClick = {
                        permanentDelete = !pane.supportsTrash
                        deleteTargets = selectedNodes
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete")
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More actions")
                        }
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            DropdownMenuItem(
                                text = { Text("Select all") },
                                leadingIcon = { Icon(Icons.Outlined.SelectAll, null) },
                                onClick = { showOverflow = false; onSelectAll() }
                            )
                            DropdownMenuItem(
                                text = { Text("Invert selection") },
                                leadingIcon = { Icon(Icons.Outlined.CheckBox, null) },
                                onClick = { showOverflow = false; onInvertSelection() }
                            )
                            if (selectedNodes.size == 1) {
                                val single = selectedNodes.first()
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                                    onClick = { showOverflow = false; renameTarget = single }
                                )
                                DropdownMenuItem(
                                    text = { Text("Duplicate") },
                                    leadingIcon = { Icon(Icons.Outlined.FileCopy, null) },
                                    onClick = { showOverflow = false; onDuplicate(single) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Properties") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, null) },
                                    onClick = { showOverflow = false; onProperties(single) }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Batch rename") },
                                    leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                                    onClick = { showOverflow = false; showBatchRename = true }
                                )
                            }
                            if (pane.storageKind == StorageKind.LOCAL) {
                                DropdownMenuItem(
                                    text = { Text("Compress to ZIP") },
                                    leadingIcon = { Icon(Icons.Outlined.Archive, null) },
                                    onClick = { showOverflow = false; showCompressDialog = true }
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("browser_back_$paneIndex")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = breadcrumbs.lastOrNull()?.label ?: pane.providerLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isActivePane) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pane.storageKind != StorageKind.LOCAL) {
                            Text(
                                text = pane.storageKind.name,
                                style = RuskMonoSmallStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (clipboard != null && !pane.isReadOnly) {
                        IconButton(onClick = onPaste, enabled = !pane.isLoading && pane.error == null) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste")
                        }
                    }
                    if (canUpload) {
                        IconButton(onClick = onUploadFiles, enabled = !pane.isLoading && pane.error == null,
                            modifier = Modifier.testTag("browser_upload_$paneIndex")) {
                            Icon(Icons.Outlined.Add, contentDescription = "Upload files",
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search")
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Outlined.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortField.entries.forEach { field ->
                                DropdownMenuItem(
                                    text = {
                                        val suffix = if (pane.sortField == field) {
                                            if (pane.sortOrder == SortOrder.ASC) " ↑" else " ↓"
                                        } else ""
                                        Text("${field.displayName}$suffix")
                                    },
                                    onClick = {
                                        val nextOrder = if (pane.sortField == field && pane.sortOrder == SortOrder.ASC) {
                                            SortOrder.DESC
                                        } else SortOrder.ASC
                                        showSortMenu = false
                                        onSortChange(field, nextOrder)
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = onCycleViewMode) {
                        Icon(
                            imageVector = if (pane.viewMode == ViewMode.GRID) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                            contentDescription = "Toggle layout"
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            if (canUpload) DropdownMenuItem(
                                text = { Text("Upload files") },
                                leadingIcon = { Icon(Icons.Outlined.UploadFile, null) },
                                onClick = { showOverflow = false; onUploadFiles() }
                            )
                            DropdownMenuItem(
                                text = { Text("New folder") },
                                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) },
                                onClick = { showOverflow = false; showNewFolder = true }
                            )
                            DropdownMenuItem(
                                text = { Text("New file") },
                                leadingIcon = { Icon(Icons.Outlined.NoteAdd, null) },
                                onClick = { showOverflow = false; showNewFile = true }
                            )
                            DropdownMenuItem(
                                text = { Text(if (pane.showHidden) "Hide dotfiles" else "Show hidden files") },
                                leadingIcon = {
                                    Icon(if (pane.showHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null)
                                },
                                onClick = { showOverflow = false; onToggleHidden() }
                            )
                            DropdownMenuItem(
                                text = { Text("Refresh") },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                                onClick = { showOverflow = false; onRefresh() }
                            )
                            if (showDualPaneToggle) {
                                DropdownMenuItem(
                                    text = { Text(if (dualPaneEnabled) "Single pane" else "Dual pane") },
                                    leadingIcon = { Icon(Icons.Outlined.VerticalSplit, null) },
                                    onClick = { showOverflow = false; onToggleDualPane() }
                                )
                            }
                        }
                    }
                }
            }
        }

        RuskHairline()
        BreadcrumbBar(
            segments = breadcrumbs,
            onSegmentClick = { seg -> onNavigateUri(seg.uri) }
        )
        RuskHairline()

        if (pane.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (pane.error != null) {
            Box(modifier = Modifier.padding(16.dp)) {
                ErrorBanner(error = pane.error, onRetry = onRefresh)
            }
        } else if (!pane.isLoading && pane.items.isEmpty()) {
            EmptyStateView(
                title = "Empty folder",
                subtitle = if (canUpload) "Upload files from your device or create a folder." else "Create a new folder or paste files here.",
                actionLabel = if (canUpload) "Upload files" else "New folder",
                onAction = { if (canUpload) onUploadFiles() else showNewFolder = true }
            )
        } else {
            Box(Modifier.weight(1f)) {
            when (pane.viewMode) {
                ViewMode.GRID -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(pane.items, key = { it.uri }) { node ->
                            val isSelected = node.uri in pane.selectedUris
                            FileGridTile(
                                node = node,
                                selected = isSelected,
                                onClick = {
                                    if (hasSelection) onToggleSelect(node.uri) else onOpenNode(node)
                                },
                                onLongClick = { onToggleSelect(node.uri) }
                            )
                        }
                    }
                }
                ViewMode.COMPACT_LIST, ViewMode.DETAILED_LIST -> {
                    val detailed = pane.viewMode == ViewMode.DETAILED_LIST
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(pane.items, key = { it.uri }) { node ->
                            val isSelected = node.uri in pane.selectedUris
                            FileRow(
                                node = node,
                                selected = isSelected,
                                detailed = detailed,
                                compact = compactDensity,
                                onClick = {
                                    if (hasSelection) onToggleSelect(node.uri) else onOpenNode(node)
                                },
                                onLongClick = { onToggleSelect(node.uri) },
                                onRename = { renameTarget = node },
                                onCopy = { onCopy(listOf(node)) },
                                onCut = { onCut(listOf(node)) },
                                onDelete = {
                                    permanentDelete = !pane.supportsTrash
                                    deleteTargets = listOf(node)
                                },
                                onBookmark = { onBookmark(node) },
                                onProperties = { onProperties(node) },
                                onShare = { onShare(node) },
                                onOpenWith = { onOpenWith(node) }
                            )
                            RuskHairline(modifier = Modifier.padding(start = 52.dp))
                        }
                    }
                }
            }
            if (pane.items.size > 30) {
                val position = if (pane.viewMode == ViewMode.GRID) {
                    if (!gridState.canScrollForward) pane.items.lastIndex else gridState.firstVisibleItemIndex
                } else { if (!listState.canScrollForward) pane.items.lastIndex else listState.firstVisibleItemIndex }
                FastScrollRail(pane.items.size, position, { index ->
                    if (pane.viewMode == ViewMode.GRID) gridState.requestScrollToItem(index) else listState.requestScrollToItem(index)
                }, Modifier.align(Alignment.CenterEnd).padding(end = 3.dp))
            }
            }
        }
    }

    if (showNewFolder) {
        TextInputDialog(
            title = "New folder",
            label = "Folder name",
            confirmLabel = "Create",
            onConfirm = { name -> showNewFolder = false; onCreateFolder(name) },
            onDismiss = { showNewFolder = false }
        )
    }
    if (showNewFile) {
        TextInputDialog(
            title = "New file",
            label = "File name",
            confirmLabel = "Create",
            onConfirm = { name -> showNewFile = false; onCreateFile(name) },
            onDismiss = { showNewFile = false }
        )
    }
    renameTarget?.let { target ->
        TextInputDialog(
            title = "Rename",
            initialValue = target.name,
            label = "New name",
            confirmLabel = "Rename",
            onConfirm = { name -> renameTarget = null; onRename(target, name) },
            onDismiss = { renameTarget = null }
        )
    }
    if (showBatchRename) {
        BatchRenameDialog(
            itemCount = selectedNodes.size,
            onConfirm = { p, s, start -> showBatchRename = false; onBatchRename(p, s, start) },
            onDismiss = { showBatchRename = false }
        )
    }
    if (showCompressDialog) {
        TextInputDialog(
            title = "Create ZIP archive",
            initialValue = "archive.zip",
            label = "Archive filename",
            confirmLabel = "Compress",
            onConfirm = { name -> showCompressDialog = false; onCompressZip(name) },
            onDismiss = { showCompressDialog = false }
        )
    }
    deleteTargets?.let { targets ->
        RuskDialog(
            onDismissRequest = { deleteTargets = null },
            title = { Text(if (permanentDelete) "Delete permanently?" else "Move to Trash?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (targets.size == 1) "'${targets.first().name}'" else "${targets.size} selected items",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!pane.supportsTrash) {
                        Text(
                            text = "This storage provider does not support a recycle bin. Deletion cannot be undone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        RuskDeleteOptions(permanentDelete, { permanentDelete = it })
                    }
                }
            },
            confirmButton = {
                Button(colors = if (permanentDelete || !pane.supportsTrash) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(), onClick = {
                    val list = targets
                    val perm = permanentDelete || !pane.supportsTrash
                    deleteTargets = null
                    onDelete(list, perm)
                }) {
                    Text(if (permanentDelete || !pane.supportsTrash) "Delete" else "Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    node: StorageNode,
    selected: Boolean,
    detailed: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit,
    onBookmark: () -> Unit,
    onProperties: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val rowBg = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.background
    val vertPad = if (compact && !detailed) 8.dp else 12.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 4.dp, top = vertPad, bottom = vertPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactFileVisual(node, grid = false)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildString {
                if (node.isDirectory) {
                    append(node.childCount?.let { "$it items" } ?: "Folder")
                } else {
                    append(PathUtils.formatBytes(node.sizeBytes))
                }
                if (node.modifiedAtMs > 0L) {
                    append("  ·  ")
                    append(PathUtils.formatTimestamp(node.modifiedAtMs))
                }
                if (detailed && node.permissions != null) {
                    append("  ·  ")
                    append(node.permissions)
                }
            }
            Text(
                text = meta,
                style = RuskMonoSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Options for ${node.name}",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("Properties") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { menuOpen = false; onProperties() })
                DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { menuOpen = false; onRename() })
                DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = { menuOpen = false; onCopy() })
                DropdownMenuItem(text = { Text("Move") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) }, onClick = { menuOpen = false; onCut() })
                DropdownMenuItem(text = { Text("Bookmark") }, leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, null) }, onClick = { menuOpen = false; onBookmark() })
                if (!node.isDirectory) {
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { menuOpen = false; onShare() })
                    DropdownMenuItem(text = { Text("Open with...") }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) }, onClick = { menuOpen = false; onOpenWith() })
                }
                DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) }, onClick = { menuOpen = false; onDelete() })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridTile(
    node: StorageNode,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(76.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                CompactFileVisual(node, grid = true)
                if (PathUtils.isVideo(node)) {
                    Icon(Icons.Outlined.PlayArrow, "Play ${node.extension}",
                        tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.align(Alignment.Center)
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .55f), RoundedCornerShape(20.dp))
                            .padding(5.dp).size(20.dp))
                }
            }
            if (selected) {
                Icon(Icons.Outlined.CheckBox, "Selected", tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd)
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp))
                        .padding(3.dp).size(20.dp))
            }
        }
        Text(
            text = node.name,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 5.dp),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
