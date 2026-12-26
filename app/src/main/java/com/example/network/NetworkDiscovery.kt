package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.core.DiscoveredService
import com.example.core.NetworkProtocol
import com.example.security.DiagnosticLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-initiated local network discovery via Android NsdManager (mDNS / DNS-SD).
 * Never scans in the background automatically.
 */
class NetworkDiscovery(context: Context) {
    private val nsdManager = context.getSystemService(NsdManager::class.java)
    private val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()

    private val _services = MutableStateFlow<List<DiscoveredService>>(emptyList())
    val services: StateFlow<List<DiscoveredService>> = _services.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val targets = listOf(
        "_smb._tcp." to NetworkProtocol.SMB,
        "_sftp-ssh._tcp." to NetworkProtocol.SFTP,
        "_webdavs._tcp." to NetworkProtocol.WEBDAV_HTTPS,
        "_webdav._tcp." to NetworkProtocol.WEBDAV_HTTP,
        "_ftp._tcp." to NetworkProtocol.FTP
    )

    fun startDiscovery() {
        stopDiscovery()
        if (nsdManager == null) {
            _error.value = "Network service discovery is unavailable on this device."
            return
        }
        _services.value = emptyList()
        _error.value = null
        _isScanning.value = true

        for ((serviceType, protocol) in targets) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(type: String?, errorCode: Int) {
                    DiagnosticLogger.warn("NSD", "Start failed for $type code=$errorCode")
                    _error.value = "Local network scan unavailable (code $errorCode). Manual entry still works."
                }

                override fun onStopDiscoveryFailed(type: String?, errorCode: Int) {}
                override fun onDiscoveryStarted(type: String?) {}
                override fun onDiscoveryStopped(type: String?) {}
                override fun onServiceLost(info: NsdServiceInfo?) {}

                override fun onServiceFound(info: NsdServiceInfo?) {
                    val found = info ?: return
                    runCatching {
                        nsdManager.resolveService(found, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                            override fun onServiceResolved(resolved: NsdServiceInfo?) {
                                val host = resolved?.host?.hostAddress ?: return
                                val port = resolved.port.takeIf { it > 0 } ?: protocol.defaultPort
                                val item = DiscoveredService(
                                    name = resolved.serviceName ?: host,
                                    host = host,
                                    port = port,
                                    protocol = protocol,
                                    serviceType = serviceType
                                )
                                val current = _services.value
                                if (current.none { it.host == item.host && it.port == item.port && it.protocol == item.protocol }) {
                                    _services.value = current + item
                                }
                            }
                        })
                    }
                }
            }
            val started = runCatching {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }.isSuccess
            if (started) activeListeners.add(listener)
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        if (manager != null) {
            for (listener in activeListeners) {
                runCatching { manager.stopServiceDiscovery(listener) }
            }
        }
        activeListeners.clear()
        _isScanning.value = false
    }
}
