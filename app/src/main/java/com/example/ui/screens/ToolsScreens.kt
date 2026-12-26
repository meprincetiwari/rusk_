package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.core.FileCategory
import com.example.core.PathUtils
import com.example.core.StorageNode
import com.example.database.TrashEntryEntity
import com.example.tools.ArchiveItem
import com.example.tools.MediaPreviewHelper
import com.example.tools.SearchFilters
import com.example.tools.StorageAnalysisReport
import com.example.ui.components.EmptyStateView
import com.example.ui.components.RuskHairline
import com.example.ui.components.SectionHeader
import com.example.ui.components.iconForNode
import com.example.ui.components.tintForNode
import com.example.ui.theme.RuskMonoSmallStyle
import com.example.ui.theme.RuskMonoStyle
import java.io.File

@Composable
private fun SubScreenTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let {
                    Text(it, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
        RuskHairline()
    }
}

@Composable
fun TrashScreen(
    entries: List<TrashEntryEntity>,
    onBack: () -> Unit,
    onRestore: (TrashEntryEntity) -> Unit,
    onDeletePermanently: (TrashEntryEntity) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalBytes = remember(entries) { entries.sumOf { it.sizeBytes } }
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Trash",
            subtitle = "${entries.size} item(s) · ${PathUtils.formatBytes(totalBytes)}",
            onBack = onBack,
            actions = {
                if (entries.isNotEmpty()) {
                    TextButton(onClick = onEmptyTrash) { Text("Empty") }
                }
            }
        )
        if (entries.isEmpty()) {
            EmptyStateView("Trash is empty", "Deleted local items are kept here until restored or expired.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${PathUtils.formatBytes(entry.sizeBytes)} · Deleted ${PathUtils.formatTimestamp(entry.deletedAtMs)}",
                                style = RuskMonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                entry.originalPath,
                                style = RuskMonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onRestore(entry) }) {
                            Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore")
                        }
                        IconButton(onClick = { onDeletePermanently(entry) }) {
                            Icon(Icons.Outlined.DeleteForever, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    RuskHairline(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    filters: SearchFilters,
    results: List<StorageNode>,
    isSearching: Boolean,
    onBack: () -> Unit,
    onSearch: (SearchFilters) -> Unit,
    onCancel: () -> Unit,
    onOpenNode: (StorageNode) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember(filters.query) { mutableStateOf(filters.query) }
    var selectedCategory by remember(filters.category) { mutableStateOf(filters.category) }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = filters.category?.displayName ?: "Search Local Storage",
            subtitle = if (isSearching) "Scanning..." else "${results.size} result(s)",
            onBack = onBack,
            actions = {
                if (isSearching) {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancel search")
                    }
                }
            }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filename, extension, or path") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onSearch(filters.copy(query = query, category = selectedCategory)) }) {
                Icon(Icons.Outlined.Search, contentDescription = "Search", modifier = Modifier.size(18.dp))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = {
                    selectedCategory = null
                    onSearch(filters.copy(query = query, category = null))
                },
                label = { Text("All") }
            )
            FileCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = {
                        selectedCategory = cat
                        onSearch(filters.copy(query = query, category = cat))
                    },
                    label = { Text(cat.displayName) }
                )
            }
        }
        if (isSearching) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        RuskHairline(modifier = Modifier.padding(top = 6.dp))

        if (results.isEmpty() && !isSearching) {
            EmptyStateView("No matching files", "Try another keyword or category filter. Remote servers are not scanned automatically.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(results, key = { it.uri }) { node ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenNode(node) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(iconForNode(node), contentDescription = null, tint = tintForNode(node), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(node.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${PathUtils.formatBytes(node.sizeBytes)} · ${node.parentUri.orEmpty()}",
                                style = RuskMonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    RuskHairline(modifier = Modifier.padding(start = 50.dp))
                }
            }
        }
    }
}

