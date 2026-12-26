package com.example.ui.screens

import com.example.ui.components.CompactFileVisual
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import android.app.Activity
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Fullscreen
import com.example.ui.components.FastScrollRail
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import kotlinx.coroutines.launch
import com.example.core.StorageKind
import com.example.tools.sortSearchResults
import com.example.tools.MediaCatalog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import com.example.ui.components.RuskDialog
import com.example.ui.components.RuskDeleteOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import coil.request.ImageRequest
import com.example.ui.components.RuskMediaDecoder
import com.example.ui.components.MediaThumbnail
import com.example.tools.SearchSort
import com.example.core.SortOrder
import com.example.core.SortField
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.aspectRatio
import android.util.Log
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
    busy: Boolean,
    onBack: () -> Unit,
    onRestore: (TrashEntryEntity) -> Unit,
    onDeletePermanently: (TrashEntryEntity) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalBytes = remember(entries) { entries.sumOf { it.sizeBytes } }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmTrashEntry by remember { mutableStateOf<TrashEntryEntity?>(null) }
    if (confirmEmpty) {
        RuskDialog(onDismissRequest = { confirmEmpty = false },
            title = { Text("Empty Trash?") },
            text = { Text("Permanently delete ${entries.size} item(s). This cannot be undone.") },
            confirmButton = { Button(enabled = !busy && entries.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError), onClick = { confirmEmpty = false; onEmptyTrash() }) { Text("Empty Trash") } },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") } })
    }
    confirmTrashEntry?.let { entry ->
        RuskDialog(onDismissRequest = { confirmTrashEntry = null },
            title = { Text("Delete permanently?") },
            text = { Text("${entry.displayName} will be permanently deleted. This cannot be undone.") },
            confirmButton = { Button(enabled = !busy && entries.any { it.id == entry.id }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError), onClick = { confirmTrashEntry = null; onDeletePermanently(entry) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmTrashEntry = null }) { Text("Cancel") } })
    }
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Trash",
            subtitle = "${entries.size} item(s) · ${PathUtils.formatBytes(totalBytes)}",
            onBack = onBack,
            actions = {
                if (entries.isNotEmpty()) {
                    TextButton(onClick = { confirmEmpty = true }, enabled = !busy) { Text("Empty") }
                }
            }
        )
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Working on Trash… Large files may need to be copied and verified.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
        }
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
                        IconButton(enabled = !busy, onClick = { onRestore(entry) }) {
                            Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore")
                        }
                        IconButton(enabled = !busy, onClick = { confirmTrashEntry = entry }) {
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
@OptIn(ExperimentalFoundationApi::class)
fun SearchScreen(
    filters: SearchFilters,
    results: List<StorageNode>,
    isSearching: Boolean,
    deleting: Boolean,
    gridState: LazyGridState,
    listState: LazyListState,
    onBack: () -> Unit,
    onSearch: (SearchFilters) -> Unit,
    onSortChange: (SearchSort) -> Unit,
    onCancel: () -> Unit,
    onRefresh: () -> Unit,
    onOpenNode: (StorageNode, List<StorageNode>) -> Unit,
    onCopy: (List<StorageNode>) -> Unit,
    onDelete: (List<StorageNode>, Boolean) -> Unit,
    onShare: (StorageNode) -> Unit,
    onProperties: (StorageNode) -> Unit,
    onOpenWith: (StorageNode) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable(filters.category) { mutableStateOf(filters.query) }
    var showSearch by rememberSaveable(filters.category) { mutableStateOf(filters.category == null) }
    var sortMenu by remember { mutableStateOf(false) }
    val gallery = MediaCatalog.supports(filters.category)
    var grid by rememberSaveable(filters.category) { mutableStateOf(filters.category != null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var deleteTargets by remember { mutableStateOf<List<StorageNode>?>(null) }
    var menuTarget by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val videos = filters.category == FileCategory.VIDEOS
    val images = filters.category == FileCategory.IMAGES
    val mediaAlbums = videos || images
    val mediaLabel = if (videos) "Videos" else "Images"
    var albumMode by rememberSaveable(filters.category) { mutableStateOf(false) }
    var albumPath by rememberSaveable(filters.category) { mutableStateOf<String?>(null) }
    val allSorted = remember(results, filters.sort, gallery) { sortSearchResults(results, filters.sort, gallery) }
    val albums = remember(allSorted, mediaAlbums) { if (mediaAlbums) allSorted.groupBy { it.parentUri.orEmpty() } else emptyMap() }
    val sorted = remember(allSorted, albumMode, albumPath) {
        if (mediaAlbums && albumMode && albumPath != null) allSorted.filter { it.parentUri.orEmpty() == albumPath } else allSorted
    }
    val showingAlbums = mediaAlbums && albumMode && albumPath == null
    val selection = sorted.filter { it.uri in selected }
    val selecting = selection.isNotEmpty()
    fun toggle(node: StorageNode) { selected = if (node.uri in selected) selected - node.uri else selected + node.uri }
    fun open(node: StorageNode) { if (selecting) toggle(node) else onOpenNode(node, sorted) }
    fun goTo(index: Int) {
        if (sorted.isNotEmpty()) {
            val destination = index.coerceIn(0, sorted.lastIndex)
            if (grid) gridState.requestScrollToItem(destination) else listState.requestScrollToItem(destination)
        }
    }
    fun clearOrBack() {
        if (selecting) selected = emptySet()
        else if (mediaAlbums && albumMode && albumPath != null) { albumPath = null; goTo(0) }
        else if (mediaAlbums && albumMode) { albumMode = false; goTo(0) }
        else onBack()
    }
    BackHandler(enabled = selecting || (mediaAlbums && albumMode)) { clearOrBack() }
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(title = if (selecting) "${selection.size} selected" else if (mediaAlbums && albumPath != null) File(albumPath.orEmpty()).name.ifBlank { mediaLabel } else filters.category?.displayName ?: "Search files",
            subtitle = if (selecting) null else "${results.size} items · ${filters.sort.label}",
            onBack = ::clearOrBack, actions = {
                if (selecting) {
                    IconButton(onClick = { onCopy(selection); selected = emptySet() }) { Icon(Icons.Outlined.ContentCopy, "Copy files") }
                    if (selection.size == 1) IconButton(onClick = { onShare(selection.first()) }) {
                        Icon(Icons.Outlined.Share, "Share")
                    }
                    IconButton(onClick = { selected = sorted.map { it.uri }.toSet() }) { Icon(Icons.Outlined.CheckCircle, "Select all") }
                    IconButton(enabled = !deleting, onClick = { deleteTargets = selection }) { Icon(Icons.Outlined.DeleteOutline, "Delete selected") }
                } else {
                    IconButton(onClick = { showSearch = !showSearch }) { Icon(Icons.Outlined.Search, "Search") }
                    IconButton(onClick = { grid = !grid }) { Icon(if (grid) Icons.Outlined.ViewList else Icons.Outlined.GridView, "Change layout") }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.Outlined.MoreVert, "Sort and options") }
                        DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                            SearchSort.entries.forEach { order -> DropdownMenuItem(
                                text = { Text(if (order == filters.sort) "${order.label} ✓" else order.label) },
                                onClick = { sortMenu = false; onSortChange(order); goTo(0) }) }
                            DropdownMenuItem(text = { Text("Refresh") }, onClick = { sortMenu = false; onRefresh() })
                            if (isSearching) DropdownMenuItem(text = { Text("Cancel scan") }, onClick = { sortMenu = false; onCancel() })
                            DropdownMenuItem(text = { Text("Go to top") }, onClick = { sortMenu = false; goTo(0) })
                            DropdownMenuItem(text = { Text("Go to bottom") }, onClick = { sortMenu = false; goTo(sorted.lastIndex) })
                        }
                    }
                }
            })
        if (mediaAlbums && !selecting) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(selected = !albumMode, onClick = { albumMode = false; albumPath = null; selected = emptySet(); goTo(0) }, label = { Text(mediaLabel) })
                FilterChip(selected = albumMode, onClick = { albumMode = true; albumPath = null; selected = emptySet(); goTo(0) }, label = { Text("Albums") })
            }
        }
        if (showSearch && !selecting) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("Find files") },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch(filters.copy(query = query)); goTo(0) }))
                IconButton(onClick = { onSearch(filters.copy(query = query)); goTo(0) }) { Icon(Icons.Outlined.Search, "Run search") }
                if (query.isNotEmpty()) IconButton(onClick = { query = ""; onSearch(filters.copy(query = "")); goTo(0) }) { Icon(Icons.Outlined.Close, "Clear search") }
            }
        }
        if (isSearching || deleting) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
        if (showingAlbums && albums.isNotEmpty()) {
            LazyVerticalGrid(columns = GridCells.Adaptive(148.dp), modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(albums.entries.toList(), key = { it.key }) { entry ->
                    Column(Modifier.fillMaxWidth().clickable { albumPath = entry.key; goTo(0) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            MediaThumbnail(entry.value.first(), Modifier.fillMaxSize())
                            Icon(Icons.Outlined.Folder, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
                        }
                        Text(File(entry.key).name.ifBlank { mediaLabel }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = TextAlign.Center)
                        Text("${entry.value.size} ${if (videos) "videos" else "images"}", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else if (sorted.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (isSearching) CircularProgressIndicator(Modifier.size(28.dp))
                else EmptyStateView(if (filters.category == null && filters.query.isEmpty()) "Search your files" else "No files found",
                    "Check storage access, enter a search or refresh.")
            }
        } else Box(Modifier.weight(1f)) {
            if (grid) {
                LazyVerticalGrid(columns = if (mediaAlbums) GridCells.Adaptive(110.dp) else GridCells.Adaptive(112.dp), state = gridState, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = if (mediaAlbums) 8.dp else 3.dp, end = if (mediaAlbums) 8.dp else 3.dp, bottom = 72.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (mediaAlbums) 10.dp else 3.dp), verticalArrangement = Arrangement.spacedBy(if (mediaAlbums) 18.dp else 3.dp)) {
                    items(sorted, key = { it.uri }) { node ->
                        val checked = node.uri in selected
                        if (mediaAlbums) {
                            VideoGalleryTile(node, checked, selecting, { open(node) }, { toggle(node) })
                        } else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                            .combinedClickable(onClick = { open(node) }, onLongClick = { toggle(node) })
                            .padding(horizontal = 3.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.Center) {
                                CompactFileVisual(node, grid = true)
                                if (checked || selecting) Icon(if (checked) Icons.Outlined.CheckCircle else Icons.Outlined.CheckBoxOutlineBlank,
                                    if (checked) "Selected" else "Not selected", tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopStart).size(20.dp))
                            if (!selecting && !gallery) Box(Modifier.align(Alignment.TopEnd)) {
                                IconButton(onClick = { menuTarget = node.uri }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.MoreVert, "File actions", tint = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = .5f)))
                                }
                                FileActionsMenu(node, menuTarget == node.uri, { menuTarget = null }, onShare, onOpenWith, onProperties) {
                                    deleteTargets = listOf(node)
                                }
                            }
                            }
                            Text(node.name, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 5.dp),
                                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 72.dp)) {
                items(sorted, key = { it.uri }) { node ->
                    Row(Modifier.fillMaxWidth().background(if (node.uri in selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
                        .combinedClickable(onClick = { open(node) }, onLongClick = { toggle(node) }).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) Checkbox(checked = node.uri in selected, onCheckedChange = { toggle(node) })
                        else CompactFileVisual(node, grid = false)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${PathUtils.formatBytes(node.sizeBytes)} · ${node.extension.uppercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!selecting) Box {
                            IconButton(onClick = { menuTarget = node.uri }) { Icon(Icons.Outlined.MoreVert, "File actions") }
                            FileActionsMenu(node, menuTarget == node.uri, { menuTarget = null }, onShare, onOpenWith, onProperties) { deleteTargets = listOf(node) }
                        }
                    }
                    RuskHairline()
                }
            }
            if (sorted.size > 24) {
                val position = if (grid) { if (!gridState.canScrollForward) sorted.lastIndex else gridState.firstVisibleItemIndex }
                    else { if (!listState.canScrollForward) sorted.lastIndex else listState.firstVisibleItemIndex }
                FastScrollRail(sorted.size, position, ::goTo, Modifier.align(Alignment.CenterEnd).padding(end = 3.dp))
            }
        }
    }
    deleteTargets?.let { targets -> DeleteFilesDialog(targets, onDismiss = { deleteTargets = null }, onConfirm = { permanent ->
        deleteTargets = null; selected = emptySet(); onDelete(targets, permanent)
    }) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGalleryTile(node: StorageNode, checked: Boolean, selecting: Boolean, onOpen: () -> Unit, onSelect: () -> Unit) {
    val isVideo = PathUtils.isVideo(node)
    val duration by produceState<Long?>(null, node.uri, node.modifiedAtMs, node.sizeBytes) {
        value = null
        value = if (isVideo) RuskMediaDecoder.videoDuration(node) else null
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onOpen, onLongClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.08f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            MediaThumbnail(node, Modifier.fillMaxSize())
            if (isVideo) Box(Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = .38f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PlayArrow, "Play video", tint = Color.White, modifier = Modifier.size(25.dp))
            }
            duration?.let { ms ->
                val seconds = ms / 1000
                val text = if (seconds >= 3600) java.lang.String.format(java.util.Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                    else java.lang.String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
                Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .65f)).padding(horizontal = 5.dp, vertical = 2.dp))
            }
            if (checked) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = .22f)))
            if (selecting) Icon(if (checked) Icons.Outlined.CheckCircle else Icons.Outlined.CheckBoxOutlineBlank,
                if (checked) "Selected" else "Not selected", tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = .6f)).padding(3.dp).size(20.dp))
        }
        Text(node.name.substringBeforeLast('.', node.name), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
        Text("${PathUtils.formatBytes(node.sizeBytes)} · ${node.extension.uppercase()}", maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FileActionsMenu(node: StorageNode, expanded: Boolean, onDismiss: () -> Unit,
    onShare: (StorageNode) -> Unit, onOpenWith: (StorageNode) -> Unit, onProperties: (StorageNode) -> Unit, onDelete: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!node.isDirectory) {
            DropdownMenuItem(text = { Text("Open with") }, onClick = { onDismiss(); onOpenWith(node) })
            DropdownMenuItem(text = { Text("Share") }, onClick = { onDismiss(); onShare(node) })
        }
        DropdownMenuItem(text = { Text("Details") }, onClick = { onDismiss(); onProperties(node) })
        DropdownMenuItem(text = { Text("Delete") }, onClick = { onDismiss(); onDelete() })
    }
}

