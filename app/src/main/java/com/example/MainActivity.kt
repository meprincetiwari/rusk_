package com.example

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
import com.example.ui.screens.DiagnosticsScreen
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (viewModel.settings.value.biometricLockEnabled && BiometricLockHelper.isAvailable(this)) {
            viewModel.setLocked(true)
            promptUnlock()
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            RuskTheme(themeMode = settings.themeMode) {
                RuskApp(
                    viewModel = viewModel,
                    onRequestAllFilesAccess = ::openAllFilesAccessSettings,
                    onPromptBiometricUnlock = ::promptUnlock
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshVolumesAndPermissions()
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
        if (!BiometricLockHelper.isAvailable(this)) {
            viewModel.setLocked(false)
            return
        }
        BiometricLockHelper.promptUnlock(
            activity = this,
            onSuccess = { viewModel.setLocked(false) },
            onError = { viewModel.showMessage("Authentication cancelled") }
        )
    }
}

@Composable
private fun RuskApp(
    viewModel: MainViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onPromptBiometricUnlock: () -> Unit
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

    LaunchedEffect(ui.message) {
        val msg = ui.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    BackHandler(enabled = ui.subScreen != SubScreen.NONE || ui.primaryPane.selectedUris.isNotEmpty()) {
        viewModel.navigateBack()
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
                Text("RUSK is locked", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onPromptBiometricUnlock) { Text("Unlock") }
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
        val isWide = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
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
                if (isWide) {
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
                        SubScreen.BROWSER -> FileBrowserScreen(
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
                            onRename = viewModel::renameNode,
                            onBatchRename = viewModel::batchRename,
                            onDuplicate = viewModel::duplicateNode,
                            onCopy = { viewModel.stageClipboard(it, isCut = false) },
                            onCut = { viewModel.stageClipboard(it, isCut = true) },
                            onPaste = viewModel::pasteClipboard,
                            onDelete = viewModel::deleteNodes,
                            onBookmark = viewModel::toggleBookmark,
                            onProperties = viewModel::inspectProperties,
                            onShare = viewModel::shareNode,
                            onOpenWith = viewModel::openWithExternalApp,
                            onCompressZip = viewModel::compressSelectionToZip
                        )
                        SubScreen.TRASH -> TrashScreen(
                            entries = trashEntries,
                            onBack = { viewModel.navigateBack() },
                            onRestore = viewModel::restoreTrashEntry,
                            onDeletePermanently = viewModel::deleteTrashPermanently,
                            onEmptyTrash = viewModel::emptyTrash
                        )
                        SubScreen.ANALYZER -> StorageAnalyzerScreen(
                            report = ui.analysisReport,
                            isAnalyzing = ui.isAnalyzing,
                            onBack = { viewModel.navigateBack() },
                            onRefresh = viewModel::runStorageAnalysis,
                            onDeleteFile = viewModel::deleteAnalyzedFile
                        )
                        SubScreen.SEARCH -> SearchScreen(
                            filters = ui.searchFilters,
                            results = ui.searchResults,
                            isSearching = ui.isSearching,
                            onBack = { viewModel.navigateBack() },
                            onSearch = viewModel::runSearch,
                            onCancel = viewModel::cancelSearch,
                            onOpenNode = { viewModel.openNode(it, 0) }
                        )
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
                            if (node != null && file != null) {
                                FilePreviewScreen(
                                    node = node,
                                    localFile = file,
                                    onBack = { viewModel.navigateBack() },
                                    onShare = { viewModel.shareNode(node) },
                                    onOpenWith = { viewModel.openWithExternalApp(node) }
                                )
                            }
                        }
                        SubScreen.DIAGNOSTICS -> DiagnosticsScreen(
                            logs = ui.diagnosticLogs,
                            onBack = { viewModel.navigateBack() },
                            onClear = viewModel::clearDiagnosticLogs
                        )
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
                                onStartDiscovery = viewModel::startNetworkDiscovery,
                                onStopDiscovery = viewModel::stopNetworkDiscovery,
                                onConnect = viewModel::connectSavedServer,
                                onSave = viewModel::saveNetworkConnection,
                                onTest = viewModel::testNetworkConnection,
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
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onClearCache = viewModel::clearCache,
                                onClearCredentials = viewModel::clearAllCredentials,
                                onExportSettingsJson = viewModel::exportSettingsJson,
                                onImportSettingsJson = viewModel::importSettingsJson,
                                onOpenDiagnostics = { viewModel.openSubScreen(SubScreen.DIAGNOSTICS) },
                                onOpenLicenses = { viewModel.openSubScreen(SubScreen.LICENSES) }
                            )
                        }
                    }
                }
            }
        }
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
