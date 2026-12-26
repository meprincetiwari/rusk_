package com.example

import com.example.ui.components.RuskMediaDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import com.example.tools.sortSearchResults
import com.example.tools.MediaCatalog
import android.media.MediaScannerConnection
import android.provider.MediaStore
import android.os.Looper
import android.os.Handler
import android.database.ContentObserver
import com.example.tools.SearchSort
import kotlinx.coroutines.isActive
import android.util.Log
import android.provider.Settings
import android.os.Build
import android.content.ClipData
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
    NONE, BROWSER, TRASH, ANALYZER, SEARCH, ARCHIVE, PREVIEW, LICENSES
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

data class PendingPaste(
    val clipboard: ClipboardState,
    val paneIndex: Int,
    val providerId: String,
    val destinationUri: String,
    val browserSession: Long,
    val conflictIndices: Set<Int> = emptySet(),
    val allowReplace: Boolean = true
)

data class MainUiState(
    val activeTab: MainTab = MainTab.FILES,
    val subScreen: SubScreen = SubScreen.NONE,
    val primaryPane: PaneState = PaneState(),
    val secondaryPane: PaneState = PaneState(),
    val dualPaneEnabled: Boolean = false,
    val activePaneIndex: Int = 0,
    val clipboard: ClipboardState? = null,
    val pasteChecking: Boolean = false,
    val pendingPaste: PendingPaste? = null,
    val message: String? = null,
    val messageOpensTransfers: Boolean = false,
    val returnToBrowserFromTransfers: Boolean = false,
    val isTestingConnection: Boolean = false,
    val testConnectionResult: String? = null,
    val testConnectionError: StorageError? = null,
    val pendingHostKeyPrompt: PendingHostKeyPrompt? = null,
    val propertiesDialog: FileProperties? = null,
    val previewReturnScreen: SubScreen = SubScreen.NONE,
    val previewGallery: List<StorageNode> = emptyList(),
    val previewNode: StorageNode? = null,
    val previewLocalFile: File? = null,
    val previewLoading: Boolean = false,
    val archiveNode: StorageNode? = null,
    val archiveLocalFile: File? = null,
    val archiveEntries: List<ArchiveItem> = emptyList(),
    val archiveLoading: Boolean = false,
    val searchFilters: SearchFilters = SearchFilters(),
    val searchResults: List<StorageNode> = emptyList(),
    val searchSession: Long = 0,
    val browserSession: Long = 0,
    val deleting: Boolean = false,
    val isSearching: Boolean = false,
    val analysisReport: StorageAnalysisReport? = null,
    val isAnalyzing: Boolean = false,
    val categoryFilter: FileCategory? = null,
    val cacheSizeBytes: Long = 0L,
    val unlocked: Boolean = false,
    val securityReady: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuskApplication
    private val dao = app.database.dao()
    private val vault = app.credentialVault
    private val providers = java.util.concurrent.ConcurrentHashMap<String, StorageProvider>().apply { put("local", app.localProvider) }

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
    private var mediaGeneration = 0L
    private data class MediaSnapshot(val version: Long, val nodes: List<StorageNode>)
    private val mediaSnapshots = mutableMapOf<Pair<FileCategory, Boolean>, MediaSnapshot>()
    private val removedMediaPaths = linkedSetOf<String>()
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { mediaGeneration++ }
    }
    private var previewJob: Job? = null
    suspend fun readSavedSettings(): AppSettings = app.settingsStore.settingsFlow.first()
    suspend fun persistBiometricLock(enabled: Boolean) = app.settingsStore.update { it.copy(biometricLockEnabled = enabled) }
    private val directoryJobs = arrayOfNulls<Job>(2)
    private var analyzerJob: Job? = null

    init {
        app.volumeMonitor.start()
        observeTransferCompletion()
        runCatching {
            app.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
            app.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
        }
        viewModelScope.launch {
            transferEngine.recoverInterruptedOnStartup()
            app.trashManager.purgeExpired(readSavedSettings().trashRetentionDays)
            refreshCacheSize()
        }
        viewModelScope.launch {
            settings.collect { s ->
                transferEngine.updateConcurrency(s.maxConcurrentTransfers)
            }
        }
    }

    private fun observeTransferCompletion() {
        viewModelScope.launch {
            val previous = mutableMapOf<String, String>()
            dao.observeTransfers().collect { tasks ->
                val finished = tasks.filter { previous[it.id] != null && previous[it.id] != it.status && it.status in setOf("COMPLETED", "FAILED", "CANCELLED") }
                tasks.forEach { previous[it.id] = it.status }
                if (finished.isNotEmpty()) {
                    mediaGeneration++
                    val state = _uiState.value
                    if (state.subScreen == SubScreen.BROWSER) {
                        for (index in 0..(if (state.dualPaneEnabled) 1 else 0)) {
                            val pane = currentPane(index)
                            if (finished.any { it.destinationProviderId == pane.providerId || it.sourceProviderId == pane.providerId }) refreshCurrentDirectory(index)
                        }
                    }
                    if (state.subScreen == SubScreen.ANALYZER) runStorageAnalysis()
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { app.contentResolver.unregisterContentObserver(mediaObserver) }
        app.volumeMonitor.stop()
        app.networkDiscovery.stopDiscovery()
        viewModelScope.launch {
            providers.values.filter { it.providerId != "local" }.forEach { runCatching { it.close() } }
        }
    }

    fun selectTab(tab: MainTab) {
        searchJob?.cancel()
        previewJob?.cancel()
        _uiState.update { it.copy(activeTab = tab, subScreen = SubScreen.NONE, categoryFilter = null, previewLoading = false, returnToBrowserFromTransfers = false) }
    }

    fun setSecurityReady() { _uiState.update { it.copy(securityReady = true) } }

    fun setLocked(locked: Boolean) {
        _uiState.update { it.copy(unlocked = !locked, pendingPaste = if (locked) null else it.pendingPaste) }
    }

    fun openTransfersShortcut() {
        val state = _uiState.value
        if (state.subScreen == SubScreen.BROWSER) {
            _uiState.update { it.copy(activeTab = MainTab.TRANSFERS, subScreen = SubScreen.NONE, returnToBrowserFromTransfers = true) }
        } else if (state.activeTab != MainTab.TRANSFERS) {
            selectTab(MainTab.TRANSFERS)
        }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        if (state.activeTab == MainTab.TRANSFERS && state.returnToBrowserFromTransfers) {
            _uiState.update { it.copy(activeTab = MainTab.FILES, subScreen = SubScreen.BROWSER, returnToBrowserFromTransfers = false) }
            return true
        }
        if (state.previewLoading) {
            previewJob?.cancel()
            _uiState.update { it.copy(previewLoading = false, subScreen = state.previewReturnScreen,
                previewNode = null, previewLocalFile = null, previewGallery = emptyList()) }
            return true
        }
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
        if (state.subScreen == SubScreen.PREVIEW || state.subScreen == SubScreen.ARCHIVE) {
            previewJob?.cancel()
            _uiState.update { it.copy(subScreen = state.previewReturnScreen, previewNode = null,
                previewLocalFile = null, previewGallery = emptyList(), archiveNode = null,
                archiveLocalFile = null, archiveEntries = emptyList(), archiveLoading = false) }
            return true
        }
        if (state.subScreen != SubScreen.NONE) {
            searchJob?.cancel()
            previewJob?.cancel()
            _uiState.update { it.copy(subScreen = SubScreen.NONE, previewNode = null, archiveNode = null,
                categoryFilter = null, isSearching = false) }
            return true
        }
        return false
    }

    fun clearMessage() = _uiState.update { it.copy(message = null, messageOpensTransfers = false) }

    fun showMessage(text: String) = _uiState.update { it.copy(message = text, messageOpensTransfers = false) }

    private fun showTransferMessage(text: String) = _uiState.update { it.copy(message = text, messageOpensTransfers = true) }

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
        val root = File(path).absolutePath
        providers["local"] = app.localProvider
        updatePane(paneIndex) {
            it.copy(
                providerId = "local",
                providerLabel = label,
                rootUri = root,
                currentUri = path,
                storageKind = StorageKind.LOCAL,
                supportsTrash = true,
                isReadOnly = false,
                items = emptyList(),
                isLoading = true,
                error = null,
                sortField = if (label == "Camera") SortField.DATE else settings.value.defaultSortField,
                sortOrder = if (label == "Camera") SortOrder.DESC else settings.value.defaultSortOrder,
                viewMode = if (label == "Camera") ViewMode.GRID else settings.value.defaultViewMode,
                showHidden = settings.value.showHiddenFiles,
                selectedUris = emptySet()
            )
        }
        _uiState.update { it.copy(activeTab = MainTab.FILES, subScreen = SubScreen.BROWSER, activePaneIndex = paneIndex, browserSession = it.browserSession + 1) }
        loadDirectory(path, paneIndex)
    }

    fun openCategory(category: FileCategory) {
        val filters = SearchFilters(category = category, includeHidden = settings.value.showHiddenFiles)
        val cached = mediaSnapshots[category to filters.includeHidden]?.nodes.orEmpty()
        _uiState.update { it.copy(activeTab = MainTab.FILES, subScreen = SubScreen.SEARCH,
            categoryFilter = category, searchFilters = filters, searchResults = cached,
            searchSession = it.searchSession + 1) }
        runSearch(filters)
    }

    fun openSubScreen(screen: SubScreen) {
        if (screen == SubScreen.SEARCH) {
            searchJob?.cancel()
            _uiState.update { it.copy(subScreen = screen, categoryFilter = null,
                searchFilters = SearchFilters(includeHidden = settings.value.showHiddenFiles),
                searchResults = emptyList(), isSearching = false, searchSession = it.searchSession + 1) }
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
        _uiState.update { it.copy(activeTab = MainTab.FILES, subScreen = SubScreen.BROWSER, activePaneIndex = paneIndex, browserSession = it.browserSession + 1) }
        loadDirectory(uri, paneIndex)
    }

    fun loadDirectory(uri: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        directoryJobs[paneIndex]?.cancel()
        val pane = if (paneIndex == 1) _uiState.value.secondaryPane else _uiState.value.primaryPane
        updatePane(paneIndex) {
            it.copy(currentUri = uri, items = emptyList(), isLoading = true, error = null, selectedUris = emptySet())
        }
        directoryJobs[paneIndex] = viewModelScope.launch {
            val provider = resolveProvider(pane.providerId)
            if (provider == null) {
                updatePane(paneIndex) {
                    it.copy(isLoading = false, error = StorageError.NotFound("Storage provider unavailable."))
                }
                return@launch
            }
            val local = pane.storageKind == StorageKind.LOCAL || pane.storageKind == StorageKind.REMOVABLE
            // The local provider reads one directory snapshot. Do not truncate camera folders at 1,000.
            val limit = if (local) Int.MAX_VALUE else 1000
            val res = provider.list(uri, showHidden = pane.showHidden, limit = limit)
            if (!isActive) return@launch
            when (res) {
                is StorageResult.Success -> {
                    val latest = if (paneIndex == 1) _uiState.value.secondaryPane else _uiState.value.primaryPane
                    val foldersFirst = settings.value.foldersFirst
                    val sorted = withContext(Dispatchers.Default) {
                        PathUtils.sortNodes(res.data.items, latest.sortField, latest.sortOrder, foldersFirst)
                    }
                    if (!isActive) return@launch
                    updatePane(paneIndex) {
                        if (it.providerId != pane.providerId || it.currentUri != uri) it
                        else {
                            val finalItems = if (it.sortField == latest.sortField && it.sortOrder == latest.sortOrder) sorted
                                else PathUtils.sortNodes(res.data.items, it.sortField, it.sortOrder, foldersFirst)
                            it.copy(items = finalItems, isLoading = false, error = null)
                        }
                    }
                }
                is StorageResult.Failure -> updatePane(paneIndex) {
                    if (it.providerId != pane.providerId || it.currentUri != uri) it
                    else it.copy(items = emptyList(), isLoading = false, error = res.error)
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
            showTransferMessage("Queued duplicate as '$copyName'")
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

    fun queuePickedUploads(uris: List<Uri>, destinationId: String, destinationFolder: String) {
        viewModelScope.launch {
            var queued = 0
            var failed = 0
            val destination = resolveProvider(destinationId)
            if (destination == null || destination.storageKind !in setOf(StorageKind.SMB, StorageKind.SFTP, StorageKind.WEBDAV, StorageKind.FTP, StorageKind.FTPS) || destination.getCapabilities().isReadOnly) {
                showMessage("Upload destination is unavailable or read-only.")
                return@launch
            }
            val source = resolveProvider("picked-upload-documents") ?: return@launch
            val preferences = settings.value
            for (uri in uris.distinct()) {
                try {
                    if (uri.scheme != "content") throw java.io.IOException("Unsupported document")
                    // Persist permission for queued transfers and retries, not the file contents.
                    app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val node = source.stat(uri.toString()).getOrNull() ?: throw java.io.IOException("Document unavailable")
                    transferEngine.enqueue(
                        operation = TransferOperation.UPLOAD,
                        sourceUri = node.uri, sourceProviderId = source.providerId,
                        destinationParentUri = destinationFolder, destinationProviderId = destinationId,
                        displayName = node.name, totalBytes = node.sizeBytes,
                        conflictPolicy = ConflictPolicy.KEEP_BOTH,
                        verifyChecksum = preferences.verifyTransferChecksum,
                        wifiOnly = preferences.wifiOnlyTransfers
                    )
                    queued++
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { failed++ }
            }
            if (queued > 0) {
                showTransferMessage(if (failed == 0) "Queued $queued upload(s)" else "Queued $queued upload(s). $failed could not be accessed.")
            } else if (failed > 0) {
                showMessage("$failed file(s) could not be accessed; select them again.")
            }
        }
    }

    private fun pasteDestinationUnchanged(request: PendingPaste): Boolean {
        val state = _uiState.value
        val pane = currentPane(request.paneIndex)
        return state.unlocked && state.subScreen == SubScreen.BROWSER &&
            state.browserSession == request.browserSession && state.clipboard === request.clipboard &&
            (request.paneIndex == 0 || state.dualPaneEnabled) &&
            pane.providerId == request.providerId && pane.currentUri == request.destinationUri && !pane.isReadOnly
    }

    fun requestPaste(paneIndex: Int) {
        val state = _uiState.value
        val clip = state.clipboard ?: return
        val pane = currentPane(paneIndex)
        if (!state.unlocked || state.pasteChecking || state.pendingPaste != null || clip.items.isEmpty() || pane.isReadOnly) return
        if (pane.storageKind == StorageKind.SAF) {
            showMessage("Pasting into document trees is not supported yet.")
            return
        }
        val request = PendingPaste(clip, paneIndex, pane.providerId, pane.currentUri, state.browserSession)
        _uiState.update { it.copy(pasteChecking = true) }
        viewModelScope.launch {
            try {
                val provider = resolveProvider(request.providerId) ?: throw java.io.IOException("Destination unavailable")
                if (provider.getCapabilities().isReadOnly) throw java.io.IOException("Destination is read-only")
                val conflicts = mutableSetOf<Int>()
                var allowReplace = true
                val incomingNames = mutableMapOf<String, Int>()
                for ((index, node) in clip.items.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    if (!pasteDestinationUnchanged(request)) return@launch
                    require(node.name.isNotBlank() && node.name != "." && node.name != ".." && !node.name.contains('/') && !node.name.contains('\\')) { "Invalid filename" }
                    val target = request.destinationUri.trimEnd('/') + "/" + node.name
                    // Multiple incoming files with the same name must not overwrite one another.
                    val key = node.name.lowercase(java.util.Locale.ROOT)
                    val prior = incomingNames.putIfAbsent(key, index)
                    if (prior != null) {
                        conflicts.add(index)
                        allowReplace = false
                    }
                    when (val exists = provider.exists(target)) {
                        is StorageResult.Failure -> throw java.io.IOException(exists.error.message)
                        is StorageResult.Success -> if (exists.data) {
                            conflicts.add(index)
                            val existing = when (val result = provider.stat(target)) {
                                is StorageResult.Success -> result.data
                                is StorageResult.Failure -> throw java.io.IOException(result.error.message)
                            }
                            if (node.isDirectory || existing.isDirectory || existing.isSymlink ||
                                (node.providerId == request.providerId && node.uri == target)) allowReplace = false
                        }
                    }
                }
                if (!pasteDestinationUnchanged(request)) return@launch
                if (conflicts.isEmpty()) {
                    enqueuePaste(request, ConflictPolicy.CANCEL)
                } else {
                    _uiState.update { it.copy(pendingPaste = request.copy(conflictIndices = conflicts.toSet(), allowReplace = allowReplace)) }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showMessage("Could not check destination: ${e.message ?: "Try again"}") }
            finally { _uiState.update { it.copy(pasteChecking = false) } }
        }
    }

    fun dismissPasteConflict() = _uiState.update { it.copy(pendingPaste = null) }

    fun confirmPaste(policy: ConflictPolicy) {
        val request = _uiState.value.pendingPaste ?: return
        dismissPasteConflict()
        if (policy == ConflictPolicy.CANCEL || !pasteDestinationUnchanged(request)) return
        if (policy == ConflictPolicy.REPLACE && !request.allowReplace) return
        if (policy !in setOf(ConflictPolicy.REPLACE, ConflictPolicy.KEEP_BOTH, ConflictPolicy.SKIP)) return
        _uiState.update { it.copy(pasteChecking = true) }
        viewModelScope.launch {
            try { enqueuePaste(request, policy) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { showMessage("Could not queue paste: ${e.message ?: "Try again"}") }
            finally { _uiState.update { it.copy(pasteChecking = false) } }
        }
    }

    private suspend fun enqueuePaste(request: PendingPaste, policy: ConflictPolicy) {
        if (!pasteDestinationUnchanged(request)) return
        val clip = request.clipboard
        val op = when {
            clip.isCut -> TransferOperation.MOVE
            clip.sourceProviderId != "local" && request.providerId == "local" -> TransferOperation.DOWNLOAD
            clip.sourceProviderId == "local" && request.providerId != "local" -> TransferOperation.UPLOAD
            else -> TransferOperation.COPY
        }
        var queued = 0
        var failed = 0
        val prefs = settings.value
        for ((index, node) in clip.items.withIndex()) {
            currentCoroutineContext().ensureActive()
            // Do not give nonconflicting items permission to overwrite a late-arriving file.
            val itemPolicy = if (index in request.conflictIndices) policy else ConflictPolicy.CANCEL
            if (itemPolicy == ConflictPolicy.SKIP) continue
            try {
                transferEngine.enqueue(
                    operation = op,
                    sourceUri = node.uri,
                    sourceProviderId = node.providerId,
                    destinationParentUri = request.destinationUri,
                    destinationProviderId = request.providerId,
                    displayName = node.name,
                    totalBytes = node.sizeBytes,
                    isDirectory = node.isDirectory,
                    conflictPolicy = itemPolicy,
                    verifyChecksum = prefs.verifyTransferChecksum,
                    wifiOnly = prefs.wifiOnlyTransfers
                )
                queued++
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failed++ }
        }
        if (queued > 0 && failed == 0) {
            _uiState.update { if (it.clipboard === clip) it.copy(clipboard = null) else it }
        }
        if (queued > 0) showTransferMessage(if (failed == 0) "Queued $queued transfer(s)" else "Queued $queued transfer(s); $failed could not be queued")
        else showMessage(if (failed > 0) "Could not queue transfer. Try again." else "No items pasted")
    }

    fun deleteNodes(nodes: List<StorageNode>, permanent: Boolean) {
        if (_uiState.value.deleting || nodes.isEmpty()) return
        val origin = _uiState.value
        if (origin.subScreen == SubScreen.SEARCH || origin.previewReturnScreen == SubScreen.SEARCH) {
            searchJob?.cancel()
            _uiState.update { it.copy(isSearching = false) }
        }
        _uiState.update { it.copy(deleting = true) }
        viewModelScope.launch {
            val removed = mutableSetOf<String>()
            var firstError: String? = null
            try {
                for (node in nodes.distinctBy { it.uri }) {
                    val provider = resolveProvider(node.providerId)
                    if (provider == null) { firstError = firstError ?: "Storage unavailable"; continue }
                    val result = if (permanent) provider.delete(node.uri, recursive = true)
                        else if (provider.getCapabilities().supportsTrash && node.storageKind == StorageKind.LOCAL)
                            app.trashManager.moveToTrash(node)
                        else StorageResult.Failure(StorageError.PermissionDenied("Trash is unavailable for this location."))
                    when (result) {
                        is StorageResult.Success -> {
                            removed.add(node.uri)
                            if (node.storageKind == StorageKind.LOCAL) {
                                runCatching { MediaScannerConnection.scanFile(app, arrayOf(node.uri), null, null) }
                            }
                        }
                        is StorageResult.Failure -> firstError = firstError ?: result.error.message
                    }
                }
                if (removed.isNotEmpty()) {
                    mediaGeneration++
                    removedMediaPaths.addAll(removed)
                    while (removedMediaPaths.size > 4096) removedMediaPaths.remove(removedMediaPaths.first())
                    mediaSnapshots.replaceAll { _, value -> value.copy(nodes = value.nodes.filterNot { it.uri in removed }) }
                    _uiState.update { state ->
                        val stillPreview = state.subScreen == SubScreen.PREVIEW && origin.subScreen == SubScreen.PREVIEW
                        state.copy(searchResults = state.searchResults.filterNot { it.uri in removed },
                            primaryPane = state.primaryPane.copy(items = state.primaryPane.items.filterNot { it.uri in removed }, selectedUris = emptySet()),
                            secondaryPane = state.secondaryPane.copy(items = state.secondaryPane.items.filterNot { it.uri in removed }, selectedUris = emptySet()),
                            subScreen = if (stillPreview) state.previewReturnScreen else state.subScreen,
                            previewGallery = if (stillPreview) emptyList() else state.previewGallery,
                            previewNode = if (stillPreview) null else state.previewNode,
                            previewLocalFile = if (stillPreview) null else state.previewLocalFile)
                    }
                }
                val success = if (permanent) "Deleted ${removed.size} item(s)" else "Moved ${removed.size} item(s) to Trash"
                showMessage(if (removed.size == nodes.size) success else "$success. ${nodes.size - removed.size} failed: ${firstError ?: "Unknown error"}")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showMessage("Deletion stopped: ${e.message ?: "I/O error"}") }
            finally { _uiState.update { it.copy(deleting = false) } }
        }
    }

    private suspend fun refreshAnalysisAfterTrashChange() {
        analyzerJob?.cancel()
        val capacity = withContext(Dispatchers.IO) { LocalStorageProvider.queryCapacity(Environment.getExternalStorageDirectory().absolutePath) }
        _uiState.update { state -> state.copy(analysisReport = state.analysisReport?.let { it.copy(capacity = capacity ?: it.capacity) }, isAnalyzing = false) }
        refreshVolumesAndPermissions()
        if (_uiState.value.analysisReport != null) runStorageAnalysis()
    }

    // Trash actions
    fun restoreTrashEntry(entry: TrashEntryEntity) {
        if (_uiState.value.deleting) return
        _uiState.update { it.copy(deleting = true) }
        viewModelScope.launch {
            try { when (val res = app.trashManager.restore(entry)) {
                is StorageResult.Success -> {
                    mediaGeneration++
                    removedMediaPaths.remove(entry.originalPath)
                    removedMediaPaths.remove(res.data)
                    mediaSnapshots.clear()
                    runCatching { MediaScannerConnection.scanFile(app, arrayOf(res.data), null, null) }
                    showMessage("Restored '${entry.displayName}'")
                    refreshAnalysisAfterTrashChange()
                }
                is StorageResult.Failure -> showMessage(res.error.message)
            } } finally { _uiState.update { it.copy(deleting = false) } }
        }
    }

    fun deleteTrashPermanently(entry: TrashEntryEntity) {
        viewModelScope.launch {
            when (val result = app.trashManager.permanentlyDelete(entry)) {
                is StorageResult.Success -> { refreshAnalysisAfterTrashChange(); showMessage("Permanently deleted '${entry.displayName}'") }
                is StorageResult.Failure -> showMessage(result.error.message)
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            when (val result = app.trashManager.emptyTrash()) {
                is StorageResult.Success -> { refreshAnalysisAfterTrashChange(); showMessage("Trash emptied") }
                is StorageResult.Failure -> showMessage(result.error.message)
            }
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
    fun openNode(node: StorageNode, paneIndex: Int = _uiState.value.activePaneIndex) = openNodeInternal(node, paneIndex, null)

    fun openSearchNode(node: StorageNode, displayed: List<StorageNode>) {
        if (node.isDirectory && node.storageKind == StorageKind.LOCAL) openLocalPath(node.uri, node.name)
        else openNodeInternal(node, 0, displayed)
    }

    private fun openNodeInternal(node: StorageNode, paneIndex: Int, displayed: List<StorageNode>?) {
        previewJob?.cancel()
        val origin = _uiState.value
        _uiState.update { it.copy(previewLoading = false) }
        if (!node.isDirectory && (PathUtils.isImage(node) || PathUtils.isVideo(node)) &&
            (node.storageKind == StorageKind.LOCAL || node.storageKind == StorageKind.REMOVABLE)) {
            val candidates = displayed ?: currentPane(paneIndex).items
            val gallery = candidates.filter { !it.isDirectory && it.providerId == node.providerId &&
                (it.storageKind == StorageKind.LOCAL || it.storageKind == StorageKind.REMOVABLE) &&
                (if (PathUtils.isImage(node)) PathUtils.isImage(it) else PathUtils.isVideo(it)) }
            _uiState.update { it.copy(previewReturnScreen = origin.subScreen, previewGallery =
                if (gallery.any { item -> item.uri == node.uri }) gallery else listOf(node),
                subScreen = SubScreen.PREVIEW, previewNode = node, previewLocalFile = File(node.uri)) }
            viewModelScope.launch { runCatching { recordRecent(node) }.onFailure { if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "Recent entry not saved", it) } }
            return
        }
        if (node.isDirectory) {
            loadDirectory(node.uri, paneIndex)
            return
        }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            try { recordRecent(node) } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "Recent entry not saved", e) }
            if (PathUtils.isArchive(node.name)) {
                val localFile = stageNodeToCacheIfRemote(node) ?: run {
                    showMessage("Unable to open archive.")
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        previewReturnScreen = origin.subScreen,
                        subScreen = SubScreen.ARCHIVE,
                        archiveNode = node,
                        archiveLocalFile = localFile,
                        archiveLoading = true
                    )
                }
                when (val res = ArchiveEngine.listEntries(localFile)) {
                    is StorageResult.Success -> _uiState.update { it.copy(archiveEntries = res.data, archiveLoading = false) }
                    is StorageResult.Failure -> {
                        _uiState.update { it.copy(archiveLoading = false) }
                        showMessage(res.error.message)
                    }
                }
            } else if (PathUtils.isImage(node) || PathUtils.isTextLike(node) || PathUtils.isPdf(node) || PathUtils.isVideo(node) || PathUtils.isAudio(node)) {
                val remote = node.storageKind != StorageKind.LOCAL && node.storageKind != StorageKind.REMOVABLE
                if (remote) _uiState.update { it.copy(previewLoading = true, previewNode = node,
                    previewLocalFile = null, previewGallery = emptyList(),
                    previewReturnScreen = origin.subScreen, subScreen = SubScreen.PREVIEW) }
                val localFile = stageNodeToCacheIfRemote(node)
                currentCoroutineContext().ensureActive()
                if (localFile == null) {
                    if (remote) _uiState.update { it.copy(previewLoading = false, subScreen = origin.subScreen,
                        previewNode = null, previewLocalFile = null, previewGallery = emptyList()) }
                    showMessage("Unable to prepare preview. Check the connection and available phone storage, then retry.")
                    return@launch
                }
                currentCoroutineContext().ensureActive()
                _uiState.update { it.copy(previewReturnScreen = origin.subScreen, previewGallery = emptyList(), subScreen = SubScreen.PREVIEW, previewNode = node, previewLocalFile = localFile, previewLoading = false) }
            } else {
                openWithExternalApp(node)
            }
        }
    }

    private suspend fun recordRecent(node: StorageNode) {
        dao.upsertRecent(RecentEntryEntity(uri = node.uri, name = node.name, parentUri = node.parentUri.orEmpty(),
            providerId = node.providerId, sizeBytes = node.sizeBytes, mimeType = node.mimeType))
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
            if (node.extension == "apks" || node.extension == "xapk") {
                showMessage("Split APK bundles are not supported yet. Select a standalone APK.")
                return@launch
            }
            val apk = node.extension == "apk"
            if (apk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
                showMessage("Allow installs from rusk_ only if you trust the APK, then return and tap it again.")
                try {
                    app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    if (com.example.BuildConfig.DEBUG) Log.w("rusk.open", "Cannot open install permission settings", e)
                    showMessage("Open Android Settings > Install unknown apps, then select rusk_.")
                }
                return@launch
            }
            val file = stageNodeToCacheIfRemote(node) ?: return@launch showMessage("Cannot open file.")
            val uri = runCatching {
                FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            }.getOrElse {
                if (com.example.BuildConfig.DEBUG) Log.w("rusk.open", "Cannot create file URI", it)
                return@launch showMessage("Unable to share this file with another app.")
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, if (apk) "application/vnd.android.package-archive" else node.mimeType)
                clipData = ClipData.newRawUri("file", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                if (apk) {
                    // Android's Package Installer must display and approve the installation.
                    app.startActivity(intent)
                } else {
                    app.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } catch (e: Exception) {
                if (com.example.BuildConfig.DEBUG) Log.w("rusk.open", "External viewer or installer failed", e)
                showMessage(if (apk) "Unable to open Package Installer. Check Android restrictions and APK format."
                    else "No installed app can open ${node.name}")
            }
        }
    }

    // Use only the already connected provider, never create a session per tile.
    suspend fun loadRemoteImageThumbnail(node: StorageNode): android.graphics.Bitmap? {
        if (!RuskMediaDecoder.isRemoteImage(node)) return null
        val provider = providers[node.providerId] ?: return null
        return RuskMediaDecoder.remoteThumbnail(node, app.cacheDir) {
            provider.openRead(node.uri).getOrNull()
        }
    }

    private suspend fun stageNodeToCacheIfRemote(node: StorageNode): File? = withContext(Dispatchers.IO) {
        if (node.storageKind == StorageKind.LOCAL || node.storageKind == StorageKind.REMOVABLE) {
            return@withContext File(node.uri).takeIf { it.exists() }
        }
        val provider = resolveProvider(node.providerId) ?: return@withContext null
        val safeName = File(node.name).name.takeIf { it.isNotBlank() && it != "." && it != ".." }
            ?: return@withContext null
        // Unique directory for each fetch: no collision across shares or concurrent viewers.
        val folder = File(File(app.cacheDir, "shared"), UUID.randomUUID().toString())
        val partial = File(folder, "download.part")
        val ready = File(folder, safeName)
        // A server file literally named download.part needs a different temporary name.
        val staging = if (partial == ready) File(folder, "download.tmp") else partial
        var completed = false
        try {
            if (!folder.mkdirs()) return@withContext null
            val expected = provider.stat(node.uri).getOrNull()?.sizeBytes ?: node.sizeBytes
            if (expected > 0 && expected > folder.usableSpace) return@withContext null
            val stream = provider.openRead(node.uri).getOrNull() ?: return@withContext null
            var count = 0L
            stream.use { input ->
                FileOutputStream(staging).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        output.write(buffer, 0, n)
                        count += n
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (expected > 0 && count != expected) return@withContext null
            if (!staging.renameTo(ready)) return@withContext null
            completed = true
            ready
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (com.example.BuildConfig.DEBUG) Log.w("rusk.preview", "Remote download failed", e)
            null
        } finally { if (!completed) folder.deleteRecursively() }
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
                val saved = (password.isEmpty() || vault.storeSecret(CredentialVault.passwordKey(connection.id), password)) &&
                    (sshKey.isEmpty() || vault.storeSecret(CredentialVault.sshKeyKey(connection.id), sshKey)) &&
                    (sshPassphrase.isEmpty() || vault.storeSecret(CredentialVault.sshPassphraseKey(connection.id), sshPassphrase))
                if (!saved) { showMessage("Credential encryption failed. Edit the server and re-enter its credentials."); return@launch }
            } else {
                vault.deleteSecret(CredentialVault.passwordKey(connection.id))
                vault.deleteSecret(CredentialVault.sshKeyKey(connection.id))
                vault.deleteSecret(CredentialVault.sshPassphraseKey(connection.id))
            }
            providers.remove(connection.id)?.close()
            if (!connection.saveCredentials) {
                providers[connection.id] = app.networkFactory.createProvider(connection, settings.value.networkTimeoutSeconds,
                    passwordOverride = password, sshKeyOverride = sshKey.ifEmpty { null }, sshPassphraseOverride = sshPassphrase.ifEmpty { null })
            }
            showMessage("Saved '${connection.name}'")
        }
    }

    fun connectSavedServer(connection: NetworkConnectionEntity) {
        viewModelScope.launch {
            val provider = providers[connection.id] ?: app.networkFactory.createProvider(connection, settings.value.networkTimeoutSeconds)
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
                        if (com.example.BuildConfig.DEBUG) Log.w("rusk.network", "Connect failed: ${err.message}")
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
    fun runSearch(filters: SearchFilters) = performSearch(filters, false)

    fun refreshSearch() = performSearch(_uiState.value.searchFilters, true)

    private fun performSearch(filters: SearchFilters, force: Boolean) {
        searchJob?.cancel()
        val category = filters.category
        val media = MediaCatalog.supports(category)
        val generation = mediaGeneration
        val key = category?.let { it to filters.includeHidden }
        val cached = key?.let { mediaSnapshots[it] }
        // Never clear an existing media grid just to refresh its index.
        val cacheHit = media && !force && cached != null && cached.version == generation
        _uiState.update { state -> state.copy(searchFilters = filters, isSearching = !cacheHit,
            searchResults = if (media && cached != null && filters.query.isBlank()) cached.nodes
                else if (media && state.searchFilters == filters) state.searchResults else emptyList()) }
        searchJob = viewModelScope.launch {
            try {
                if (media && category != null && key != null) {
                    val nodes = if (!force && cached != null && cached.version == generation) cached.nodes else {
                        val fresh = if (!filters.includeHidden) MediaCatalog.query(app, category) else null
                        val all = fresh ?: app.searchEngine.searchLocalIncremental(
                            Environment.getExternalStorageDirectory(), SearchFilters(category = category,
                                includeHidden = filters.includeHidden)).last()
                        val tombstones = removedMediaPaths.toSet()
                        val retained = if (tombstones.isEmpty()) all else withContext(Dispatchers.IO) {
                            all.filter { it.uri !in tombstones || File(it.uri).exists() }
                        }
                        mediaSnapshots[key] = MediaSnapshot(generation, retained)
                        retained
                    }
                    val filtered = withContext(Dispatchers.Default) {
                        val q = filters.query.trim()
                        nodes.filter { (q.isEmpty() || it.name.contains(q, ignoreCase = true)) &&
                            (filters.extension.isNullOrBlank() || it.extension.equals(filters.extension?.trimStart('.'), true)) &&
                            (filters.minSizeBytes == null || it.sizeBytes >= filters.minSizeBytes) &&
                            (filters.maxAgeDays == null || it.modifiedAtMs >= System.currentTimeMillis() - filters.maxAgeDays * 86_400_000L) }
                    }
                    if (isActive) _uiState.update { it.copy(searchResults = filtered, isSearching = false) }
                } else {
                    app.searchEngine.searchLocalIncremental(Environment.getExternalStorageDirectory(), filters)
                        .collect { batch -> _uiState.update { it.copy(searchResults = batch) } }
                    _uiState.update { it.copy(isSearching = false) }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (com.example.BuildConfig.DEBUG) Log.w("rusk.catalog", "Search failed", e)
                _uiState.update { it.copy(isSearching = false) }
                showMessage("Unable to read files. Check storage permissions or refresh.")
            }
        }
    }

    fun updateSearchSort(sort: SearchSort) {
        _uiState.update { it.copy(searchFilters = it.searchFilters.copy(sort = sort)) }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = false) }
    }

    fun runStorageAnalysis() = startStorageAnalysis(false)
    fun scanStorageDuplicates() = startStorageAnalysis(true)
    private fun startStorageAnalysis(scanDuplicates: Boolean) {
        analyzerJob?.cancel()
        _uiState.update { it.copy(isAnalyzing = true) }
        analyzerJob = viewModelScope.launch {
            try {
                val report = StorageAnalyzer.analyze(Environment.getExternalStorageDirectory(), scanDuplicates = scanDuplicates)
                if (isActive) _uiState.update { it.copy(analysisReport = report, isAnalyzing = false) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _uiState.update { it.copy(isAnalyzing = false) }; showMessage("Analysis failed: ${e.message}") }
        }
    }

    fun openAnalyzedFile(file: File) {
        viewModelScope.launch {
            when (val result = app.localProvider.stat(file.absolutePath)) {
                is StorageResult.Success -> if (!result.data.isDirectory) openNode(result.data)
                is StorageResult.Failure -> showMessage(result.error.message)
            }
        }
    }

    fun deleteAnalyzedFile(file: File, permanent: Boolean) {
        if (_uiState.value.deleting) return
        _uiState.update { it.copy(deleting = true) }
        analyzerJob?.cancel()
        _uiState.update { it.copy(isAnalyzing = false) }
        viewModelScope.launch {
            try {
                val node = app.localProvider.stat(file.absolutePath).getOrNull()
                if (node == null || node.isDirectory) { showMessage("File is unavailable"); return@launch }
                val result = if (permanent) app.localProvider.delete(node.uri, false)
                    else app.trashManager.moveToTrash(node)
                when (result) {
                    is StorageResult.Success -> {
                        if (withContext(Dispatchers.IO) { file.exists() }) {
                            showMessage("Original still exists; deletion not confirmed"); return@launch
                        }
                        analyzerJob?.cancel()
                        mediaGeneration++
                        removedMediaPaths.add(node.uri)
                        mediaSnapshots.replaceAll { _, value -> value.copy(nodes = value.nodes.filterNot { it.uri == node.uri }) }
                        val capacity = withContext(Dispatchers.IO) { LocalStorageProvider.queryCapacity(Environment.getExternalStorageDirectory().absolutePath) }
                        val category = FileCategory.entries.firstOrNull { SearchEngine.matchesCategory(node.name, node.mimeType, it) }
                        _uiState.update { state -> state.copy(analysisReport = state.analysisReport?.let { report ->
                            report.copy(capacity = capacity ?: report.capacity,
                                categoryBreakdown = report.categoryBreakdown.map { usage ->
                                    if (usage.category == category) usage.copy(bytes = (usage.bytes - node.sizeBytes).coerceAtLeast(0L), fileCount = (usage.fileCount - 1).coerceAtLeast(0)) else usage
                                }, scannedFiles = (report.scannedFiles - 1).coerceAtLeast(0), largestFiles = report.largestFiles.filterNot { it.absolutePath == node.uri },
                                duplicateGroups = report.duplicateGroups.map { group -> group.copy(files = group.files.filterNot { it.absolutePath == node.uri }) }.filter { it.files.size > 1 })
                        }) }
                        runCatching { MediaScannerConnection.scanFile(app, arrayOf(node.uri), null, null) }
                        showMessage(if (permanent) "File permanently deleted" else "Moved to Trash. Space is retained until Trash is emptied.")
                        refreshVolumesAndPermissions()
                        // Keep the confirmed incremental result. Refresh explicitly to rescan the entire disk.
                    }
                    is StorageResult.Failure -> showMessage(result.error.message)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showMessage("Delete failed: ${e.message}") }
            finally { _uiState.update { it.copy(deleting = false) } }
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

    fun newConnectionId(): String = UUID.randomUUID().toString()

    private suspend fun resolveProvider(providerId: String): StorageProvider? {
        providers[providerId]?.let { return it }
        if (providerId == "local") return app.localProvider
        if (providerId == "picked-upload-documents") return com.example.storage.PickedUploadProvider(app).also { providers[providerId] = it }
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