@Composable
private fun DeleteFilesDialog(nodes: List<StorageNode>, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    val supportsTrash = nodes.all { it.storageKind == StorageKind.LOCAL }
    var permanent by remember(nodes) { mutableStateOf(!supportsTrash) }
    RuskDialog(onDismissRequest = onDismiss,
        title = { Text(if (permanent) "Delete permanently?" else "Move to Trash?") },
        text = { Column {
            Text(if (nodes.size == 1) nodes.first().name else "${nodes.size} selected files")
            if (supportsTrash) RuskDeleteOptions(permanent, { permanent = it })
            if (permanent) Text("This cannot be undone.", color = MaterialTheme.colorScheme.error)
        } }, confirmButton = { Button(colors = if (permanent) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(), onClick = { onConfirm(permanent) }) { Text(if (permanent) "Delete" else "Move to Trash") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun StorageAnalyzerScreen(
    report: StorageAnalysisReport?,
    isAnalyzing: Boolean,
    deleting: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onScanDuplicates: () -> Unit,
    onDeleteFile: (File, Boolean) -> Unit,
    onOpenFile: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<File?>(null) }
    var permanentDelete by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(title = "Storage analysis", subtitle = report?.let {
            "${it.scannedFiles} files checked${if (!it.isComplete) " · Partial scan" else ""}"
        }, onBack = onBack, actions = {
            IconButton(onClick = onRefresh, enabled = !deleting) { Icon(Icons.Outlined.Refresh, "Refresh") }
        })
        if (isAnalyzing || deleting) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (deleting) Text("Removing file safely…", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        if (report == null) {
            EmptyStateView("Checking storage", "Finding large files and duplicate copies.")
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            report.capacity?.let { cap -> item {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(PathUtils.formatBytes(cap.usedBytes), style = MaterialTheme.typography.headlineMedium)
                    Text("Used of ${PathUtils.formatBytes(cap.totalBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(drawStopIndicator = {}, gapSize = 0.dp, progress = { cap.usageFraction }, modifier = Modifier.fillMaxWidth().height(12.dp))
                    Text("${PathUtils.formatBytes(cap.availableBytes)} available", style = MaterialTheme.typography.bodyMedium)
                }
            } }
            item { SectionHeader("Storage by file type") }
            val scannedBytes = report.categoryBreakdown.sumOf { it.bytes }.coerceAtLeast(1L)
            items(report.categoryBreakdown, key = { "category-${it.category.name}" }) { cat ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(cat.category.displayName, style = MaterialTheme.typography.bodyLarge)
                        Text(PathUtils.formatBytes(cat.bytes), style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(drawStopIndicator = {}, gapSize = 0.dp, progress = { (cat.bytes.toDouble() / scannedBytes).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp))
                    Text("${cat.fileCount} files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { SectionHeader("Largest files") }
            if (report.largestFiles.isEmpty()) item { Text("No files found", Modifier.padding(16.dp)) }
            items(report.largestFiles.take(30), key = { "large-${it.absolutePath}" }) { file ->
                AnalysisFileRow(file, onOpenFile, { permanentDelete = false; pendingDelete = it })
            }
            item {
                SectionHeader("Duplicate files")
                TextButton(onClick = onScanDuplicates, enabled = !isAnalyzing && !deleting) { Text("Scan for duplicates") }
            }
            if (report.duplicateGroups.isEmpty()) item { Text("No duplicate results. Run a duplicate scan to verify file contents.", Modifier.padding(16.dp)) }
            items(report.duplicateGroups, key = { "duplicate-${it.sha256}" }) { group ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text("${group.files.size} copies · ${PathUtils.formatBytes(group.reclaimableBytes)} potentially recoverable", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleSmall)
                    group.files.forEach { file -> AnalysisFileRow(file, onOpenFile, { permanentDelete = false; pendingDelete = it }) }
                }
            }
        }
    }
    pendingDelete?.let { file -> RuskDialog(onDismissRequest = { pendingDelete = null },
        title = { Text(if (permanentDelete) "Delete permanently?" else "Move to Trash?") }, text = {
            Column {
                Text(file.name)
                Text(if (permanentDelete) "This cannot be undone." else "Trash keeps the file on this device. Space is freed only when it is permanently deleted.")
                RuskDeleteOptions(permanentDelete, { permanentDelete = it })
            }
        },
        confirmButton = { Button(colors = if (permanentDelete) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(), enabled = !deleting, onClick = { pendingDelete = null; onDeleteFile(file, permanentDelete) }) { Text(if (permanentDelete) "Delete permanently" else "Move to Trash") } },
        dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }) }
}

@Composable
private fun AnalysisFileRow(file: File, onOpen: (File) -> Unit, onDelete: (File) -> Unit) {
    val node = remember(file.absolutePath) { StorageNode(id = file.absolutePath, uri = file.absolutePath,
        parentUri = file.parent, name = file.name, isDirectory = false, sizeBytes = file.length(),
        mimeType = PathUtils.guessMimeType(file.name), modifiedAtMs = file.lastModified()) }
    Row(Modifier.fillMaxWidth().clickable { onOpen(file) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        CompactFileVisual(node, grid = false)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(PathUtils.formatBytes(node.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { onDelete(file) }) { Icon(Icons.Outlined.DeleteOutline, "Move to Trash") }
    }
    RuskHairline(Modifier.padding(start = 80.dp))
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
                    val entryNode = remember(item) { StorageNode(id = item.name, uri = item.name,
                        parentUri = null, name = item.name, isDirectory = item.isDirectory,
                        sizeBytes = item.sizeBytes, mimeType = PathUtils.guessMimeType(item.name), storageKind = StorageKind.SAF) }
                    CompactFileVisual(entryNode, grid = false, allowThumbnail = false)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    gallery: List<StorageNode>,
    deleting: Boolean,
    onBack: () -> Unit,
    onShare: (StorageNode) -> Unit,
    onCopy: (StorageNode) -> Unit,
    onOpenWith: (StorageNode) -> Unit,
    onDelete: (StorageNode, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (PathUtils.isImage(node) || PathUtils.isVideo(node)) {
        FullscreenMediaViewer(node, localFile, gallery, deleting, onBack, onShare, onCopy, onOpenWith, onDelete, modifier)
        return
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var pdfFullscreen by remember(node.uri) { mutableStateOf(false) }
    val pdfActivity = LocalContext.current as? Activity
    BackHandler(enabled = pdfFullscreen) { pdfFullscreen = false }
    DisposableEffect(pdfActivity, pdfFullscreen) {
        if (pdfFullscreen) pdfActivity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.systemBars()) }
        onDispose { if (pdfFullscreen) pdfActivity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars()) } }
    }
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!pdfFullscreen) SubScreenTopBar(title = node.name, subtitle = PathUtils.formatBytes(node.sizeBytes), onBack = onBack, actions = {
            IconButton(onClick = { onShare(node) }) { Icon(Icons.Outlined.Share, "Share") }
            if (PathUtils.isPdf(node)) IconButton(onClick = { onCopy(node) }) { Icon(Icons.Outlined.ContentCopy, "Copy") }
            IconButton(enabled = !deleting, onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
            TextButton(onClick = { onOpenWith(node) }) { Text("Open with") }
        })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                PathUtils.isAudio(node) -> Media3PreviewBody(localFile)
                PathUtils.isPdf(node) -> PdfPreviewBody(localFile, pdfFullscreen) { pdfFullscreen = !pdfFullscreen }
                PathUtils.isTextLike(node) -> TextPreviewBody(localFile)
                else -> EmptyStateView("Preview unavailable", "Open this file in another app.",
                    actionLabel = "Open with", onAction = { onOpenWith(node) })
            }
        }
    }
    if (confirmDelete) DeleteFilesDialog(listOf(node), { confirmDelete = false }) { permanent ->
        confirmDelete = false; onDelete(node, permanent)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullscreenMediaViewer(node: StorageNode, localFile: File, gallery: List<StorageNode>, deleting: Boolean,
    onBack: () -> Unit, onShare: (StorageNode) -> Unit, onCopy: (StorageNode) -> Unit, onOpenWith: (StorageNode) -> Unit,
    onDelete: (StorageNode, Boolean) -> Unit, modifier: Modifier = Modifier) {
    val pages = remember(node.uri, gallery) { gallery.takeIf { it.any { n -> n.uri == node.uri } } ?: listOf(node) }
    val initial = remember(node.uri, pages) { pages.indexOfFirst { it.uri == node.uri }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = initial, pageCount = { pages.size })
    val current = pages[pager.currentPage.coerceIn(0, pages.lastIndex)]
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var rotation by remember(current.uri) { mutableFloatStateOf(0f) }
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        onDispose { activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars()) } }
    }
    LaunchedEffect(activity, chrome) {
        activity?.let {
            val controller = WindowCompat.getInsetsController(it.window, it.window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (chrome) controller.show(WindowInsetsCompat.Type.systemBars()) else controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    var confirmDelete by remember { mutableStateOf<StorageNode?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { zoomed = false }
    Box(modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), userScrollEnabled = !zoomed,
            key = { pages[it].uri }) { page ->
            val item = pages[page]
            val file = if (item.uri == node.uri) localFile else File(item.uri)
            if (PathUtils.isImage(item)) {
                ImagePreviewBody(file, cachedThumbnail = remember(item.providerId, item.uri, item.modifiedAtMs, item.sizeBytes) {
                    RuskMediaDecoder.cachedRemoteImage(item)
                }, rotation = if (page == pager.currentPage) rotation else 0f,
                    onTap = { chrome = !chrome }, onZoomChanged = { if (page == pager.currentPage) zoomed = it })
            } else if (page == pager.settledPage) {
                // Player controls are kept clear of the overlay toolbars.
                Box(Modifier.fillMaxSize().padding(top = if (chrome) 56.dp else 0.dp, bottom = if (chrome) 56.dp else 0.dp)) { Media3PreviewBody(file) }
            } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MediaThumbnail(item, Modifier.fillMaxWidth()) }
        }
        if (!chrome && PathUtils.isVideo(current)) IconButton(onClick = { chrome = true },
            modifier = Modifier.align(Alignment.TopEnd).background(Color.Black.copy(alpha = .65f))) {
            Icon(Icons.Outlined.FullscreenExit, "Show controls", tint = Color.White)
        }
        if (chrome) {
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = .65f)).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(current.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${pager.currentPage + 1} / ${pages.size}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                }
                if (PathUtils.isImage(current)) IconButton(onClick = { rotation = (rotation + 90f) % 360f }) { Icon(Icons.Outlined.RotateRight, "Rotate", tint = Color.White) }
                else IconButton(onClick = { chrome = false }) { Icon(Icons.Outlined.Fullscreen, "Full screen", tint = Color.White) }
                TextButton(onClick = { onOpenWith(current) }) { Text("Open with", color = Color.White, maxLines = 1) }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .65f)),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = pager.currentPage > 0, onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous file", tint = if (pager.currentPage > 0) Color.White else Color.Gray)
                }
                if (PathUtils.isImage(current)) IconButton(onClick = { onCopy(current) }) { Icon(Icons.Outlined.ContentCopy, "Copy image file", tint = Color.White) }
                IconButton(onClick = { onShare(current) }) { Icon(Icons.Outlined.Share, "Share", tint = Color.White) }
                IconButton(enabled = !deleting, onClick = { confirmDelete = current }) { Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color.White) }
                IconButton(enabled = pager.currentPage < pages.lastIndex, onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) {
                    Icon(Icons.Outlined.KeyboardArrowRight, "Next file", tint = if (pager.currentPage < pages.lastIndex) Color.White else Color.Gray)
                }
            }
        }
    }
    confirmDelete?.let { target -> DeleteFilesDialog(listOf(target), { confirmDelete = null }) { permanent ->
        confirmDelete = null; onDelete(target, permanent)
    } }
}

