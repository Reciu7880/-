package com.example.network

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
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed class VpsConnectionState {
    data object Disconnected : VpsConnectionState()
    data object Connecting : VpsConnectionState()
    data class Connected(val endpoint: String) : VpsConnectionState()
    data class Error(val message: String) : VpsConnectionState()
}

/**
 * Pluggable VPS WebSocket Relay Engine (WSS).
 * Uses the exact same CipherLink v1 JSON WireEnvelope format as LAN P2P so users can
 * transition seamlessly to a self-hosted VPS relay for WAN & multi-device real-time sync.
 */
class VpsRelayEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _connectionState = MutableStateFlow<VpsConnectionState>(VpsConnectionState.Disconnected)
    val connectionState: StateFlow<VpsConnectionState> = _connectionState.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<IncomingWirePacket>(extraBufferCapacity = 64)
    val incomingPackets: SharedFlow<IncomingWirePacket> = _incomingPackets.asSharedFlow()

    @Volatile
    private var activeWebSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var retryAttempt = 0
    private var shouldMaintainConnection = false

    private var lastUrl: String = ""
    private var lastToken: String = ""
    private var lastDeviceId: String = ""
    private var lastDisplayName: String = ""
    private var lastPubKeyB64: String = ""

    fun validateWssUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("请输入 VPS WebSocket 地址（例如 wss://relay.yourdomain.com/ws）"))
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("URL 格式无效"))
        val scheme = uri.scheme?.lowercase()
        if (scheme != "wss") {
            return Result.failure(IllegalArgumentException("为保障中转安全，VPS 中转必须使用加密的 wss:// 协议"))
        }
        if (uri.host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("缺少有效的主机域名或 IP"))
        }
        return Result.success(trimmed)
    }

    fun connect(
        rawUrl: String,
        token: String,
        deviceId: String,
        displayName: String,
        publicKeyB64: String
    ) {
        val validated = validateWssUrl(rawUrl)
        if (validated.isFailure) {
            _connectionState.value = VpsConnectionState.Error(
                validated.exceptionOrNull()?.message ?: "无效的 VPS 地址"
            )
            return
        }
        disconnect()
        shouldMaintainConnection = true
        retryAttempt = 0
        lastUrl = validated.getOrThrow()
        lastToken = token.trim()
        lastDeviceId = deviceId
        lastDisplayName = displayName
        lastPubKeyB64 = publicKeyB64
        openSocket()
    }

    fun sendEnvelope(envelopeJson: String): Boolean {
        val ws = activeWebSocket ?: return false
        return ws.send(envelopeJson)
    }

    fun disconnect() {
        shouldMaintainConnection = false
        reconnectJob?.cancel()
        reconnectJob = null
        activeWebSocket?.close(1000, "Client switched transport")
        activeWebSocket = null
        _connectionState.value = VpsConnectionState.Disconnected
    }

    private fun openSocket() {
        if (!shouldMaintainConnection || lastUrl.isBlank()) return
        _connectionState.value = VpsConnectionState.Connecting
        val reqBuilder = Request.Builder()
            .url(lastUrl)
            .header("X-CipherLink-Device-Id", lastDeviceId)
        if (lastToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $lastToken")
        }
        activeWebSocket = okHttpClient.newWebSocket(reqBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                retryAttempt = 0
                _connectionState.value = VpsConnectionState.Connected(lastUrl)
                val registerEnv = WireEnvelope(
                    envelopeId = UUID.randomUUID().toString(),
                    type = EnvelopeType.VPS_REGISTER,
                    senderId = lastDeviceId,
                    senderName = lastDisplayName,
                    senderPlatform = "Android",
                    senderPublicKeyB64 = lastPubKeyB64,
                    recipientId = "VPS_RELAY"
                )
                webSocket.send(WireJsonCodec.encodeEnvelope(registerEnv))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val env = WireJsonCodec.decodeEnvelope(text) ?: return
                scope.launch {
                    _incomingPackets.emit(
                        IncomingWirePacket(
                            remoteHost = lastUrl,
                            envelope = env,
                            viaVps = true
                        )
                    )
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                activeWebSocket = null
                if (shouldMaintainConnection) {
                    scheduleReconnect("连接已断开 ($code)")
                } else {
                    _connectionState.value = VpsConnectionState.Disconnected
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                activeWebSocket = null
                val msg = t.message ?: "无法连接到 VPS 中转节点"
                if (shouldMaintainConnection) {
                    scheduleReconnect(msg)
                } else {
                    _connectionState.value = VpsConnectionState.Error(msg)
                }
            }
        })
    }

    private fun scheduleReconnect(reason: String) {
        _connectionState.value = VpsConnectionState.Error("$reason · 正在自动重连")
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffMs = (2000L * (1L shl retryAttempt.coerceAtMost(4))).coerceAtMost(30_000L)
            retryAttempt++
            delay(backoffMs)
            if (shouldMaintainConnection) {
                openSocket()
            }
        }
    }
}
