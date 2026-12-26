package com.example

import com.example.ui.components.ConflictPolicyDialog
import androidx.compose.material3.Snackbar
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.foundation.layout.size
import com.example.ui.components.RuskMediaDecoder

import com.example.core.PathUtils

import androidx.compose.ui.layout.ContentScale

import androidx.compose.ui.graphics.asImageBitmap

import androidx.compose.ui.graphics.Color

import androidx.compose.foundation.Image

import com.example.ui.components.LocalRemoteImageThumbnail
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxWidth
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.key
import android.view.WindowManager
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.security.BiometricLockHelper
import com.example.ui.components.HostKeyVerificationDialog
import com.example.ui.components.PropertiesDialog
import com.example.ui.components.RuskHairline
import com.example.ui.screens.ArchiveBrowserScreen
import com.example.ui.screens.FileBrowserScreen
import com.example.ui.screens.FilePreviewScreen
import com.example.ui.screens.FilesHubScreen
import com.example.ui.screens.LicensesScreen
import com.example.ui.screens.NetworkScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageAnalyzerScreen
import com.example.ui.screens.TransfersScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.theme.RuskTheme

class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var unlockPromptActive = false
    private var lockSettingLoaded = false
    private var lockOnReturn = false
    private var lockEnabled = false


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Do not display files until the saved DataStore value has actually been read.
        viewModel.setLocked(true)
        lifecycleScope.launch {
            try {
                lockEnabled = viewModel.readSavedSettings().biometricLockEnabled
                lockSettingLoaded = true
                viewModel.setSecurityReady()
                applySecureWindow()
                if (lockEnabled) promptUnlock() else viewModel.setLocked(false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                viewModel.showMessage("Could not read security settings. Restart rusk_.")
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            RuskTheme(themeMode = settings.themeMode, accentStyle = settings.accentStyle) {
                RuskApp(
                    viewModel = viewModel,
                    onRequestAllFilesAccess = ::openAllFilesAccessSettings,
                    onPromptBiometricUnlock = ::promptUnlock,
                    onExit = { moveTaskToBack(true) },
                    onChangeBiometric = ::changeBiometric
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshVolumesAndPermissions()
        if (lockOnReturn && lockEnabled && !unlockPromptActive) {
            lockOnReturn = false
            promptUnlock()
        }
    }

    override fun onStop() {
        if (lockEnabled && !unlockPromptActive) {
            lockOnReturn = true
            viewModel.setLocked(true)
        }
        super.onStop()
    }

    private fun applySecureWindow() {
        if (lockEnabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun changeBiometric(enabled: Boolean) {
        if (!lockSettingLoaded || unlockPromptActive) return
        if (!BiometricLockHelper.isAvailable(this)) {
            viewModel.showMessage("Set a supported screen lock in Android Settings first.")
            return
        }
        unlockPromptActive = true
        BiometricLockHelper.promptUnlock(this, title = if (enabled) "Enable rusk_ lock" else "Disable rusk_ lock",
            onSuccess = {
                lifecycleScope.launch {
                    try {
                        viewModel.persistBiometricLock(enabled)
                        lockEnabled = enabled
                        lockOnReturn = false
                        applySecureWindow()
                        viewModel.setLocked(false)
                        viewModel.showMessage(if (enabled) "App lock enabled" else "App lock disabled")
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { viewModel.showMessage("Could not save app lock setting") }
                    finally { unlockPromptActive = false }
                }
            }, onError = { unlockPromptActive = false; viewModel.showMessage(it) })
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun promptUnlock() {
        if (!lockSettingLoaded || unlockPromptActive) return
        if (!BiometricLockHelper.isAvailable(this)) {
            // A configured lock must not silently become unlocked if authentication is unavailable.
            viewModel.showMessage("Device authentication unavailable. Restore your Android screen lock.")
            return
        }
        unlockPromptActive = true
        BiometricLockHelper.promptUnlock(activity = this, onSuccess = {
            unlockPromptActive = false; lockOnReturn = false; viewModel.clearMessage(); viewModel.setLocked(false)
        }, onError = { unlockPromptActive = false; viewModel.showMessage(it) })
    }
}

@Composable
private fun RuskApp(
    viewModel: MainViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onPromptBiometricUnlock: () -> Unit,
    onExit: () -> Unit,
    onChangeBiometric: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val volumes by viewModel.volumes.collectAsStateWithLifecycle()
    val hasAllFilesAccess by viewModel.hasAllFilesAccess.collectAsStateWithLifecycle()
    val savedConnections by viewModel.savedConnections.collectAsStateWithLifecycle()
    val hostKeys by viewModel.hostKeys.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val trashEntries by viewModel.trashEntries.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val safGrants by viewModel.safGrants.collectAsStateWithLifecycle()
    val discoveredServices by viewModel.discoveredServices.collectAsStateWithLifecycle()
    val isScanningNetwork by viewModel.isScanningNetwork.collectAsStateWithLifecycle()
    val discoveryError by viewModel.discoveryError.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val lanPermission = "android.permission.ACCESS_LOCAL_NETWORK"
    var pendingLanAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingLanAction
        pendingLanAction = null
        if (granted) action?.invoke()
        else viewModel.showMessage("Allow Nearby devices / local network in App permissions, then retry.")
    }
    fun withLocalNetwork(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(lanPermission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingLanAction = action
            lanLauncher.launch(lanPermission)
        } else action()
    }
    val galleryGrid = remember(ui.searchSession) { LazyGridState() }
    val galleryList = remember(ui.searchSession) { LazyListState() }
    val browserState = key(ui.browserSession) { rememberSaveableStateHolder() }
    val searchState = key(ui.searchSession) { rememberSaveableStateHolder() }


    var uploadProvider by rememberSaveable { mutableStateOf<String?>(null) }
    var uploadFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val provider = uploadProvider
        val folder = uploadFolder
        uploadProvider = null
        uploadFolder = null
        if (provider != null && folder != null && uris.isNotEmpty()) {
            viewModel.queuePickedUploads(uris, provider, folder)
        }
    }
    val safPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = DocumentFile.fromTreeUri(context, uri)?.name ?: "Authorized Folder"
            viewModel.registerSafGrant(uri, label)
        }
    }

    LaunchedEffect(ui.message, ui.messageOpensTransfers, ui.unlocked) {
        if (!ui.unlocked) return@LaunchedEffect
        val msg = ui.message ?: return@LaunchedEffect
        val opensTransfers = ui.messageOpensTransfers
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = if (opensTransfers) "View transfers" else null,
            duration = if (opensTransfers) SnackbarDuration.Long else SnackbarDuration.Short
        )
        viewModel.clearMessage()
        if (opensTransfers && result == SnackbarResult.ActionPerformed) {
            viewModel.openTransfersShortcut()
        }
    }

    var lastExitBack by remember { mutableStateOf(-1L) }
    LaunchedEffect(ui.subScreen, ui.activeTab, ui.unlocked) { lastExitBack = -1L }
    BackHandler(enabled = ui.unlocked) {
        if (viewModel.navigateBack()) {
            lastExitBack = -1L
        } else if (ui.activeTab != MainTab.FILES) {
            lastExitBack = -1L
            viewModel.selectTab(MainTab.FILES)
        } else {
            val now = android.os.SystemClock.elapsedRealtime()
            if (lastExitBack >= 0L && now - lastExitBack <= 2000L) {
                lastExitBack = -1L
                onExit()
            } else {
                lastExitBack = now
                android.widget.Toast.makeText(context, "Press back again to exit", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (!ui.unlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Text(if (ui.securityReady) "rusk_ is locked" else "Starting rusk_", style = MaterialTheme.typography.titleLarge)
                ui.message?.let { Text(it, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(16.dp))
                if (ui.securityReady) Button(onClick = onPromptBiometricUnlock) { Text("Unlock") }
            }
        }
        return
    }

    val navItems = remember {
        listOf(
            Triple(MainTab.FILES, "Files", Icons.Outlined.Folder to Icons.Filled.Folder),
            Triple(MainTab.NETWORK, "Network", Icons.Outlined.Lan to Icons.Filled.Lan),
            Triple(MainTab.TRANSFERS, "Transfers", Icons.Outlined.SwapVert to Icons.Filled.SwapVert),
            Triple(MainTab.SETTINGS, "Settings", Icons.Outlined.Settings to Icons.Filled.Settings)
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp && maxHeight >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        actionColor = MaterialTheme.colorScheme.primary
                    )
                }
            },
            bottomBar = {
                if (!isWide && ui.subScreen == SubScreen.NONE) {
                    Column {
                        RuskHairline()
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            navItems.forEach { (tab, label, icons) ->
                                val selected = ui.activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) icons.second else icons.first,
                                            contentDescription = label
                                        )
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide && ui.subScreen == SubScreen.NONE) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        navItems.forEach { (tab, label, icons) ->
                            val selected = ui.activeTab == tab && ui.subScreen == SubScreen.NONE
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.second else icons.first,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.outline)
                            .padding(end = 1.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (ui.subScreen) {
                        SubScreen.BROWSER -> browserState.SaveableStateProvider(ui.browserSession.toString()) {
                            val thumbnailLoader: suspend (com.example.core.StorageNode) -> android.graphics.Bitmap? = remember(viewModel) { viewModel::loadRemoteImageThumbnail }
                            CompositionLocalProvider(LocalRemoteImageThumbnail provides thumbnailLoader) { FileBrowserScreen(
                            primaryPane = ui.primaryPane,
                            secondaryPane = ui.secondaryPane,
                            dualPaneEnabled = ui.dualPaneEnabled,
                            showDualPaneToggle = isWide,
                            activePaneIndex = ui.activePaneIndex,
                            clipboard = ui.clipboard,
                            compactDensity = settings.compactDensity,
                            onBack = { viewModel.navigateBack() },
                            onSelectActivePane = viewModel::setActivePane,
                            onToggleDualPane = viewModel::toggleDualPane,
                            onOpenNode = viewModel::openNode,
                            onNavigateUri = viewModel::loadDirectory,
                            onRefresh = viewModel::refreshCurrentDirectory,
                            onOpenSearch = { viewModel.openSubScreen(SubScreen.SEARCH) },
                            onSortChange = viewModel::updateSort,
                            onCycleViewMode = viewModel::cycleViewMode,
                            onToggleHidden = viewModel::toggleShowHidden,
                            onToggleSelect = viewModel::toggleSelection,
                            onSelectAll = viewModel::selectAll,
                            onInvertSelection = viewModel::invertSelection,
                            onClearSelection = viewModel::clearSelection,
                            onCreateFolder = viewModel::createDirectory,
                            onCreateFile = viewModel::createFile,
                            onUploadFiles = { index ->
                                val pane = if (index == 1) ui.secondaryPane else ui.primaryPane
                                withLocalNetwork {
                                    uploadProvider = pane.providerId
                                    uploadFolder = pane.currentUri
                                    uploadPicker.launch(arrayOf("*/*"))
                                }
                            },
                            onRename = viewModel::renameNode,
                            onBatchRename = viewModel::batchRename,
                            onDuplicate = viewModel::duplicateNode,
                            onCopy = { viewModel.stageClipboard(it, isCut = false) },
                            onCut = { viewModel.stageClipboard(it, isCut = true) },
                            onPaste = viewModel::requestPaste,
                            onDelete = viewModel::deleteNodes,
                            onBookmark = viewModel::toggleBookmark,
                            onProperties = viewModel::inspectProperties,
                            onShare = viewModel::shareNode,
                            onOpenWith = viewModel::openWithExternalApp,
                            onCompressZip = viewModel::compressSelectionToZip
                        ) } }
                        SubScreen.TRASH -> TrashScreen(
                            entries = trashEntries,
                            busy = ui.deleting,
                            onBack = { viewModel.navigateBack() },
                            onRestore = viewModel::restoreTrashEntry,
                            onDeletePermanently = viewModel::deleteTrashPermanently,
                            onEmptyTrash = viewModel::emptyTrash
                        )
                        SubScreen.ANALYZER -> StorageAnalyzerScreen(
                            report = ui.analysisReport,
                            isAnalyzing = ui.isAnalyzing,
                            deleting = ui.deleting,
                            onBack = { viewModel.navigateBack() },
                            onRefresh = viewModel::runStorageAnalysis,
                            onScanDuplicates = viewModel::scanStorageDuplicates,
                            onDeleteFile = viewModel::deleteAnalyzedFile,
                            onOpenFile = viewModel::openAnalyzedFile
                        )
                        SubScreen.SEARCH -> searchState.SaveableStateProvider(ui.searchSession.toString()) { SearchScreen(
                            filters = ui.searchFilters,
                            results = ui.searchResults,
                            isSearching = ui.isSearching,
                            deleting = ui.deleting,
                            gridState = galleryGrid,
                            listState = galleryList,
                            onBack = { viewModel.navigateBack() },
                            onSearch = viewModel::runSearch,
                            onSortChange = viewModel::updateSearchSort,
                            onCancel = viewModel::cancelSearch,
                            onRefresh = viewModel::refreshSearch,
                            onOpenNode = viewModel::openSearchNode,
                            onCopy = { viewModel.stageClipboard(it, false) },
                            onDelete = viewModel::deleteNodes,
                            onShare = viewModel::shareNode,
                            onProperties = viewModel::inspectProperties,
                            onOpenWith = viewModel::openWithExternalApp
                        ) }
                        SubScreen.ARCHIVE -> {
                            val node = ui.archiveNode
                            if (node != null) {
                                ArchiveBrowserScreen(
                                    node = node,
                                    entries = ui.archiveEntries,
                                    isLoading = ui.archiveLoading,
                                    onBack = { viewModel.navigateBack() },
                                    onExtractAll = { viewModel.extractArchiveHere() }
                                )
                            }
                        }
                        SubScreen.PREVIEW -> {
                            val node = ui.previewNode
                            val file = ui.previewLocalFile
                            if (ui.previewLoading && node != null) {
                                val media = PathUtils.isImage(node) || PathUtils.isVideo(node)
                                val cached = remember(node.providerId, node.uri, node.modifiedAtMs, node.sizeBytes) {
                                    RuskMediaDecoder.cachedRemoteImage(node)
                                }
                                val foreground = if (media) Color.White else MaterialTheme.colorScheme.onSurface
                                var showProgress by remember(node.uri) { mutableStateOf(false) }
                                LaunchedEffect(node.uri) {
                                    kotlinx.coroutines.delay(650L)
                                    showProgress = true
                                }
                                Box(Modifier.fillMaxSize().background(if (media) Color.Black else MaterialTheme.colorScheme.background)) {
                                    if (cached != null) {
                                        Image(cached.asImageBitmap(), node.name,
                                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                    }
                                    if (showProgress) androidx.compose.material3.CircularProgressIndicator(
                                        modifier = Modifier.align(Alignment.Center), color = foreground)
                                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                                        .background(if (media) Color.Black.copy(alpha = .65f) else MaterialTheme.colorScheme.background)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        androidx.compose.material3.TextButton(onClick = { viewModel.navigateBack() }) { Text("Back", color = foreground) }
                                        Text(node.name, modifier = Modifier.weight(1f), color = foreground, maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                }
                            } else if (node != null && file != null) {
                                FilePreviewScreen(
                                    node = node,
                                    localFile = file,
                                    gallery = ui.previewGallery,
                                    deleting = ui.deleting,
                                    onBack = { viewModel.navigateBack() },
                                    onShare = viewModel::shareNode,
                                    onCopy = { viewModel.stageClipboard(listOf(it), false) },
                                    onOpenWith = viewModel::openWithExternalApp,
                                    onDelete = { item, permanent -> viewModel.deleteNodes(listOf(item), permanent) }
                                )
                            }
                        }
                        SubScreen.LICENSES -> LicensesScreen(onBack = { viewModel.navigateBack() })
                        SubScreen.NONE -> when (ui.activeTab) {
                            MainTab.FILES -> FilesHubScreen(
                                volumes = volumes,
                                hasAllFilesAccess = hasAllFilesAccess,
                                savedConnections = savedConnections,
                                bookmarks = bookmarks,
                                recents = recents,
                                safGrants = safGrants,
                                trashCount = trashEntries.size,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onPickSafFolder = { safPicker.launch(null) },
                                onOpenVolume = viewModel::openLocalVolume,
                                onOpenLocalPath = viewModel::openLocalPath,
                                onOpenCategory = viewModel::openCategory,
                                onOpenNetworkConnection = viewModel::connectSavedServer,
                                onOpenBookmark = viewModel::openBookmark,
                                onOpenSafGrant = viewModel::openSafGrant,
                                onOpenSearch = { viewModel.openSubScreen(SubScreen.SEARCH) },
                                onOpenTrash = { viewModel.openSubScreen(SubScreen.TRASH) },
                                onOpenAnalyzer = { viewModel.openSubScreen(SubScreen.ANALYZER) },
                                onNavigateNetworkTab = { viewModel.selectTab(MainTab.NETWORK) }
                            )
                            MainTab.NETWORK -> NetworkScreen(
                                connections = savedConnections,
                                hostKeys = hostKeys,
                                discoveredServices = discoveredServices,
                                isScanning = isScanningNetwork,
                                discoveryError = discoveryError,
                                isTesting = ui.isTestingConnection,
                                testResult = ui.testConnectionResult,
                                testError = ui.testConnectionError,
                                onStartDiscovery = { withLocalNetwork { viewModel.startNetworkDiscovery() } },
                                onStopDiscovery = viewModel::stopNetworkDiscovery,
                                onConnect = { server -> withLocalNetwork { viewModel.connectSavedServer(server) } },
                                onSave = viewModel::saveNetworkConnection,
                                onTest = { server, password, key, pass -> withLocalNetwork { viewModel.testNetworkConnection(server, password, key, pass) } },
                                onClearTestResult = viewModel::clearTestResult,
                                onRemove = viewModel::removeNetworkConnection,
                                onForgetHostKey = viewModel::forgetHostKey,
                                newIdProvider = viewModel::newConnectionId
                            )
                            MainTab.TRANSFERS -> TransfersScreen(
                                transfers = transfers,
                                onPause = viewModel.transferEngine::pause,
                                onRetry = { id -> viewModel.transferEngine.retry(id, settings.wifiOnlyTransfers) },
                                onCancel = viewModel.transferEngine::cancel,
                                onClearFinished = viewModel.transferEngine::clearFinished
                            )
                            MainTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                hasAllFilesAccess = hasAllFilesAccess,
                                cacheSizeBytes = ui.cacheSizeBytes,
                                onUpdateSettings = viewModel::updateSettings,
                                onChangeBiometric = onChangeBiometric,
                                onAuthorizeFolder = { safPicker.launch(null) },
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onClearCache = viewModel::clearCache,
                                onOpenLicenses = { viewModel.openSubScreen(SubScreen.LICENSES) }
                            )
                        }
                    }
                }
            }
        }
    }

    ui.pendingPaste?.let { request ->
        ConflictPolicyDialog(
            count = request.conflictIndices.size,
            allowReplace = request.allowReplace,
            onSelect = viewModel::confirmPaste,
            onDismiss = viewModel::dismissPasteConflict
        )
    }

    ui.propertiesDialog?.let { props ->
        PropertiesDialog(
            props = props,
            onComputeSha256 = viewModel::computePropertiesSha256,
            onDismiss = viewModel::dismissProperties
        )
    }

    ui.pendingHostKeyPrompt?.let { prompt ->
        HostKeyVerificationDialog(
            error = prompt.error,
            onTrust = viewModel::trustPendingHostKey,
            onCancel = viewModel::dismissHostKeyPrompt
        )
    }
}
