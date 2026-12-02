package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

data class LanStatus(
    val localIp: String = "0.0.0.0",
    val listeningPort: Int = 42880,
    val isServerRunning: Boolean = false,
    val isDiscovering: Boolean = false
)

/**
 * Local Area Network P2P transport engine:
 * - Embedded TCP ServerSocket receiving newline-delimited JSON WireEnvelopes
 * - Direct TCP client sender for low-latency P2P delivery
 * - UDP Broadcast Beacon + Android NSD (mDNS _cipherlink._tcp.) peer auto-discovery
 */
class LanTransportEngine(private val context: Context) {

    companion object {
        private const val BEACON_UDP_PORT = 42881
        private const val NSD_SERVICE_TYPE = "_cipherlink._tcp."
        private const val MAX_FRAME_BYTES = 8 * 1024 * 1024 // 8 MB safety bound
        private const val PEER_TTL_MS = 30_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _incomingPackets = MutableSharedFlow<IncomingWirePacket>(extraBufferCapacity = 64)
    val incomingPackets: SharedFlow<IncomingWirePacket> = _incomingPackets.asSharedFlow()

    private val _lanStatus = MutableStateFlow(LanStatus())
    val lanStatus: StateFlow<LanStatus> = _lanStatus.asStateFlow()

    private val peerMap = ConcurrentHashMap<String, DiscoveredLanPeer>()
    private val _discoveredPeers = MutableStateFlow<List<DiscoveredLanPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredLanPeer>> = _discoveredPeers.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var serverJob: Job? = null
    private var beaconSendJob: Job? = null
    private var beaconListenJob: Job? = null

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var currentBeacon: LanBeaconPacket? = null

    fun start(
        deviceId: String,
        displayName: String,
        publicKeyB64: String,
        shortFingerprint: String,
        preferredPort: Int
    ) {
        stop()
        val ip = detectLocalIpv4()
        scope.launch {
            val boundPort = startTcpServer(preferredPort)
            currentBeacon = LanBeaconPacket(
                deviceId = deviceId,
                displayName = displayName,
                platform = "Android",
                tcpPort = boundPort,
                publicKeyB64 = publicKeyB64,
                shortFingerprint = shortFingerprint
            )
            _lanStatus.value = LanStatus(
                localIp = ip,
                listeningPort = boundPort,
                isServerRunning = boundPort > 0,
                isDiscovering = true
            )
            acquireMulticastLock()
            startUdpBeaconListener(deviceId)
            startUdpBeaconBroadcaster()
            startNsd(deviceId, boundPort)
        }
    }

    fun updateLocalProfile(
        deviceId: String,
        displayName: String,
        publicKeyB64: String,
        shortFingerprint: String
    ) {
        val port = _lanStatus.value.listeningPort
        currentBeacon = LanBeaconPacket(
            deviceId = deviceId,
            displayName = displayName,
            platform = "Android",
            tcpPort = port,
            publicKeyB64 = publicKeyB64,
            shortFingerprint = shortFingerprint
        )
        _lanStatus.value = _lanStatus.value.copy(localIp = detectLocalIpv4())
    }

    fun triggerImmediateDiscoveryProbe() {
        scope.launch {
            _lanStatus.value = _lanStatus.value.copy(localIp = detectLocalIpv4())
            broadcastBeaconOnce()
            pruneStalePeers()
        }
    }

    suspend fun sendEnvelope(host: String, port: Int, envelopeJson: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(host.isNotBlank() && port in 1..65535) { "无效的局域网目标地址" }
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host.trim(), port), 3500)
                    socket.soTimeout = 5000
                    val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                    writer.write(envelopeJson)
                    writer.write("\n")
                    writer.flush()
                }
            }
        }

    fun stop() {
        serverJob?.cancel()
        beaconSendJob?.cancel()
        beaconListenJob?.cancel()
        runCatching { serverSocket?.close() }
        runCatching { udpSocket?.close() }
        serverSocket = null
        udpSocket = null
        stopNsd()
        releaseMulticastLock()
        _lanStatus.value = _lanStatus.value.copy(isServerRunning = false, isDiscovering = false)
    }

    private fun startTcpServer(preferredPort: Int): Int {
        val ss = runCatching { ServerSocket(preferredPort) }
            .getOrElse { runCatching { ServerSocket(0) }.getOrNull() }
            ?: return preferredPort
        serverSocket = ss
        val boundPort = ss.localPort
        serverJob = scope.launch {
            while (isActive && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    launch { handleIncomingClient(client) }
                } catch (_: Exception) {
                    if (!isActive || ss.isClosed) break
                }
            }
        }
        return boundPort
    }

    private suspend fun handleIncomingClient(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 8000
            val remoteHost = socket.inetAddress?.hostAddress ?: "127.0.0.1"
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            while (true) {
                val line = reader.readLine() ?: break
                if (line.length > MAX_FRAME_BYTES) break
                val env = WireJsonCodec.decodeEnvelope(line)
                if (env != null) {
                    _incomingPackets.emit(
                        IncomingWirePacket(
                            remoteHost = remoteHost,
                            envelope = env,
                            viaVps = false
                        )
                    )
                }
            }
        }
    }

    private fun startUdpBeaconListener(localDeviceId: String) {
        beaconListenJob = scope.launch {
            val socket = runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(BEACON_UDP_PORT))
                    soTimeout = 4000
                }
            }.getOrNull() ?: return@launch
            udpSocket = socket
            val buffer = ByteArray(8192)
            while (isActive && !socket.isClosed) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val payload = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val beacon = WireJsonCodec.decodeBeacon(payload)
                    val remoteIp = packet.address?.hostAddress
                    if (beacon != null &&
                        beacon.magic == "CIPHERLINK_V1" &&
                        beacon.deviceId != localDeviceId &&
                        !remoteIp.isNullOrBlank()
                    ) {
                        peerMap[beacon.deviceId] = DiscoveredLanPeer(
                            deviceId = beacon.deviceId,
                            displayName = beacon.displayName,
                            platform = beacon.platform,
                            host = remoteIp,
                            port = beacon.tcpPort,
                            publicKeyB64 = beacon.publicKeyB64,
                            shortFingerprint = beacon.shortFingerprint,
                            discoveredAt = System.currentTimeMillis()
                        )
                        publishDiscoveredPeers()
                    }
                } catch (_: Exception) {
                    pruneStalePeers()
                }
            }
        }
    }

    private fun startUdpBeaconBroadcaster() {
        beaconSendJob = scope.launch {
            while (isActive) {
                broadcastBeaconOnce()
                pruneStalePeers()
                delay(4500L)
            }
        }
    }

    private fun broadcastBeaconOnce() {
        val beacon = currentBeacon ?: return
        val bytes = WireJsonCodec.encodeBeacon(beacon).toByteArray(Charsets.UTF_8)
        runCatching {
            DatagramSocket().use { ds ->
                ds.broadcast = true
                val targets = mutableSetOf("255.255.255.255")
                NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { nif ->
                    if (nif.isUp && !nif.isLoopback) {
                        nif.interfaceAddresses.forEach { ia ->
                            ia.broadcast?.hostAddress?.let { targets.add(it) }
                        }
                    }
                }
                targets.forEach { addr ->
                    runCatching {
                        val dp = DatagramPacket(bytes, bytes.size, InetAddress.getByName(addr), BEACON_UDP_PORT)
                        ds.send(dp)
                    }
                }
            }
        }
    }

    private fun startNsd(deviceId: String, port: Int) {
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "CipherLink-$deviceId"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
            }
            val regListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            }
            registrationListener = regListener
            mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, regListener)

            val discListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (service.serviceName == "CipherLink-$deviceId") return
                    // Broadcast immediate UDP beacon to exchange full public key metadata
                    scope.launch { broadcastBeaconOnce() }
                }
                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            discoveryListener = discListener
            mgr.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener)
        }
    }

    private fun stopNsd() {
        runCatching { registrationListener?.let { nsdManager?.unregisterService(it) } }
        runCatching { discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) } }
        registrationListener = null
        discoveryListener = null
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wm?.createMulticastLock("CipherLinkLanDiscovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }

    private fun pruneStalePeers() {
        val now = System.currentTimeMillis()
        var changed = false
        val iter = peerMap.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (now - entry.value.discoveredAt > PEER_TTL_MS) {
                iter.remove()
                changed = true
            }
        }
        if (changed) {
            publishDiscoveredPeers()
        }
    }

    private fun publishDiscoveredPeers() {
        _discoveredPeers.value = peerMap.values.sortedByDescending { it.discoveredAt }
    }

    fun detectLocalIpv4(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            var candidate: String? = null
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) return host
                        candidate = host
                    }
                }
            }
            candidate ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
