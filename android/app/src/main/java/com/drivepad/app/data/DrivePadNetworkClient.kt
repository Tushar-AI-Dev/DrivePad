package com.drivepad.app.data

import android.os.Build
import com.drivepad.app.domain.model.ConnectionStatus
import com.drivepad.app.domain.model.ControllerLayout
import com.drivepad.app.protocol.DrivePadInputState
import com.drivepad.app.protocol.DrivePadPacketCodec
import com.drivepad.app.protocol.DrivePadProtocolConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Dual-channel Wi-Fi transport:
 * 1) Reliable length-prefixed TCP channel for pairing, PIN verification, RTT ping/pong, and layout sync.
 * 2) Zero-allocation 60-120 Hz UDP input transmitter on Dispatchers.IO with immediate event wakeup & auto-reconnect.
 */
class DrivePadNetworkClient {
    private val _connectionStatus = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _latencyMs = MutableStateFlow<Double?>(null)
    val latencyMs: StateFlow<Double?> = _latencyMs.asStateFlow()

    private val _packetsSent = MutableStateFlow(0L)
    val packetsSent: StateFlow<Long> = _packetsSent.asStateFlow()

    @Volatile private var tcpSocket: Socket? = null
    @Volatile private var tcpOut: DataOutputStream? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var targetInetAddress: InetAddress? = null
    @Volatile private var targetUdpPort: Int = DrivePadProtocolConstants.DEFAULT_UDP_PORT
    @Volatile private var sessionId: Long = 0L
    @Volatile private var sequenceCounter: Long = 1L
    @Volatile private var manualDisconnectRequested: Boolean = false

    private var tcpReaderJob: Job? = null
    private var pingJob: Job? = null
    private var udpLoopJob: Job? = null
    private var reconnectJob: Job? = null

    private val immediateSignal = Channel<Unit>(Channel.CONFLATED)
    private val codec = DrivePadPacketCodec()

    private data class ConnectParams(
        val scope: CoroutineScope,
        val hostAddress: String,
        val tcpPort: Int,
        val deviceId: String,
        val pin: String,
        val activeLayoutProvider: () -> ControllerLayout,
        val packetRateProvider: () -> Int,
        val autoReconnectProvider: () -> Boolean,
        val stateProvider: () -> DrivePadInputState
    )

    @Volatile private var lastConnectParams: ConnectParams? = null

    fun connect(
        scope: CoroutineScope,
        hostAddress: String,
        tcpPort: Int,
        deviceId: String,
        pin: String,
        activeLayoutProvider: () -> ControllerLayout,
        packetRateProvider: () -> Int,
        autoReconnectProvider: () -> Boolean,
        stateProvider: () -> DrivePadInputState
    ) {
        val params = ConnectParams(
            scope = scope,
            hostAddress = hostAddress,
            tcpPort = tcpPort,
            deviceId = deviceId,
            pin = pin,
            activeLayoutProvider = activeLayoutProvider,
            packetRateProvider = packetRateProvider,
            autoReconnectProvider = autoReconnectProvider,
            stateProvider = stateProvider
        )
        lastConnectParams = params
        manualDisconnectRequested = false
        reconnectJob?.cancel()
        connectWithParams(params)
    }

