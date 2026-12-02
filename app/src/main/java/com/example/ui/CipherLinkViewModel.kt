package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.CipherLinkRepository
import com.example.data.StorageDiagnostics
import com.example.data.local.ConversationEntity
import com.example.data.local.ConversationWithPeer
import com.example.data.local.LinkedDeviceEntity
import com.example.data.local.MessageEntity
import com.example.data.local.PeerEntity
import com.example.data.local.PendingSyncEventEntity
import com.example.data.local.TransportMode
import com.example.data.local.VaultSettings
import com.example.network.DiscoveredLanPeer
import com.example.network.LanStatus
import com.example.network.VpsConnectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class CipherLinkViewModel(
    private val repository: CipherLinkRepository
) : ViewModel() {

    val settings: StateFlow<VaultSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultSettings())

    val conversations: StateFlow<List<ConversationWithPeer>> = repository.conversationsWithPeers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lanStatus: StateFlow<LanStatus> = repository.lanStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LanStatus())

    val discoveredPeers: StateFlow<List<DiscoveredLanPeer>> = repository.discoveredPeers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vpsState: StateFlow<VpsConnectionState> = repository.vpsConnectionState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VpsConnectionState.Disconnected)

    val linkedDevices: StateFlow<List<LinkedDeviceEntity>> = repository.linkedDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingEvents: StateFlow<List<PendingSyncEventEntity>> = repository.pendingEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val storageDiagnostics: StateFlow<StorageDiagnostics> = repository.storageDiagnostics
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageDiagnostics())

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val activePeer: StateFlow<PeerEntity?> = _activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repository.observePeer(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeConversation: StateFlow<ConversationEntity?> = _activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repository.observeConversation(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isVaultLocked = MutableStateFlow(false)
    val isVaultLocked: StateFlow<Boolean> = _isVaultLocked.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<MessageEntity>>(emptyList())
    val searchResults: StateFlow<List<MessageEntity>> = _searchResults.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var typingDebounceJob: Job? = null
    private var lastBackgroundedAt: Long = 0L

    init {
        viewModelScope.launch {
            repository.statusToast.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    _snackbarMessage.value = msg
                    repository.clearStatusToast()
                }
            }
        }
        viewModelScope.launch {
            // Lock immediately on cold start if App Lock PIN is enabled
            repository.settingsFlow.collect { s ->
                if (s.appLockEnabled && s.pinHashB64.isNotBlank() && lastBackgroundedAt == 0L) {
                    _isVaultLocked.value = true
                    lastBackgroundedAt = -1L
                }
            }
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun openConversation(conversationId: String) {
        _activeConversationId.value = conversationId
        repository.setActiveConversation(conversationId)
    }

    fun closeConversation() {
        _activeConversationId.value = null
        repository.setActiveConversation(null)
    }

    fun decryptMessageText(message: MessageEntity): String = repository.decryptMessageText(message)

    suspend fun decryptAttachmentBytes(message: MessageEntity): ByteArray? =
        repository.decryptAttachmentBytes(message)

    fun exportAttachment(message: MessageEntity, destUri: Uri) {
        viewModelScope.launch {
            val res = repository.exportAttachmentToUri(message, destUri)
            _snackbarMessage.value = if (res.isSuccess) {
                "已安全解密并导出文件：${message.attachmentName ?: "附件"}"
            } else {
                res.exceptionOrNull()?.message ?: "导出文件失败"
            }
        }
    }

    fun sendTextMessage(text: String) {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            repository.sendTextMessage(convId, text)
            repository.sendTypingIndicator(convId, false)
        }
    }

    fun sendEncryptedAttachment(uri: Uri, isImage: Boolean) {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            val res = repository.sendEncryptedAttachment(convId, uri, isImage)
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.message ?: "加密附件发送失败"
            }
        }
    }

    fun onComposerTextChanged(text: String) {
        val convId = _activeConversationId.value ?: return
        typingDebounceJob?.cancel()
        if (text.isBlank()) {
            viewModelScope.launch { repository.sendTypingIndicator(convId, false) }
            return
        }
        viewModelScope.launch { repository.sendTypingIndicator(convId, true) }
        typingDebounceJob = viewModelScope.launch {
            delay(2500L)
            repository.sendTypingIndicator(convId, false)
        }
    }

    fun recallMessage(messageId: String) {
        viewModelScope.launch {
            repository.recallMessage(messageId)
            _snackbarMessage.value = "已执行双向撤回并擦除本地密文"
        }
    }

    fun setDisappearingTimer(seconds: Long) {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            repository.setDisappearingTimer(convId, seconds)
        }
    }

    fun verifySafetyNumber(peerId: String, verified: Boolean) {
        viewModelScope.launch {
            repository.verifyPeerSafetyNumber(peerId, verified)
            _snackbarMessage.value = if (verified) "安全码指纹已标记为已验证" else "已重置安全码验证状态"
        }
    }

    fun togglePin(conversationId: String, currentlyPinned: Boolean) {
        viewModelScope.launch {
            repository.togglePinConversation(conversationId, currentlyPinned)
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        viewModelScope.launch {
            _searchResults.value = if (query.isBlank()) emptyList() else repository.searchMessages(query)
        }
    }

    fun triggerLanScan() {
        repository.triggerLanScan()
        _snackbarMessage.value = "正在通过 UDP 广播与 mDNS 扫描局域网节点…"
    }

    fun connectDiscoveredPeer(peer: DiscoveredLanPeer, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            val peerId = repository.connectToDiscoveredPeer(peer)
            openConversation(peerId)
            onOpened(peerId)
        }
    }

    fun connectManually(host: String, portStr: String, alias: String, onOpened: (String) -> Unit) {
        val port = portStr.trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            _snackbarMessage.value = "端口号必须是 1–65535 之间的数字"
            return
        }
        viewModelScope.launch {
            val res = repository.connectManuallyByIp(host, port, alias)
            if (res.isSuccess) {
                val id = res.getOrThrow()
                openConversation(id)
                onOpened(id)
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.message ?: "连接失败"
            }
        }
    }

    fun importInviteCard(json: String, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            val res = repository.importInviteCard(json)
            if (res.isSuccess) {
                val id = res.getOrThrow()
                openConversation(id)
                onOpened(id)
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.message ?: "导入节点卡片失败"
            }
        }
    }

    suspend fun getMyInviteCardJson(): String = repository.buildMyInviteCardJson()

    fun updateDisplayName(name: String) {
        viewModelScope.launch {
            repository.updateDisplayName(name)
            _snackbarMessage.value = "节点名称已更新"
        }
    }

    fun saveTransportConfig(mode: TransportMode, lanPortStr: String, vpsUrl: String, vpsToken: String) {
        val port = lanPortStr.trim().toIntOrNull() ?: 42880
        viewModelScope.launch {
            val res = repository.updateTransportConfig(mode, port, vpsUrl, vpsToken)
            _snackbarMessage.value = if (res.isSuccess) {
                if (mode == TransportMode.VPS_WSS) "已切换至 VPS WebSocket 中转模式" else "已切换至局域网直连（LAN P2P）模式"
            } else {
                res.exceptionOrNull()?.message ?: "保存网络配置失败"
            }
        }
    }

    fun setFlagSecure(enabled: Boolean) {
        viewModelScope.launch { repository.updatePrivacyPreferences(flagSecure = enabled) }
    }

    fun setReadReceipts(enabled: Boolean) {
        viewModelScope.launch { repository.updatePrivacyPreferences(readReceipts = enabled) }
    }

    fun setTypingIndicators(enabled: Boolean) {
        viewModelScope.launch { repository.updatePrivacyPreferences(typingIndicators = enabled) }
    }

    fun configurePin(pin: String) {
        if (pin.length != 6 || !pin.all { it.isDigit() }) {
            _snackbarMessage.value = "请输入 6 位数字 PIN 码"
            return
        }
        viewModelScope.launch {
            repository.configureAppLockPin(pin)
            _snackbarMessage.value = "已启用 6 位加密金库应用锁"
        }
    }

    fun disablePin() {
        viewModelScope.launch {
            repository.disableAppLock()
            _isVaultLocked.value = false
            _snackbarMessage.value = "已关闭应用锁"
        }
    }

    fun lockVaultNow() {
        if (settings.value.appLockEnabled) {
            _isVaultLocked.value = true
        }
    }

    fun onAppBackgrounded() {
        if (settings.value.appLockEnabled) {
            lastBackgroundedAt = System.currentTimeMillis()
        }
    }

    fun onAppForegrounded() {
        val s = settings.value
        if (s.appLockEnabled && lastBackgroundedAt > 0L) {
            val elapsedSec = (System.currentTimeMillis() - lastBackgroundedAt) / 1000L
            if (elapsedSec >= 3L) {
                _isVaultLocked.value = true
            }
        }
    }

    fun unlockWithPin(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = repository.verifyAppLockPin(pin)
            if (ok) {
                _isVaultLocked.value = false
            }
            onResult(ok)
        }
    }

    fun rotateIdentityKey() {
        viewModelScope.launch {
            repository.rotateLocalIdentityKey()
        }
    }

    fun purgeLocalMessages() {
        viewModelScope.launch {
            repository.purgeAllLocalMessages()
        }
    }

    class Factory(private val repository: CipherLinkRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CipherLinkViewModel(repository) as T
        }
    }
}