@Composable
private fun ImagePreviewBody(file: File, cachedThumbnail: Bitmap?, rotation: Float, onTap: () -> Unit, onZoomChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(file) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(file) { mutableStateOf(true) }
    var imageError by remember(file) { mutableStateOf(false) }
    var scale by remember(file) { mutableFloatStateOf(1f) }
    var offset by remember(file) { mutableStateOf(Offset.Zero) }
    val tap by androidx.compose.runtime.rememberUpdatedState(onTap)
    val zoomChange by androidx.compose.runtime.rememberUpdatedState(onZoomChanged)
    LaunchedEffect(file) { bitmap = RuskMediaDecoder.preview(file); loading = false }
    Box(Modifier.fillMaxSize().clipToBounds()
        .pointerInput(file) { detectTapGestures(onTap = { tap() }, onDoubleTap = {
            scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero; zoomChange(scale > 1f)
        }) }
        .pointerInput(file) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val multi = event.changes.count { it.pressed } >= 2
                    // Do not consume stationary taps while zoomed; the tap detector
                    // must receive both taps to toggle back to 1x.
                    val moved = event.changes.any { it.pressed && it.previousPressed && it.position != it.previousPosition }
                    if (multi || (scale > 1.001f && moved)) {
                        val newScale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                        scale = newScale
                        val pan = event.calculatePan()
                        val maxX = size.width * (scale - 1f) / 2f
                        val maxY = size.height * (scale - 1f) / 2f
                        offset = if (scale <= 1f) Offset.Zero else Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
                        zoomChange(scale > 1.001f)
                        event.changes.forEach { it.consume() }
                    }
                    // At 1x, leave one-finger horizontal drags unconsumed for the pager.
                } while (event.changes.any { it.pressed })
            }
        }, contentAlignment = Alignment.Center) {
        val transform = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale,
            translationX = offset.x, translationY = offset.y, rotationZ = rotation)
        val decoded = bitmap
        if (decoded != null) Image(decoded.asImageBitmap(), file.name, contentScale = ContentScale.Fit, modifier = transform)
        else if (loading && cachedThumbnail != null) Image(cachedThumbnail.asImageBitmap(), file.name,
            contentScale = ContentScale.Fit, modifier = transform)
        else if (loading) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White)
        else {
            AsyncImage(model = ImageRequest.Builder(context).data(file).allowHardware(false).size(2048).build(),
                contentDescription = file.name, contentScale = ContentScale.Fit, modifier = transform,
                onError = { imageError = true; if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "Image load failed", it.result.throwable) },
                onSuccess = { imageError = false })
            if (imageError) Text("Unable to open image. Try Open with.", color = Color.White)
        }
    }
}