    private fun connectWithParams(params: ConnectParams) {
        disconnectInternal()
        _connectionStatus.value = ConnectionStatus.Connecting(params.hostAddress)

        params.scope.launch(Dispatchers.IO) {
            try {
                val socket = Socket()
                socket.tcpNoDelay = true
                socket.keepAlive = true
                socket.connect(InetSocketAddress(params.hostAddress, params.tcpPort), 4000)
                tcpSocket = socket
                val input = DataInputStream(socket.getInputStream())
                val output = DataOutputStream(socket.getOutputStream())
                tcpOut = output

                val pairReq = JSONObject().apply {
                    put("type", "pair_request")
                    put("deviceId", params.deviceId)
                    put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    put("deviceModel", Build.MODEL ?: "Android")
                    put("osVersion", "Android ${Build.VERSION.RELEASE}")
                    put("pin", params.pin)
                }
                sendTcpJson(output, pairReq)

                val response = readTcpJson(input)
                val accepted = response.optBoolean("accepted", false)
                if (!accepted) {
                    val reason = response.optString("reason", "Pairing rejected by Companion host")
                    _connectionStatus.value = ConnectionStatus.Error(reason)
                    disconnectInternal()
                    return@launch
                }

                val assignedSession = response.optLong("sessionId", 0L)
                val udpPort = response.optInt("udpPort", DrivePadProtocolConstants.DEFAULT_UDP_PORT)
                val hostName = response.optString("hostName", params.hostAddress)

                sessionId = assignedSession
                targetUdpPort = udpPort
                targetInetAddress = InetAddress.getByName(params.hostAddress)
                udpSocket = DatagramSocket().apply {
                    runCatching { trafficClass = 0x10 } // IPTOS_LOWDELAY
                }

                _connectionStatus.value = ConnectionStatus.Connected(
                    hostName = hostName,
                    hostAddress = params.hostAddress,
                    sessionId = assignedSession,
                    udpPort = udpPort
                )

                sendLayoutSync(params.activeLayoutProvider())
                startTcpReader(params.scope, input)
                startPingLoop(params.scope)
                startUdpInputLoop(params.scope, params.packetRateProvider, params.stateProvider)
            } catch (e: Exception) {
                _connectionStatus.value = ConnectionStatus.Error(e.message ?: "Connection failed")
                disconnectInternal()
                scheduleAutoReconnectIfNeeded()
            }
        }
    }

    fun notifyInputChanged() {
        immediateSignal.trySend(Unit)
    }

    fun sendLayoutSync(layout: ControllerLayout) {
        val out = tcpOut ?: return
        val msg = JSONObject().apply {
            put("type", "layout_sync")
            put("layoutId", layout.id)
            put("layoutName", layout.name)
            put("presetId", layout.presetId.id)
        }
        runCatching { sendTcpJson(out, msg) }
    }

    fun sendNeutralImmediate() {
        val addr = targetInetAddress ?: return
        val sock = udpSocket ?: return
        val neutral = DrivePadInputState.NEUTRAL.copy(
            sessionId = sessionId,
            sequence = sequenceCounter++,
            timestampMicros = System.nanoTime() / 1_000L
        )
        val bytes = codec.encodeIntoReusableBuffer(neutral)
        runCatching {
            sock.send(DatagramPacket(bytes, DrivePadProtocolConstants.PACKET_SIZE, addr, targetUdpPort))
        }
    }

    fun disconnect() {
        manualDisconnectRequested = true
        reconnectJob?.cancel()
        reconnectJob = null
        sendNeutralImmediate()
        runCatching {
            tcpOut?.let {
                sendTcpJson(it, JSONObject().apply {
                    put("type", "disconnect")
                    put("reason", "user_disconnected")
                })
            }
        }
        disconnectInternal()
        _connectionStatus.value = ConnectionStatus.Disconnected
        _latencyMs.value = null
    }

    /**
     * Synchronous disconnect used from Service.onTaskRemoved() when the user swipes the app from Recents.
     */
    fun disconnectBlocking() {
        manualDisconnectRequested = true
        reconnectJob?.cancel()
        reconnectJob = null
        val t = Thread {
            runCatching { sendNeutralImmediate() }
            runCatching {
                tcpOut?.let {
                    sendTcpJson(it, JSONObject().apply {
                        put("type", "disconnect")
                        put("reason", "app_removed_from_recents")
                    })
                }
            }
            disconnectInternal()
        }
        t.start()
        runCatching { t.join(450L) }
        _connectionStatus.value = ConnectionStatus.Disconnected
        _latencyMs.value = null
    }

    private fun disconnectInternal() {
        udpLoopJob?.cancel()
        pingJob?.cancel()
        tcpReaderJob?.cancel()
        udpLoopJob = null
        pingJob = null
        tcpReaderJob = null
        runCatching { tcpSocket?.close() }
        runCatching { udpSocket?.close() }
        tcpSocket = null
        tcpOut = null
        udpSocket = null
    }