@Composable
fun StorageAnalyzerScreen(
    report: StorageAnalysisReport?,
    isAnalyzing: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onDeleteFile: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Storage Analysis",
            subtitle = report?.let { "${it.scannedFiles} files scanned${if (!it.isComplete) " (partial)" else ""}" },
            onBack = onBack,
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Rescan")
                }
            }
        )
        if (isAnalyzing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        if (report == null) {
            EmptyStateView("Analyzing storage...", "Scanning sizes and 3-stage duplicate candidates locally.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                report.capacity?.let { cap ->
                    item {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "${PathUtils.formatBytes(cap.usedBytes)} used of ${PathUtils.formatBytes(cap.totalBytes)}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { cap.usageFraction },
                                modifier = Modifier.fillMaxWidth().height(5.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${PathUtils.formatBytes(cap.availableBytes)} available",
                                style = RuskMonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        RuskHairline()
                    }
                }
                item { SectionHeader("By Category") }
                items(report.categoryBreakdown, key = { it.category.name }) { cat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${cat.category.displayName} (${cat.fileCount})", style = MaterialTheme.typography.bodyLarge)
                        Text(PathUtils.formatBytes(cat.bytes), style = RuskMonoStyle, color = MaterialTheme.colorScheme.primary)
                    }
                    RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    SectionHeader("Confirmed Duplicates (SHA-256)")
                }
                if (report.duplicateGroups.isEmpty()) {
                    item {
                        Text(
                            "No confirmed duplicate files found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    items(report.duplicateGroups, key = { it.sha256 }) { grp ->
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(
                                "${grp.files.size} copies · ${PathUtils.formatBytes(grp.fileSizeBytes)} each (reclaimable: ${PathUtils.formatBytes(grp.reclaimableBytes)})",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text("SHA-256: ${grp.sha256.take(24)}…", style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            grp.files.forEach { file ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        file.absolutePath,
                                        style = RuskMonoSmallStyle,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(onClick = { onDeleteFile(file) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete copy", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        RuskHairline()
                    }
                }

                if (report.largestFiles.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        SectionHeader("Largest Files")
                    }
                    items(report.largestFiles.take(15), key = { it.absolutePath }) { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(PathUtils.formatBytes(f.length()), style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDeleteFile(f) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete file", modifier = Modifier.size(18.dp))
                            }
                        }
                        RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ArchiveBrowserScreen(
    node: StorageNode,
    entries: List<ArchiveItem>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onExtractAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = node.name,
            subtitle = "${entries.size} entries · ${PathUtils.formatBytes(node.sizeBytes)}",
            onBack = onBack,
            actions = {
                Button(
                    onClick = onExtractAll,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Extract")
                }
            }
        )
        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(entries, key = { it.name }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                        contentDescription = null,
                        tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = RuskMonoSmallStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!item.isDirectory) {
                            Text(PathUtils.formatBytes(item.sizeBytes), style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                RuskHairline(modifier = Modifier.padding(start = 48.dp))
            }
        }
    }
}

@Composable
fun FilePreviewScreen(
    node: StorageNode,
    localFile: File,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = node.name,
            subtitle = "${PathUtils.formatBytes(node.sizeBytes)} · ${node.mimeType}",
            onBack = onBack,
            actions = {
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share")
                }
                TextButton(onClick = onOpenWith) { Text("Open with") }
            }
        )
        when {
            PathUtils.isImage(node) -> ImagePreviewBody(localFile)
            PathUtils.isVideo(node) || PathUtils.isAudio(node) -> Media3PreviewBody(localFile)
            PathUtils.isPdf(node) -> PdfPreviewBody(localFile)
            PathUtils.isTextLike(node) -> TextPreviewBody(localFile)
            else -> EmptyStateView(
                "Preview unavailable",
                "Use an external app to open this file type.",
                actionLabel = "Open with...",
                onAction = onOpenWith
            )
        }
    }
}

@Composable
private fun ImagePreviewBody(file: File) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var rotation by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    if (scale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = file,
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY,
                    rotationZ = rotation
                )
        )
        IconButton(
            onClick = { rotation = (rotation + 90f) % 360f },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), MaterialTheme.shapes.small)
        ) {
            Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate 90 degrees")
        }
    }
}

@Composable
private fun Media3PreviewBody(file: File) {
    val context = LocalContext.current
    val player = remember(file) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun PdfPreviewBody(file: File) {
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(1) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file, pageIndex) {
        val rendered = MediaPreviewHelper.renderPdfPage(file, pageIndex)
        if (rendered != null) {
            bitmap = rendered.first
            pageCount = rendered.second
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center
        ) {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "PDF page ${pageIndex + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
            } ?: Text("Rendering page...", style = MaterialTheme.typography.bodyMedium)
        }
        RuskHairline()
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) {
                Text("Previous")
            }
            Text("Page ${pageIndex + 1} / $pageCount", style = RuskMonoSmallStyle)
            OutlinedButton(onClick = { if (pageIndex < pageCount - 1) pageIndex++ }, enabled = pageIndex < pageCount - 1) {
                Text("Next")
            }
        }
    }
}

@Composable
private fun TextPreviewBody(file: File) {
    var chunk by remember { mutableStateOf<MediaPreviewHelper.TextChunk?>(null) }
    LaunchedEffect(file) {
        chunk = MediaPreviewHelper.readTextChunk(file)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(14.dp)
    ) {
        val loaded = chunk
        if (loaded == null) {
            Text("Loading preview...", style = MaterialTheme.typography.bodyMedium)
        } else {
            if (loaded.truncated) {
                Text(
                    "Showing first ${PathUtils.formatBytes(loaded.bytesRead)} (incremental window).",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(text = loaded.content, style = RuskMonoStyle)
        }
    }
}

@Composable
fun DiagnosticsScreen(
    logs: List<String>,
    onBack: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Diagnostic Logs",
            subtitle = "Local-only · Credentials redacted",
            onBack = onBack,
            actions = {
                TextButton(onClick = onClear) { Text("Clear") }
            }
        )
        if (logs.isEmpty()) {
            EmptyStateView("No log entries", "Operational warnings and errors appear here with secrets redacted.")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                items(logs) { line ->
                    Text(line, style = RuskMonoSmallStyle, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val licenses = listOf(
        "SMBJ (com.hierynomus:smbj)" to "Apache License 2.0",
        "JSch Fork (com.github.mwiede:jsch)" to "BSD-3-Clause",
        "Apache Commons Net" to "Apache License 2.0",
        "Apache Commons Compress" to "Apache License 2.0",
        "XZ for Java (org.tukaani:xz)" to "Public Domain",
        "OkHttp" to "Apache License 2.0",
        "Coil" to "Apache License 2.0",
        "AndroidX Media3 / Compose / Room / DataStore / Biometric" to "Apache License 2.0",
        "Inter & JetBrains Mono Fonts" to "SIL Open Font License 1.1"
    )
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(title = "Open-Source Licenses", onBack = onBack)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(licenses) { (lib, lic) ->
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(lib, style = MaterialTheme.typography.bodyLarge)
                    Text(lic, style = RuskMonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RuskHairline(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}
