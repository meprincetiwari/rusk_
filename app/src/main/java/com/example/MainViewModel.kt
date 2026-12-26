package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppSettings
import com.example.core.AuthMethod
import com.example.core.ConflictPolicy
import com.example.core.DiscoveredService
import com.example.core.FileCategory
import com.example.core.FileProperties
import com.example.core.NetworkProtocol
import com.example.core.PathUtils
import com.example.core.RustCoreBridge
import com.example.core.SortField
import com.example.core.SortOrder
import com.example.core.StorageError
import com.example.core.StorageKind
import com.example.core.StorageNode
import com.example.core.StorageProvider
import com.example.core.StorageResult
import com.example.core.StorageVolumeInfo
import com.example.core.TransferOperation
import com.example.core.ViewMode
import com.example.database.BookmarkEntity
import com.example.database.HostKeyEntity
import com.example.database.NetworkConnectionEntity
import com.example.database.RecentEntryEntity
import com.example.database.SafGrantEntity
import com.example.database.TransferTaskEntity
import com.example.database.TrashEntryEntity
import com.example.security.CredentialVault
import com.example.security.DiagnosticLogger
import com.example.storage.LocalStorageProvider
import com.example.storage.SafStorageProvider
import com.example.tools.ArchiveEngine
import com.example.tools.ArchiveItem
import com.example.tools.SearchEngine
import com.example.tools.SearchFilters
import com.example.tools.StorageAnalysisReport
import com.example.tools.StorageAnalyzer
import com.example.transfer.TransferEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class MainTab { FILES, NETWORK, TRANSFERS, SETTINGS }

enum class SubScreen {
    NONE, BROWSER, TRASH, ANALYZER, SEARCH, ARCHIVE, PREVIEW, DIAGNOSTICS, LICENSES
}

data class ClipboardState(
    val items: List<StorageNode>,
    val sourceProviderId: String,
    val isCut: Boolean
)

data class PaneState(
    val providerId: String = "local",
    val providerLabel: String = "Internal Storage",
    val rootUri: String = Environment.getExternalStorageDirectory().absolutePath,
    val currentUri: String = Environment.getExternalStorageDirectory().absolutePath,
    val storageKind: StorageKind = StorageKind.LOCAL,
    val items: List<StorageNode> = emptyList(),
    val isLoading: Boolean = false,
    val error: StorageError? = null,
    val sortField: SortField = SortField.NAME,
    val sortOrder: SortOrder = SortOrder.ASC,
    val viewMode: ViewMode = ViewMode.COMPACT_LIST,
    val showHidden: Boolean = false,
    val selectedUris: Set<String> = emptySet(),
    val isReadOnly: Boolean = false,
    val supportsTrash: Boolean = true
)

data class PendingHostKeyPrompt(
    val error: StorageError,
    val connection: NetworkConnectionEntity,
    val passwordOverride: String?,
    val sshKeyOverride: String?,
    val sshPassOverride: String?,
    val openAfterTrust: Boolean
)

