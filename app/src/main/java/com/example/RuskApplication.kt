package com.example

import android.app.Application
import com.example.database.RuskDatabase
import com.example.database.SettingsStore
import com.example.network.NetworkDiscovery
import com.example.network.NetworkProviderFactory
import com.example.platform.StorageVolumeMonitor
import com.example.security.CredentialVault
import com.example.security.DiagnosticLogger
import com.example.storage.LocalStorageProvider
import com.example.storage.TrashManager
import com.example.tools.SearchEngine
import com.example.transfer.TransferEngine
import com.example.transfer.TransferForegroundService

class RuskApplication : Application() {
    lateinit var database: RuskDatabase
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var credentialVault: CredentialVault
        private set
    lateinit var localProvider: LocalStorageProvider
        private set
    lateinit var trashManager: TrashManager
        private set
    lateinit var networkFactory: NetworkProviderFactory
        private set
    lateinit var networkDiscovery: NetworkDiscovery
        private set
    lateinit var transferEngine: TransferEngine
        private set
    lateinit var searchEngine: SearchEngine
        private set
    lateinit var volumeMonitor: StorageVolumeMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        TransferForegroundService.ensureChannel(this)
        database = RuskDatabase.getInstance(this)
        settingsStore = SettingsStore(this)
        credentialVault = CredentialVault(this)
        localProvider = LocalStorageProvider()
        trashManager = TrashManager(this, database.dao())
        networkFactory = NetworkProviderFactory(database.dao(), credentialVault)
        networkDiscovery = NetworkDiscovery(this)
        searchEngine = SearchEngine(database.dao())
        volumeMonitor = StorageVolumeMonitor(this)
    }
}