@Composable
private fun Media3PreviewBody(file: File) {
    val context = LocalContext.current
    var error by remember(file) { mutableStateOf<String?>(null) }
    var buffering by remember(file) { mutableStateOf(true) }
    val player = remember(file) { ExoPlayer.Builder(context).build() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
        lifecycle.addObserver(observer)
        val listener = object : Player.Listener {
            override fun onPlayerError(failure: PlaybackException) {
                buffering = false
                error = failure.errorCodeName
                if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "Video/audio playback failed: ${failure.errorCodeName}", failure)
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        player.prepare()
        player.playWhenReady = true
        onDispose { lifecycle.removeObserver(observer); player.removeListener(listener); player.release() }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { useController = true; this.player = player } },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize()
        )
        if (buffering && error == null) {
            LinearProgressIndicator(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth())
        }
        error?.let { reason ->
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Playback failed: $reason", color = MaterialTheme.colorScheme.error)
                Text("Use Open with or retry.")
                TextButton(onClick = { error = null; buffering = true; player.prepare(); player.play() }) { Text("Retry") }
            }
        }
    }
}

@Composable
private fun PdfPreviewBody(file: File, fullscreen: Boolean, onFullscreen: () -> Unit) {
    val count by produceState<Int?>(null, file) { value = MediaPreviewHelper.pdfPageCount(file) }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val horizontal = rememberScrollState()
    val scope = rememberCoroutineScope()
    var zoom by remember(file) { mutableFloatStateOf(1f) }
    var jump by remember(file) { mutableStateOf(false) }
    var input by remember(file) { mutableStateOf("") }
    val total = count
    val current = (state.firstVisibleItemIndex + 1).coerceAtMost(total?.coerceAtLeast(1) ?: 1)
    Column(Modifier.fillMaxSize()) {
        if (total == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (total <= 0) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Unable to read PDF. Try Open with.") }
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(file) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }) {
                val pageWidth = (maxWidth - 16.dp).coerceAtLeast(1.dp) * zoom
                val density = androidx.compose.ui.platform.LocalDensity.current
                val renderWidth = with(density) { (pageWidth.toPx()).toInt().coerceIn(640, 2048) }
                // Horizontal scroll only when enlarged; the list retains independent vertical scrolling.
                Box(Modifier.fillMaxSize().horizontalScroll(horizontal)) {
                    LazyColumn(state = state, modifier = Modifier.width(pageWidth + 16.dp).fillMaxHeight(),
                        contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(total, key = { it }) { index ->
                            var failed by remember(file, index, renderWidth) { mutableStateOf(false) }
                            val bitmap by produceState<Bitmap?>(null, file, index, renderWidth) {
                                // Keep the previous render on zoom until the sharper one is ready.
                                kotlinx.coroutines.delay(100)
                                val result = MediaPreviewHelper.renderPdfPage(file, index, renderWidth)?.first
                                if (result != null) value = result
                                failed = result == null
                            }
                            val image = bitmap
                            val ratio = image?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 0.707f
                            Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.White)
                                .pointerInput(file, index) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1.01f) 1f else 2.5f }) },
                                contentAlignment = Alignment.Center) {
                                if (image != null) Image(image.asImageBitmap(), "PDF page ${index + 1}",
                                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                else Text(if (failed) "Unable to render page ${index + 1}" else "Rendering page ${index + 1}…", color = Color.DarkGray)
                            }
                        }
                    }
                }
            }
        }
        RuskHairline()
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = total != null && total > 0 && current > 1,
                onClick = { scope.launch { state.scrollToItem((current - 2).coerceAtLeast(0)) } }) { Text("Prev") }
            TextButton(enabled = total != null && total > 0, onClick = { input = current.toString(); jump = true }) { Text("$current / ${total ?: 0}") }
            TextButton(enabled = total != null && current < total, onClick = { scope.launch { state.scrollToItem(current) } }) { Text("Next") }
            TextButton(onClick = { zoom = if (zoom > 1.01f) 1f else 2.5f }) { Text(if (zoom > 1.01f) "Reset" else "Zoom") }
            IconButton(onClick = onFullscreen) { Icon(if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen, "Reading mode") }
        }
    }
    if (jump && total != null && total > 0) {
        val target = input.toIntOrNull()?.takeIf { it in 1..total }
        RuskDialog(onDismissRequest = { jump = false }, title = { Text("Go to page") },
            text = { OutlinedTextField(value = input, onValueChange = { input = it.filter(Char::isDigit).take(9) }, singleLine = true, label = { Text("Page (1–$total)") }) },
            confirmButton = { TextButton(enabled = target != null, onClick = { target?.let { scope.launch { state.scrollToItem(it - 1) } }; jump = false }) { Text("Go") } },
            dismissButton = { TextButton(onClick = { jump = false }) { Text("Cancel") } })
    }
}

@Composable
private fun TextPreviewBody(file: File) {
    var chunk by remember(file) {
        mutableStateOf<MediaPreviewHelper.TextChunk?>(null)
    }
    var textError by remember(file) { mutableStateOf(false) }

    LaunchedEffect(file) {
        try {
            chunk = MediaPreviewHelper.readTextChunk(file)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            textError = true
        }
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
            Text(
                if (textError)
                    "Unable to read this file. Try Open with."
                else "Loading preview...",
                style = MaterialTheme.typography.bodyMedium
            )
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