data class MainUiState(
    val activeTab: MainTab = MainTab.FILES,
    val subScreen: SubScreen = SubScreen.NONE,
    val primaryPane: PaneState = PaneState(),
    val secondaryPane: PaneState = PaneState(),
    val dualPaneEnabled: Boolean = false,
    val activePaneIndex: Int = 0,
    val clipboard: ClipboardState? = null,
    val message: String? = null,
    val isTestingConnection: Boolean = false,
    val testConnectionResult: String? = null,
    val testConnectionError: StorageError? = null,
    val pendingHostKeyPrompt: PendingHostKeyPrompt? = null,
    val propertiesDialog: FileProperties? = null,
    val previewNode: StorageNode? = null,
    val previewLocalFile: File? = null,
    val archiveNode: StorageNode? = null,
    val archiveLocalFile: File? = null,
    val archiveEntries: List<ArchiveItem> = emptyList(),
    val archiveLoading: Boolean = false,
    val searchFilters: SearchFilters = SearchFilters(),
    val searchResults: List<StorageNode> = emptyList(),
    val isSearching: Boolean = false,
    val analysisReport: StorageAnalysisReport? = null,
    val isAnalyzing: Boolean = false,
    val categoryFilter: FileCategory? = null,
    val cacheSizeBytes: Long = 0L,
    val unlocked: Boolean = true,
    val diagnosticLogs: List<String> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuskApplication
    private val dao = app.database.dao()
    private val vault = app.credentialVault
    private val providers = mutableMapOf<String, StorageProvider>("local" to app.localProvider)

    val settings: StateFlow<AppSettings> = app.settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val volumes: StateFlow<List<StorageVolumeInfo>> = app.volumeMonitor.volumes
    val hasAllFilesAccess: StateFlow<Boolean> = app.volumeMonitor.hasAllFilesAccess

    val savedConnections: StateFlow<List<NetworkConnectionEntity>> = dao.observeConnections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val hostKeys: StateFlow<List<HostKeyEntity>> = dao.observeHostKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transfers: StateFlow<List<TransferTaskEntity>> = dao.observeTransfers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trashEntries: StateFlow<List<TrashEntryEntity>> = dao.observeTrash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val bookmarks: StateFlow<List<BookmarkEntity>> = dao.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recents: StateFlow<List<RecentEntryEntity>> = dao.observeRecents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val safGrants: StateFlow<List<SafGrantEntity>> = dao.observeSafGrants()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val discoveredServices: StateFlow<List<DiscoveredService>> = app.networkDiscovery.services
    val isScanningNetwork: StateFlow<Boolean> = app.networkDiscovery.isScanning
    val discoveryError: StateFlow<String?> = app.networkDiscovery.error

    val transferEngine = TransferEngine(app, dao, ::resolveProvider)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var analyzerJob: Job? = null

    init {
        app.volumeMonitor.start()
        viewModelScope.launch {
            transferEngine.recoverInterruptedOnStartup()
            app.trashManager.purgeExpired(settings.value.trashRetentionDays)
            refreshCacheSize()
        }
        viewModelScope.launch {
            settings.collect { s ->
                DiagnosticLogger.enabled = s.diagnosticLoggingEnabled
                transferEngine.updateConcurrency(s.maxConcurrentTransfers)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        app.volumeMonitor.stop()
        app.networkDiscovery.stopDiscovery()
        viewModelScope.launch {
            providers.values.filter { it.providerId != "local" }.forEach { runCatching { it.close() } }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab, subScreen = SubScreen.NONE, categoryFilter = null) }
    }

    fun setLocked(locked: Boolean) {
        _uiState.update { it.copy(unlocked = !locked) }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        val activePane = if (state.activePaneIndex == 1 && state.dualPaneEnabled) state.secondaryPane else state.primaryPane
        if (state.subScreen == SubScreen.BROWSER && activePane.selectedUris.isNotEmpty()) {
            clearSelection()
            return true
        }
        if (state.subScreen == SubScreen.BROWSER && activePane.currentUri.trimEnd('/') != activePane.rootUri.trimEnd('/')) {
            val parent = if (activePane.storageKind == StorageKind.LOCAL || activePane.storageKind == StorageKind.REMOVABLE) {
                File(activePane.currentUri).parentFile?.absolutePath ?: activePane.rootUri
            } else {
                val schemePrefix = activePane.currentUri.substringBefore("://") + "://" + activePane.providerId
                val rel = activePane.currentUri.removePrefix(schemePrefix)
                PathUtils.parentOfRemotePath(rel)?.let { "$schemePrefix$it" } ?: activePane.rootUri
            }
            loadDirectory(parent, state.activePaneIndex)
            return true
        }
        if (state.subScreen != SubScreen.NONE) {
            searchJob?.cancel()
            _uiState.update { it.copy(subScreen = SubScreen.NONE, previewNode = null, archiveNode = null) }
            return true
        }
        return false
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    fun showMessage(text: String) = _uiState.update { it.copy(message = text) }

    fun refreshVolumesAndPermissions() {
        app.volumeMonitor.refresh()
    }

    fun openLocalVolume(volume: StorageVolumeInfo, paneIndex: Int = 0) {
        val provider = if (volume.isPrimary) {
            app.localProvider
        } else {
            LocalStorageProvider(
                providerId = "vol_${volume.id}",
                displayName = volume.label,
                rootUri = volume.path,
                storageKind = StorageKind.REMOVABLE
            ).also { providers[it.providerId] = it }
        }
        openProviderLocation(provider, volume.path, paneIndex)
    }

    fun openLocalPath(path: String, label: String = "Internal Storage", paneIndex: Int = 0) {
        val root = Environment.getExternalStorageDirectory().absolutePath
        providers["local"] = app.localProvider
        updatePane(paneIndex) {
            it.copy(
                providerId = "local",
                providerLabel = label,
                rootUri = root,
                currentUri = path,
                storageKind = StorageKind.LOCAL,
                supportsTrash = true,
                selectedUris = emptySet()
            )
        }
        _uiState.update { it.copy(activeTab = MainTab.FILES, subScreen = SubScreen.BROWSER, activePaneIndex = paneIndex) }
        loadDirectory(path, paneIndex)
    }

    fun openCategory(category: FileCategory) {
        _uiState.update {
            it.copy(
                activeTab = MainTab.FILES,
                subScreen = SubScreen.SEARCH,
                categoryFilter = category,
                searchFilters = SearchFilters(category = category, includeHidden = settings.value.showHiddenFiles),
                searchResults = emptyList()
            )
        }
        runSearch(SearchFilters(category = category, includeHidden = settings.value.showHiddenFiles))
    }

    fun openSubScreen(screen: SubScreen) {
        if (screen == SubScreen.DIAGNOSTICS) {
            _uiState.update { it.copy(subScreen = screen, diagnosticLogs = DiagnosticLogger.readRecent()) }
        } else if (screen == SubScreen.ANALYZER) {
            _uiState.update { it.copy(subScreen = screen) }
            if (_uiState.value.analysisReport == null) runStorageAnalysis()
        } else {
            _uiState.update { it.copy(subScreen = screen) }
        }
    }

    fun openSafGrant(grant: SafGrantEntity) {
        val id = "saf_${grant.treeUri.hashCode()}"
        val provider = SafStorageProvider(app, id, grant.label, grant.treeUri)
        providers[id] = provider
        openProviderLocation(provider, grant.treeUri, 0)
    }

    fun registerSafGrant(uri: Uri, label: String) {
        viewModelScope.launch {
            dao.upsertSafGrant(SafGrantEntity(treeUri = uri.toString(), label = label))
            showMessage("Added folder '$label'")
        }
    }

    fun openProviderLocation(provider: StorageProvider, uri: String, paneIndex: Int = 0) {
        providers[provider.providerId] = provider
        val caps = provider.getCapabilities()
        updatePane(paneIndex) {
            it.copy(
                providerId = provider.providerId,
                providerLabel = provider.displayName,
                rootUri = provider.rootUri,
                currentUri = uri,
                storageKind = provider.storageKind,
                isReadOnly = caps.isReadOnly,
                supportsTrash = caps.supportsTrash,
                selectedUris = emptySet(),
                sortField = settings.value.defaultSortField,
                sortOrder = settings.value.defaultSortOrder,
                viewMode = settings.value.defaultViewMode,
                showHidden = settings.value.showHiddenFiles
            )
        }
        _uiState.update { it.copy(activeTab = MainTab.FILES, subScreen = SubScreen.BROWSER, activePaneIndex = paneIndex) }
        loadDirectory(uri, paneIndex)
    }

    fun loadDirectory(uri: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        viewModelScope.launch {
            val pane = if (paneIndex == 1) _uiState.value.secondaryPane else _uiState.value.primaryPane
            updatePane(paneIndex) { it.copy(currentUri = uri, isLoading = true, error = null, selectedUris = emptySet()) }
            val provider = resolveProvider(pane.providerId)
            if (provider == null) {
                updatePane(paneIndex) {
                    it.copy(isLoading = false, error = StorageError.NotFound("Storage provider unavailable."))
                }
                return@launch
            }
            when (val res = provider.list(uri, showHidden = pane.showHidden, limit = 1000)) {
                is StorageResult.Success -> {
                    val sorted = PathUtils.sortNodes(res.data.items, pane.sortField, pane.sortOrder, settings.value.foldersFirst)
                    updatePane(paneIndex) { it.copy(items = sorted, isLoading = false, error = null) }
                }
                is StorageResult.Failure -> {
                    updatePane(paneIndex) { it.copy(items = emptyList(), isLoading = false, error = res.error) }
                }
            }
        }
    }

    fun refreshCurrentDirectory(paneIndex: Int = _uiState.value.activePaneIndex) {
        val pane = if (paneIndex == 1) _uiState.value.secondaryPane else _uiState.value.primaryPane
        loadDirectory(pane.currentUri, paneIndex)
    }

    fun toggleDualPane() {
        val enable = !_uiState.value.dualPaneEnabled
        _uiState.update { it.copy(dualPaneEnabled = enable) }
        if (enable && _uiState.value.secondaryPane.items.isEmpty()) {
            openLocalPath(Environment.getExternalStorageDirectory().absolutePath, "Internal Storage", paneIndex = 1)
        }
    }

    fun setActivePane(index: Int) {
        _uiState.update { it.copy(activePaneIndex = index.coerceIn(0, 1)) }
    }

    fun updateSort(field: SortField, order: SortOrder, paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { pane ->
            val sorted = PathUtils.sortNodes(pane.items, field, order, settings.value.foldersFirst)
            pane.copy(sortField = field, sortOrder = order, items = sorted)
        }
    }

    fun cycleViewMode(paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { pane ->
            val next = when (pane.viewMode) {
                ViewMode.COMPACT_LIST -> ViewMode.DETAILED_LIST
                ViewMode.DETAILED_LIST -> ViewMode.GRID
                ViewMode.GRID -> ViewMode.COMPACT_LIST
            }
            pane.copy(viewMode = next)
        }
    }

    fun toggleShowHidden(paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { it.copy(showHidden = !it.showHidden) }
        refreshCurrentDirectory(paneIndex)
    }

    // Selection
    fun toggleSelection(uri: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { pane ->
            val next = if (uri in pane.selectedUris) pane.selectedUris - uri else pane.selectedUris + uri
            pane.copy(selectedUris = next)
        }
    }

    fun selectAll(paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { pane -> pane.copy(selectedUris = pane.items.map { it.uri }.toSet()) }
    }

    fun invertSelection(paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { pane ->
            val all = pane.items.map { it.uri }.toSet()
            pane.copy(selectedUris = all - pane.selectedUris)
        }
    }

    fun clearSelection(paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex) { it.copy(selectedUris = emptySet()) }
    }

    // File Operations
    fun createDirectory(name: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        viewModelScope.launch {
            val pane = currentPane(paneIndex)
            val provider = resolveProvider(pane.providerId) ?: return@launch
            when (val res = provider.createDirectory(pane.currentUri, name.trim())) {
                is StorageResult.Success -> {
                    showMessage("Created folder '${res.data.name}'")
                    refreshCurrentDirectory(paneIndex)
                }
                is StorageResult.Failure -> showMessage(res.error.message)
            }
        }
    }

    fun createFile(name: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        viewModelScope.launch {
            val pane = currentPane(paneIndex)
            val provider = resolveProvider(pane.providerId) ?: return@launch
            when (val res = provider.createFile(pane.currentUri, name.trim())) {
                is StorageResult.Success -> {
                    showMessage("Created '${res.data.name}'")
                    refreshCurrentDirectory(paneIndex)
                }
                is StorageResult.Failure -> showMessage(res.error.message)
            }
        }
    }

    fun renameNode(node: StorageNode, newName: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        viewModelScope.launch {
            val provider = resolveProvider(node.providerId) ?: return@launch
            when (val res = provider.rename(node.uri, newName.trim())) {
                is StorageResult.Success -> {
                    showMessage("Renamed to '${res.data.name}'")
                    refreshCurrentDirectory(paneIndex)
                }
                is StorageResult.Failure -> showMessage(res.error.message)
            }
        }
    }

    fun batchRename(prefix: String, suffix: String, startNumber: Int = 1) {
        viewModelScope.launch {
            val pane = currentPane(_uiState.value.activePaneIndex)
            val selected = pane.items.filter { it.uri in pane.selectedUris }
            val provider = resolveProvider(pane.providerId) ?: return@launch
            var ok = 0
            selected.forEachIndexed { idx, node ->
                val ext = if (!node.isDirectory && node.extension.isNotEmpty()) ".${node.extension}" else ""
                val newName = "$prefix${startNumber + idx}$suffix$ext"
                if (provider.rename(node.uri, newName) is StorageResult.Success) ok++
            }
            clearSelection()
            refreshCurrentDirectory()
            showMessage("Renamed $ok of ${selected.size} items")
        }
    }

    fun duplicateNode(node: StorageNode) {
        viewModelScope.launch {
            val parent = node.parentUri ?: return@launch
            val copyName = PathUtils.generateKeepBothName(node.name) { candidate ->
                currentPane(_uiState.value.activePaneIndex).items.any { it.name == candidate }
            }
            transferEngine.enqueue(
                operation = TransferOperation.COPY,
                sourceUri = node.uri,
                sourceProviderId = node.providerId,
                destinationParentUri = parent,
                destinationProviderId = node.providerId,
                displayName = copyName,
                totalBytes = node.sizeBytes,
                isDirectory = node.isDirectory,
                conflictPolicy = ConflictPolicy.KEEP_BOTH,
                verifyChecksum = settings.value.verifyTransferChecksum,
                wifiOnly = settings.value.wifiOnlyTransfers
            )
            showMessage("Queued duplicate as '$copyName'")
        }
    }

    fun stageClipboard(nodes: List<StorageNode>, isCut: Boolean) {
        if (nodes.isEmpty()) return
        val providerId = nodes.first().providerId
        _uiState.update { it.copy(clipboard = ClipboardState(nodes, providerId, isCut)) }
        clearSelection()
        showMessage("${if (isCut) "Cut" else "Copied"} ${nodes.size} item(s). Open destination and tap Paste.")
    }

    fun clearClipboard() = _uiState.update { it.copy(clipboard = null) }

    fun pasteClipboard(conflictPolicy: ConflictPolicy, paneIndex: Int = _uiState.value.activePaneIndex) {
        val clip = _uiState.value.clipboard ?: return
        val targetPane = currentPane(paneIndex)
        viewModelScope.launch {
            val op = when {
                clip.isCut -> TransferOperation.MOVE
                clip.sourceProviderId != "local" && targetPane.providerId == "local" -> TransferOperation.DOWNLOAD
                clip.sourceProviderId == "local" && targetPane.providerId != "local" -> TransferOperation.UPLOAD
                else -> TransferOperation.COPY
            }
            for (node in clip.items) {
                transferEngine.enqueue(
                    operation = op,
                    sourceUri = node.uri,
                    sourceProviderId = clip.sourceProviderId,
                    destinationParentUri = targetPane.currentUri,
                    destinationProviderId = targetPane.providerId,
                    displayName = node.name,
                    totalBytes = node.sizeBytes,
                    isDirectory = node.isDirectory,
                    conflictPolicy = conflictPolicy,
                    verifyChecksum = settings.value.verifyTransferChecksum,
                    wifiOnly = settings.value.wifiOnlyTransfers
                )
            }
            _uiState.update { it.copy(clipboard = null) }
            showMessage("Queued ${clip.items.size} transfer(s) in Transfers")
        }
    }

    fun deleteNodes(nodes: List<StorageNode>, permanent: Boolean) {
        viewModelScope.launch {
            var count = 0
            for (node in nodes) {
                val provider = resolveProvider(node.providerId) ?: continue
                val useTrash = !permanent && provider.getCapabilities().supportsTrash && node.storageKind == StorageKind.LOCAL
                val ok = if (useTrash) {
                    app.trashManager.moveToTrash(node) is StorageResult.Success
                } else {
                    provider.delete(node.uri, recursive = true) is StorageResult.Success
                }
                if (ok) count++
            }
            clearSelection()
            refreshCurrentDirectory()
            showMessage(
                if (permanent) "Permanently deleted $count item(s)"
                else "Moved $count item(s) to Trash"
            )
        }
    }

    // Trash actions
    fun restoreTrashEntry(entry: TrashEntryEntity) {
        viewModelScope.launch {
            when (val res = app.trashManager.restore(entry)) {
                is StorageResult.Success -> showMessage("Restored '${entry.displayName}'")
                is StorageResult.Failure -> showMessage(res.error.message)
            }
        }
    }

    fun deleteTrashPermanently(entry: TrashEntryEntity) {
        viewModelScope.launch {
            app.trashManager.permanentlyDelete(entry)
            showMessage("Permanently deleted '${entry.displayName}'")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            app.trashManager.emptyTrash()
            showMessage("Trash emptied")
        }
    }

    // Bookmarks
    fun toggleBookmark(node: StorageNode) {
        viewModelScope.launch {
            val exists = bookmarks.value.any { it.uri == node.uri }
            if (exists) {
                dao.deleteBookmark(node.uri)
                showMessage("Removed bookmark")
            } else {
                dao.upsertBookmark(
                    BookmarkEntity(
                        uri = node.uri,
                        label = node.name,
                        providerId = node.providerId,
                        isDirectory = node.isDirectory
                    )
                )
                showMessage("Bookmarked '${node.name}'")
            }
        }
    }

    fun openBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            val provider = resolveProvider(bookmark.providerId)
            if (provider != null) {
                openProviderLocation(provider, bookmark.uri, 0)
            } else {
                showMessage("Connection unavailable for '${bookmark.label}'")
            }
        }
    }

    // Properties & SHA-256 checksum
    fun inspectProperties(node: StorageNode) {
        _uiState.update {
            it.copy(
                propertiesDialog = FileProperties(
                    node = node,
                    storageLabel = currentPane(_uiState.value.activePaneIndex).providerLabel
                )
            )
        }
    }

    fun computePropertiesSha256() {
        val current = _uiState.value.propertiesDialog ?: return
        if (current.node.isDirectory) return
        viewModelScope.launch(Dispatchers.IO) {
            val hash = if (current.node.storageKind == StorageKind.LOCAL || current.node.storageKind == StorageKind.REMOVABLE) {
                runCatching { RustCoreBridge.fileSha256(File(current.node.uri)) }.getOrNull()
            } else {
                val provider = resolveProvider(current.node.providerId) ?: return@launch
                val stream = provider.openRead(current.node.uri).getOrNull() ?: return@launch
                stream.use { runCatching { RustCoreBridge.streamSha256(it) }.getOrNull() }
            }
            if (hash != null) {
                _uiState.update {
                    it.copy(propertiesDialog = it.propertiesDialog?.copy(sha256 = hash))
                }
            }
        }
    }

    fun dismissProperties() = _uiState.update { it.copy(propertiesDialog = null) }

    // Open / Preview / Archive
    fun openNode(node: StorageNode, paneIndex: Int = _uiState.value.activePaneIndex) {
        if (node.isDirectory) {
            loadDirectory(node.uri, paneIndex)
            return
        }
        viewModelScope.launch {
            dao.upsertRecent(
                RecentEntryEntity(
                    uri = node.uri,
                    name = node.name,
                    parentUri = node.parentUri ?: "",
                    providerId = node.providerId,
                    sizeBytes = node.sizeBytes,
                    mimeType = node.mimeType
                )
            )
            if (PathUtils.isArchive(node.name)) {
                val localFile = stageNodeToCacheIfRemote(node) ?: run {
                    showMessage("Unable to open archive.")
                    return@launch
                }
                _uiState.update {
                    it.copy(subScreen = SubScreen.ARCHIVE, archiveNode = node, archiveLocalFile = localFile, archiveLoading = true)
                }
                when (val res = ArchiveEngine.listEntries(localFile)) {
                    is StorageResult.Success -> _uiState.update { it.copy(archiveEntries = res.data, archiveLoading = false) }
                    is StorageResult.Failure -> {
                        _uiState.update { it.copy(archiveLoading = false) }
                        showMessage(res.error.message)
                    }
                }
            } else if (PathUtils.isImage(node) || PathUtils.isTextLike(node) || PathUtils.isPdf(node) || PathUtils.isVideo(node) || PathUtils.isAudio(node)) {
                val localFile = stageNodeToCacheIfRemote(node)
                if (localFile == null) {
                    showMessage("Failed to fetch remote file for preview.")
                    return@launch
                }
                _uiState.update { it.copy(subScreen = SubScreen.PREVIEW, previewNode = node, previewLocalFile = localFile) }
            } else {
                openWithExternalApp(node)
            }
        }
    }

    fun extractArchiveHere(selectedOnly: Set<String>? = null) {
        val archiveFile = _uiState.value.archiveLocalFile ?: return
        val node = _uiState.value.archiveNode ?: return
        val targetDir = if (node.storageKind == StorageKind.LOCAL && node.parentUri != null) {
            File(node.parentUri, node.name.substringBeforeLast('.'))
        } else {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), node.name.substringBeforeLast('.'))
        }
        viewModelScope.launch {
            when (val res = ArchiveEngine.extract(archiveFile, targetDir, selectedOnly)) {
                is StorageResult.Success -> {
                    showMessage("Extracted ${res.data} file(s) to ${targetDir.name}")
                    _uiState.update { it.copy(subScreen = SubScreen.BROWSER) }
                    refreshCurrentDirectory()
                }
                is StorageResult.Failure -> showMessage(res.error.message)
            }
        }
    }

    fun compressSelectionToZip(archiveName: String) {
        val pane = currentPane(_uiState.value.activePaneIndex)
        if (pane.storageKind != StorageKind.LOCAL && pane.storageKind != StorageKind.REMOVABLE) {
            showMessage("Archive creation currently works on local storage folders.")
            return
        }
        val selected = pane.items.filter { it.uri in pane.selectedUris }.map { File(it.uri) }
        if (selected.isEmpty()) return
        val finalName = if (archiveName.endsWith(".zip", ignoreCase = true)) archiveName else "$archiveName.zip"
        val outFile = File(pane.currentUri, finalName)
        viewModelScope.launch {
            when (val res = ArchiveEngine.createZip(selected, outFile)) {
                is StorageResult.Success -> {
                    clearSelection()
                    refreshCurrentDirectory()
                    showMessage("Created ${res.data.name}")
                }
                is StorageResult.Failure -> showMessage(res.error.message)
            }
        }
    }

    fun shareNode(node: StorageNode) {
        viewModelScope.launch {
            val file = stageNodeToCacheIfRemote(node) ?: return@launch showMessage("Cannot share file.")
            val uri = runCatching {
                FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            }.getOrNull() ?: return@launch showMessage("Unable to create share URI.")
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = node.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Share ${node.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openWithExternalApp(node: StorageNode) {
        viewModelScope.launch {
            val file = stageNodeToCacheIfRemote(node) ?: return@launch showMessage("Cannot open file.")
            val uri = runCatching {
                FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            }.getOrNull() ?: return@launch showMessage("Unable to build content URI.")
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, node.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                app.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                showMessage("No installed app can open ${node.name}")
            }
        }
    }

    private suspend fun stageNodeToCacheIfRemote(node: StorageNode): File? = withContext(Dispatchers.IO) {
        if (node.storageKind == StorageKind.LOCAL || node.storageKind == StorageKind.REMOVABLE) {
            return@withContext File(node.uri).takeIf { it.exists() }
        }
        val cacheDir = File(app.cacheDir, "shared").apply { mkdirs() }
        val temp = File(cacheDir, "${node.providerId}_${node.name}")
        val provider = resolveProvider(node.providerId) ?: return@withContext null
        val stream = provider.openRead(node.uri).getOrNull() ?: return@withContext null
        runCatching {
            stream.use { ins -> FileOutputStream(temp).use { outs -> ins.copyTo(outs, 64 * 1024) } }
            temp
        }.getOrNull()
    }

    // Network Management
    fun startNetworkDiscovery() = app.networkDiscovery.startDiscovery()
    fun stopNetworkDiscovery() = app.networkDiscovery.stopDiscovery()

    fun clearTestResult() {
        _uiState.update { it.copy(testConnectionResult = null, testConnectionError = null) }
    }

    fun testNetworkConnection(
        connection: NetworkConnectionEntity,
        password: String,
        sshKey: String,
        sshPassphrase: String
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, testConnectionResult = null, testConnectionError = null) }
            val provider = app.networkFactory.createProvider(
                connection,
                timeoutSeconds = settings.value.networkTimeoutSeconds,
                passwordOverride = password.ifEmpty { null },
                sshKeyOverride = sshKey.ifEmpty { null },
                sshPassphraseOverride = sshPassphrase.ifEmpty { null }
            )
            when (val res = provider.testConnection()) {
                is StorageResult.Success -> _uiState.update {
                    it.copy(isTestingConnection = false, testConnectionResult = res.data)
                }
                is StorageResult.Failure -> {
                    val err = res.error
                    if (err is StorageError.HostKeyUntrusted || err is StorageError.HostKeyChanged) {
                        _uiState.update {
                            it.copy(
                                isTestingConnection = false,
                                testConnectionError = err,
                                pendingHostKeyPrompt = PendingHostKeyPrompt(err, connection, password, sshKey, sshPassphrase, false)
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isTestingConnection = false, testConnectionError = err) }
                    }
                }
            }
            provider.close()
        }
    }

    fun saveNetworkConnection(
        connection: NetworkConnectionEntity,
        password: String,
        sshKey: String,
        sshPassphrase: String
    ) {
        viewModelScope.launch {
            dao.upsertConnection(connection)
            if (connection.saveCredentials) {
                if (password.isNotEmpty()) vault.storeSecret(CredentialVault.passwordKey(connection.id), password)
                if (sshKey.isNotEmpty()) vault.storeSecret(CredentialVault.sshKeyKey(connection.id), sshKey)
                if (sshPassphrase.isNotEmpty()) vault.storeSecret(CredentialVault.sshPassphraseKey(connection.id), sshPassphrase)
            } else {
                vault.deleteSecret(CredentialVault.passwordKey(connection.id))
                vault.deleteSecret(CredentialVault.sshKeyKey(connection.id))
                vault.deleteSecret(CredentialVault.sshPassphraseKey(connection.id))
            }
            providers.remove(connection.id)?.close()
            showMessage("Saved '${connection.name}'")
        }
    }

    fun connectSavedServer(connection: NetworkConnectionEntity) {
        viewModelScope.launch {
            val provider = app.networkFactory.createProvider(connection, settings.value.networkTimeoutSeconds)
            when (val res = provider.testConnection()) {
                is StorageResult.Success -> {
                    dao.upsertConnection(connection.copy(lastConnectedAtMs = System.currentTimeMillis()))
                    openProviderLocation(provider, provider.rootUri, 0)
                }
                is StorageResult.Failure -> {
                    val err = res.error
                    if (err is StorageError.HostKeyUntrusted || err is StorageError.HostKeyChanged) {
                        _uiState.update {
                            it.copy(
                                pendingHostKeyPrompt = PendingHostKeyPrompt(err, connection, null, null, null, true)
                            )
                        }
                    } else {
                        showMessage("${err.message} ${err.recoveryHint}")
                    }
                    provider.close()
                }
            }
        }
    }

    fun trustPendingHostKey() {
        val prompt = _uiState.value.pendingHostKeyPrompt ?: return
        viewModelScope.launch {
            val (host, port, type, fp) = when (val err = prompt.error) {
                is StorageError.HostKeyUntrusted -> listOf(err.host, err.port.toString(), err.keyType, err.fingerprint)
                is StorageError.HostKeyChanged -> listOf(err.host, err.port.toString(), err.keyType, err.newFingerprint)
                else -> return@launch
            }
            dao.upsertHostKey(HostKeyEntity("$host:$port", type, fp))
            _uiState.update { it.copy(pendingHostKeyPrompt = null) }
            showMessage("Trusted SSH host key for $host:$port")
            if (prompt.openAfterTrust) {
                connectSavedServer(prompt.connection)
            } else {
                testNetworkConnection(
                    prompt.connection,
                    prompt.passwordOverride.orEmpty(),
                    prompt.sshKeyOverride.orEmpty(),
                    prompt.sshPassOverride.orEmpty()
                )
            }
        }
    }

    fun dismissHostKeyPrompt() = _uiState.update { it.copy(pendingHostKeyPrompt = null) }

    fun disconnectServer(connectionId: String) {
        viewModelScope.launch {
            providers.remove(connectionId)?.close()
            showMessage("Disconnected")
        }
    }

    fun removeNetworkConnection(connection: NetworkConnectionEntity) {
        viewModelScope.launch {
            providers.remove(connection.id)?.close()
            vault.deleteSecret(CredentialVault.passwordKey(connection.id))
            vault.deleteSecret(CredentialVault.sshKeyKey(connection.id))
            vault.deleteSecret(CredentialVault.sshPassphraseKey(connection.id))
            dao.deleteConnection(connection.id)
            showMessage("Removed '${connection.name}'")
        }
    }

    fun forgetHostKey(hostPort: String) {
        viewModelScope.launch {
            dao.deleteHostKey(hostPort)
            showMessage("Removed trusted host key for $hostPort")
        }
    }

    // Search & Storage Analysis
    fun runSearch(filters: SearchFilters) {
        searchJob?.cancel()
        _uiState.update { it.copy(searchFilters = filters, isSearching = true, searchResults = emptyList()) }
        searchJob = viewModelScope.launch {
            val root = Environment.getExternalStorageDirectory()
            app.searchEngine.searchLocalIncremental(root, filters).collect { batch ->
                _uiState.update { it.copy(searchResults = batch) }
            }
            _uiState.update { it.copy(isSearching = false) }
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = false) }
    }

    fun runStorageAnalysis() {
        analyzerJob?.cancel()
        _uiState.update { it.copy(isAnalyzing = true) }
        analyzerJob = viewModelScope.launch {
            val report = StorageAnalyzer.analyze(Environment.getExternalStorageDirectory())
            _uiState.update { it.copy(analysisReport = report, isAnalyzing = false) }
        }
    }

    fun deleteAnalyzedFile(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            if (file.exists()) {
                if (file.isDirectory) file.deleteRecursively() else file.delete()
            }
            runStorageAnalysis()
        }
    }

    // Settings
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { app.settingsStore.update(transform) }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val size = app.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            _uiState.update { it.copy(cacheSizeBytes = size) }
        }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            app.cacheDir.listFiles()?.forEach { f ->
                if (f.isDirectory) f.deleteRecursively() else f.delete()
            }
            refreshCacheSize()
            showMessage("Cache cleared")
        }
    }

    fun clearAllCredentials() {
        vault.clearAll()
        showMessage("Cleared all saved credentials")
    }

    fun clearDiagnosticLogs() {
        DiagnosticLogger.clear()
        _uiState.update { it.copy(diagnosticLogs = emptyList()) }
    }

    fun exportSettingsJson(): String = app.settingsStore.exportToJson(settings.value)

    fun importSettingsJson(json: String) {
        viewModelScope.launch {
            val ok = app.settingsStore.importFromJson(json)
            showMessage(if (ok) "Settings imported" else "Invalid settings JSON")
        }
    }

    fun newConnectionId(): String = UUID.randomUUID().toString()

    private suspend fun resolveProvider(providerId: String): StorageProvider? {
        providers[providerId]?.let { return it }
        if (providerId == "local") return app.localProvider
        val conn = dao.getConnectionById(providerId) ?: return null
        return app.networkFactory.createProvider(conn, settings.value.networkTimeoutSeconds).also {
            providers[providerId] = it
        }
    }

    private fun currentPane(index: Int): PaneState =
        if (index == 1 && _uiState.value.dualPaneEnabled) _uiState.value.secondaryPane else _uiState.value.primaryPane

    private fun updatePane(index: Int, transform: (PaneState) -> PaneState) {
        _uiState.update { state ->
            if (index == 1) state.copy(secondaryPane = transform(state.secondaryPane))
            else state.copy(primaryPane = transform(state.primaryPane))
        }
    }
}