    private fun scheduleAutoReconnectIfNeeded() {
        if (manualDisconnectRequested) return
        val params = lastConnectParams ?: return
        if (!params.autoReconnectProvider()) return

        reconnectJob?.cancel()
        reconnectJob = params.scope.launch(Dispatchers.IO) {
            delay(1800L)
            if (!manualDisconnectRequested && _connectionStatus.value !is ConnectionStatus.Connected) {
                connectWithParams(params)
            }
        }
    }

    private fun startTcpReader(scope: CoroutineScope, input: DataInputStream) {
        tcpReaderJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    val msg = readTcpJson(input)
                    when (msg.optString("type")) {
                        "pong" -> {
                            val sentMicros = msg.optLong("clientTimeMicros", 0L)
                            val nowMicros = System.nanoTime() / 1_000L
                            val rtt = ((nowMicros - sentMicros).coerceAtLeast(0L)) / 1000.0
                            _latencyMs.value = rtt
                            val cur = _connectionStatus.value
                            if (cur is ConnectionStatus.Connected) {
                                _connectionStatus.value = cur.copy(rttMs = rtt)
                            }
                        }
                        "disconnect" -> {
                            manualDisconnectRequested = true
                            _connectionStatus.value = ConnectionStatus.Error("Disconnected by Companion host")
                            disconnectInternal()
                            break
                        }
                    }
                }
            } catch (_: Exception) {
                if (!manualDisconnectRequested && _connectionStatus.value is ConnectionStatus.Connected) {
                    _connectionStatus.value = ConnectionStatus.Error("Wi-Fi control channel lost — reconnecting...")
                    disconnectInternal()
                    scheduleAutoReconnectIfNeeded()
                }
            }
        }
    }

    private fun startPingLoop(scope: CoroutineScope) {
        pingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val out = tcpOut ?: break
                val ping = JSONObject().apply {
                    put("type", "ping")
                    put("clientTimeMicros", System.nanoTime() / 1_000L)
                }
                if (runCatching { sendTcpJson(out, ping) }.isFailure) break
                delay(2000L)
            }
        }
    }

    private fun startUdpInputLoop(
        scope: CoroutineScope,
        packetRateProvider: () -> Int,
        stateProvider: () -> DrivePadInputState
    ) {
        udpLoopJob = scope.launch(Dispatchers.IO) {
            val addr = targetInetAddress ?: return@launch
            val sock = udpSocket ?: return@launch
            val packet = DatagramPacket(
                ByteArray(DrivePadProtocolConstants.PACKET_SIZE),
                DrivePadProtocolConstants.PACKET_SIZE,
                addr,
                targetUdpPort
            )
            while (isActive) {
                val startNs = System.nanoTime()
                val state = stateProvider().copy(
                    sessionId = sessionId,
                    sequence = sequenceCounter++,
                    timestampMicros = startNs / 1_000L
                )
                val bytes = codec.encodeIntoReusableBuffer(state)
                packet.setData(bytes, 0, DrivePadProtocolConstants.PACKET_SIZE)
                runCatching {
                    sock.send(packet)
                    _packetsSent.value = _packetsSent.value + 1L
                }

                val hz = packetRateProvider().coerceIn(30, 120)
                val periodMs = (1000L / hz).coerceAtLeast(8L)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                val waitMs = (periodMs - elapsedMs).coerceAtLeast(2L)
                withTimeoutOrNull(waitMs) {
                    immediateSignal.receive()
                }
            }
        }
    }

    @Synchronized
    private fun sendTcpJson(out: DataOutputStream, obj: JSONObject) {
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
        out.flush()
    }

    private fun readTcpJson(input: DataInputStream): JSONObject {
        val len = input.readInt()
        require(len in 1..1_048_576) { "Invalid TCP frame length: $len" }
        val buf = ByteArray(len)
        input.readFully(buf)
        return JSONObject(String(buf, Charsets.UTF_8))
    }
}
