package com.drivepad.app.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.drivepad.app.domain.model.DiscoveredHost
import com.drivepad.app.protocol.DrivePadProtocolConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

/**
 * Discovers Windows & macOS DrivePad Companion instances via both UDP broadcast beacons (47801)
 * and Android NsdManager Bonjour (_drivepad._tcp.).
 */
class DeviceDiscoveryManager(private val context: Context) {
    private val _hosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val hosts: StateFlow<List<DiscoveredHost>> = _hosts.asStateFlow()

    private val discoveredMap = LinkedHashMap<String, DiscoveredHost>()
    private var udpJob: Job? = null
    private var udpSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery(scope: CoroutineScope) {
        stopDiscovery()
        acquireMulticastLock()
        startUdpBeaconListener(scope)
        startNsdDiscovery()
    }

    fun stopDiscovery() {
        udpJob?.cancel()
        udpJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null

        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null

        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun acquireMulticastLock() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        multicastLock = wifi.createMulticastLock("DrivePadDiscovery").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun startUdpBeaconListener(scope: CoroutineScope) {
        udpJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 2000
                    bind(InetSocketAddress(DrivePadProtocolConstants.DEFAULT_DISCOVERY_PORT))
                }
                udpSocket = socket
                val buf = ByteArray(1024)
                val packet = DatagramPacket(buf, buf.size)

                while (isActive) {
                    runCatching {
                        socket.receive(packet)
                        val json = JSONObject(String(packet.data, 0, packet.length, Charsets.UTF_8))
                        if (json.optString("protocol") == "drivepad") {
                            val host = DiscoveredHost(
                                hostId = json.optString("hostId", packet.address.hostAddress ?: "host"),
                                hostName = json.optString("hostName", "DrivePad Companion"),
                                hostAddress = packet.address.hostAddress ?: return@runCatching,
                                tcpPort = json.optInt("tcpPort", DrivePadProtocolConstants.DEFAULT_TCP_PORT),
                                udpPort = json.optInt("udpPort", DrivePadProtocolConstants.DEFAULT_UDP_PORT),
                                requiresPin = json.optBoolean("requiresPin", true),
                                discoveredVia = "Wi-Fi Beacon"
                            )
                            upsertHost(host)
                        }
                    }
                }
            }
        }
    }

    private fun startNsdDiscovery() {
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = manager
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val ip = info.host?.hostAddress ?: return
                        val host = DiscoveredHost(
                            hostId = "nsd-$ip-${info.port}",
                            hostName = info.serviceName,
                            hostAddress = ip,
                            tcpPort = info.port,
                            udpPort = DrivePadProtocolConstants.DEFAULT_UDP_PORT,
                            requiresPin = true,
                            discoveredVia = "Bonjour"
                        )
                        upsertHost(host)
                    }
                })
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(
                DrivePadProtocolConstants.BONJOUR_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener
            )
        }
    }

    @Synchronized
    private fun upsertHost(host: DiscoveredHost) {
        discoveredMap[host.hostAddress] = host
        _hosts.value = discoveredMap.values.toList()
    }
}
