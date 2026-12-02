package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.crypto.CryptoEngine
import com.example.data.local.CipherLinkDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.ConversationWithPeer
import com.example.data.local.LinkedDeviceEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerEntity
import com.example.data.local.PendingSyncEventEntity
import com.example.data.local.SettingsStore
import com.example.data.local.TransportMode
import com.example.data.local.VaultSettings
import com.example.network.DecryptedMessagePayload
import com.example.network.DiscoveredLanPeer
import com.example.network.EnvelopeType
import com.example.network.IncomingWirePacket
import com.example.network.LanStatus
import com.example.network.LanTransportEngine
import com.example.network.PeerInviteCard
import com.example.network.VpsConnectionState
import com.example.network.VpsRelayEngine
import com.example.network.WireEnvelope
import com.example.network.WireJsonCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class StorageDiagnostics(
    val journalMode: String = "WAL",
    val totalMessages: Int = 0,
    val encryptedAttachments: Int = 0,
    val pendingOutboxCount: Int = 0,
    val peerCount: Int = 0,
    val databaseSizeKb: Long = 0L
)

class CipherLinkRepository(
    private val context: Context,
    private val database: CipherLinkDatabase,
    private val settingsStore: SettingsStore,
    private val lanEngine: LanTransportEngine,
    private val vpsEngine: VpsRelayEngine
) {
    companion object {
        const val SELF_VAULT_PEER_ID = "self_vault_sync"
        private const val MAX_ATTACHMENT_BYTES = 4 * 1024 * 1024 // 4 MB frame limit
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peerDao = database.peerDao()
    private val conversationDao = database.conversationDao()
    private val messageDao = database.messageDao()
    private val linkedDeviceDao = database.linkedDeviceDao()
    private val pendingSyncDao = database.pendingSyncEventDao()

    private val typingResetJobs = ConcurrentHashMap<String, Job>()
    private val _activeConversationId = MutableStateFlow<String?>(null)
    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    val settingsFlow: Flow<VaultSettings> = settingsStore.settingsFlow
    val lanStatus: StateFlow<LanStatus> = lanEngine.lanStatus
    val discoveredPeers: StateFlow<List<DiscoveredLanPeer>> = lanEngine.discoveredPeers
    val vpsConnectionState: StateFlow<VpsConnectionState> = vpsEngine.connectionState
    val linkedDevices: Flow<List<LinkedDeviceEntity>> = linkedDeviceDao.observeLinkedDevices()
    val pendingEvents: Flow<List<PendingSyncEventEntity>> = pendingSyncDao.observePendingEvents()

    val conversationsWithPeers: Flow<List<ConversationWithPeer>> = combine(
        conversationDao.observeAllConversations(),
        peerDao.observeAllPeers()
    ) { conversations, peers ->
        val peerById = peers.associateBy { it.peerId }
        conversations.mapNotNull { conv ->
            val peer = peerById[conv.peerId] ?: return@mapNotNull null
            ConversationWithPeer(conv, peer)
        }
    }

    val storageDiagnostics: Flow<StorageDiagnostics> = combine(
        messageDao.observeTotalMessageCount(),
        messageDao.observeAttachmentCount(),
        pendingSyncDao.observePendingCount(),
        peerDao.observePeerCount()
    ) { msgs, atts, outbox, peers ->
        val dbFile = context.getDatabasePath("cipherlink_vault.db")
        val walFile = context.getDatabasePath("cipherlink_vault.db-wal")
        val sizeBytes = (dbFile?.length() ?: 0L) + (walFile?.length() ?: 0L)
        StorageDiagnostics(
            journalMode = "WAL (Write-Ahead Logging)",
            totalMessages = msgs,
            encryptedAttachments = atts,
            pendingOutboxCount = outbox,
            peerCount = peers,
            databaseSizeKb = (sizeBytes / 1024L).coerceAtLeast(1L)
        )
    }

    fun initialize() {
        scope.launch {
            val settings = settingsStore.ensureIdentityInitialized()
            ensureSelfSyncChannel(settings)
            ensureCurrentDeviceInLinkedRegistry(settings)
            startActiveTransport(settings)
            observeIncomingTraffic()
            startDisappearingSweeper()
            startOutboxFlusher()
        }
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun setActiveConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
        if (conversationId != null) {
            scope.launch { markConversationRead(conversationId) }
        }
    }

    fun observePeer(peerId: String): Flow<PeerEntity?> = peerDao.observePeer(peerId)
    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        conversationDao.observeConversation(conversationId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessages(conversationId)

    fun triggerLanScan() {
        lanEngine.triggerImmediateDiscoveryProbe()
    }

    suspend fun buildMyInviteCardJson(): String {
        val s = settingsStore.ensureIdentityInitialized()
        val lan = lanEngine.lanStatus.value
        val card = PeerInviteCard(
            id = s.deviceId,
            name = s.displayName,
            platform = "Android",
            host = lan.localIp,
            port = lan.listeningPort,
            pubKey = s.publicKeyB64
        )
        return WireJsonCodec.encodeInviteCard(card)
    }

    suspend fun updateDisplayName(name: String) {
        settingsStore.updateDisplayName(name)
        val s = settingsStore.settingsFlow.first()
        lanEngine.updateLocalProfile(s.deviceId, s.displayName, s.publicKeyB64, s.shortFingerprint)
        ensureCurrentDeviceInLinkedRegistry(s)
    }

    suspend fun updateTransportConfig(
        mode: TransportMode,
        lanPort: Int,
        vpsUrl: String,
        vpsToken: String
    ): Result<Unit> {
        if (mode == TransportMode.VPS_WSS) {
            val valid = vpsEngine.validateWssUrl(vpsUrl)
            if (valid.isFailure) {
                return Result.failure(valid.exceptionOrNull() ?: IllegalArgumentException("VPS URL 无效"))
            }
        }
        settingsStore.updateTransportConfig(mode, lanPort, vpsUrl, vpsToken)
        val updated = settingsStore.settingsFlow.first()
        startActiveTransport(updated)
        return Result.success(Unit)
    }

    suspend fun updatePrivacyPreferences(
        flagSecure: Boolean? = null,
        readReceipts: Boolean? = null,
        typingIndicators: Boolean? = null
    ) {
        settingsStore.updatePrivacyPreferences(flagSecure, readReceipts, typingIndicators)
    }

    suspend fun configureAppLockPin(pin: String) = settingsStore.configureAppLockPin(pin)
    suspend fun disableAppLock() = settingsStore.disableAppLock()
    suspend fun verifyAppLockPin(pin: String): Boolean = settingsStore.verifyAppLockPin(pin)

    suspend fun rotateLocalIdentityKey() {
        val updated = settingsStore.rotateIdentityKey()
        ensureSelfSyncChannel(updated)
        ensureCurrentDeviceInLinkedRegistry(updated)
        lanEngine.updateLocalProfile(
            updated.deviceId,
            updated.displayName,
            updated.publicKeyB64,
            updated.shortFingerprint
        )
        // Re-announce updated identity key to all known LAN peers
        val peers = peerDao.observeAllPeers().first()
        for (peer in peers) {
            if (!peer.isSelfChannel && !peer.lanHost.isNullOrBlank()) {
                sendHandshakeToEndpoint(peer.lanHost, peer.lanPort, updated, peer.peerId)
            }
        }
        _statusToast.value = "已重新生成 ECDH P-256 身份密钥对，所有联系人安全码已刷新"
    }

    suspend fun connectToDiscoveredPeer(discovered: DiscoveredLanPeer): String {
        val settings = settingsStore.ensureIdentityInitialized()
        val peer = upsertPeerWithKeyCheck(
            peerId = discovered.deviceId,
            displayName = discovered.displayName,
            publicKeyB64 = discovered.publicKeyB64,
            lanHost = discovered.host,
            lanPort = discovered.port,
            platform = discovered.platform,
            isOnline = true,
            localSettings = settings
        )
        ensureConversationExists(peer.peerId)
        sendHandshakeToEndpoint(discovered.host, discovered.port, settings, peer.peerId)
        return peer.peerId
    }

    suspend fun connectManuallyByIp(host: String, port: Int, alias: String): Result<String> {
        val cleanHost = host.trim()
        if (cleanHost.isBlank() || port !in 1..65535) {
            return Result.failure(IllegalArgumentException("请输入有效的局域网 IP 和端口 (1-65535)"))
        }
        val settings = settingsStore.ensureIdentityInitialized()
        val existing = peerDao.getPeerByEndpoint(cleanHost, port)
        val targetPeerId = existing?.peerId ?: "lan-${cleanHost.replace(".", "-")}-$port"
        val handshakeResult = sendHandshakeToEndpoint(cleanHost, port, settings, targetPeerId)
        if (existing == null) {
            // Create provisional peer entry until remote replies with its real public key
            val provisionalKey = settings.publicKeyB64
            val safety = CryptoEngine.computeSafetyNumber(
                settings.deviceId,
                settings.publicKeyB64,
                targetPeerId,
                provisionalKey
            )
            peerDao.upsertPeer(
                PeerEntity(
                    peerId = targetPeerId,
                    displayName = alias.trim().ifBlank { "$cleanHost:$port" },
                    publicKeyB64 = provisionalKey,
                    safetyNumber = safety,
                    shortFingerprint = CryptoEngine.computeShortFingerprint(provisionalKey),
                    isVerified = false,
                    lanHost = cleanHost,
                    lanPort = port,
                    platform = "LAN Peer",
                    isOnline = handshakeResult.isSuccess
                )
            )
            ensureConversationExists(targetPeerId)
            insertSystemSecurityNotice(
                targetPeerId,
                if (handshakeResult.isSuccess) {
                    "已向 $cleanHost:$port 发起端到端加密握手，等待对方公钥确认。"
                } else {
                    "已添加节点 $cleanHost:$port（当前离线，消息将进入待同步队列，节点上线后自动加密送达）。"
                }
            )
        } else {
            peerDao.updateOnlineStatus(existing.peerId, handshakeResult.isSuccess)
        }
        return Result.success(targetPeerId)
    }

    suspend fun importInviteCard(rawJson: String): Result<String> {
        val card = WireJsonCodec.decodeInviteCard(rawJson)
            ?: return Result.failure(IllegalArgumentException("邀请卡片 JSON 格式无效"))
        if (card.id.isBlank() || card.pubKey.isBlank() || card.host.isBlank() || card.port !in 1..65535) {
            return Result.failure(IllegalArgumentException("邀请卡片缺少必要节点或公钥字段"))
        }
        val settings = settingsStore.ensureIdentityInitialized()
        val peer = upsertPeerWithKeyCheck(
            peerId = card.id,
            displayName = card.name.ifBlank { card.id },
            publicKeyB64 = card.pubKey,
            lanHost = card.host,
            lanPort = card.port,
            platform = card.platform,
            isOnline = true,
            localSettings = settings
        )
        ensureConversationExists(peer.peerId)
        sendHandshakeToEndpoint(card.host, card.port, settings, peer.peerId)
        return Result.success(peer.peerId)
    }

    suspend fun verifyPeerSafetyNumber(peerId: String, verified: Boolean) {
        peerDao.markVerified(peerId, verified)
        insertSystemSecurityNotice(
            peerId,
            if (verified) "已确认安全码指纹一致，该会话处于已验证端到端加密状态。" else "已取消该联系人的安全码验证标记。"
        )
    }

    suspend fun sendTextMessage(conversationId: String, rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        val settings = settingsStore.ensureIdentityInitialized()
        val peer = peerDao.getPeerById(conversationId) ?: return
        val conv = conversationDao.getConversation(conversationId) ?: ensureConversationExists(conversationId)
        val msgId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val syncSeq = settingsStore.nextSyncSeq()
        val nextRatchet = peer.sendRatchetStep + 1
        peerDao.incrementSendRatchet(peer.peerId)

        val expiresAt = if (conv.disappearingSeconds > 0L) now + conv.disappearingSeconds * 1000L else null
        val localCipher = CryptoEngine.encryptForLocalStorage(text, msgId)

        val entity = MessageEntity(
            messageId = msgId,
            conversationId = conversationId,
            senderId = settings.deviceId,
            isOutgoing = true,
            syncSeq = syncSeq,
            ratchetStep = nextRatchet,
            messageType = MessageType.TEXT,
            ciphertextB64 = localCipher,
            previewText = text,
            status = if (peer.isSelfChannel) MessageStatus.READ else MessageStatus.SENDING,
            disappearingSeconds = conv.disappearingSeconds,
            expiresAt = expiresAt,
            timestamp = now
        )
        messageDao.insertMessage(entity)
        conversationDao.updateLastMessage(conversationId, text, now)

        val payload = DecryptedMessagePayload(
            messageId = msgId,
            messageType = MessageType.TEXT,
            text = text,
            disappearingSeconds = conv.disappearingSeconds
        )
        dispatchEncryptedPayload(settings, peer, payload, syncSeq, nextRatchet, msgId, now)
    }

    suspend fun sendEncryptedAttachment(
        conversationId: String,
        uri: Uri,
        isImage: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("无法读取所选文件")
            if (bytes.isEmpty()) throw IllegalStateException("文件内容为空")
            if (bytes.size > MAX_ATTACHMENT_BYTES) {
                throw IllegalArgumentException("附件超过 4 MB 局域网单帧上限，请选择较小文件")
            }

            val displayName = queryDisplayName(uri) ?: if (isImage) "image_${System.currentTimeMillis()}.jpg" else "file_${System.currentTimeMillis()}.bin"
            val mime = context.contentResolver.getType(uri) ?: if (isImage) "image/jpeg" else "application/octet-stream"
            val vaultResult = CryptoEngine.encryptAttachmentToVault(context, bytes)
            val encryptedBlob = CryptoEngine.readEncryptedVaultBytes(context, vaultResult.vaultFileName)
                ?: throw IllegalStateException("加密附件写入沙盒失败")

            val settings = settingsStore.ensureIdentityInitialized()
            val peer = peerDao.getPeerById(conversationId) ?: throw IllegalStateException("会话不存在")
            val conv = conversationDao.getConversation(conversationId) ?: ensureConversationExists(conversationId)
            val msgId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val syncSeq = settingsStore.nextSyncSeq()
            val nextRatchet = peer.sendRatchetStep + 1
            peerDao.incrementSendRatchet(peer.peerId)

            val label = if (isImage) "[加密图片] $displayName" else "[加密文件] $displayName"
            val expiresAt = if (conv.disappearingSeconds > 0L) now + conv.disappearingSeconds * 1000L else null
            val entity = MessageEntity(
                messageId = msgId,
                conversationId = conversationId,
                senderId = settings.deviceId,
                isOutgoing = true,
                syncSeq = syncSeq,
                ratchetStep = nextRatchet,
                messageType = if (isImage) MessageType.IMAGE else MessageType.FILE,
                ciphertextB64 = CryptoEngine.encryptForLocalStorage(label, msgId),
                previewText = label,
                status = if (peer.isSelfChannel) MessageStatus.READ else MessageStatus.SENDING,
                attachmentVaultFile = vaultResult.vaultFileName,
                attachmentKeyB64 = vaultResult.keyB64,
                attachmentName = displayName,
                attachmentMime = mime,
                attachmentSize = vaultResult.sizeBytes,
                attachmentSha256 = vaultResult.sha256Hex,
                disappearingSeconds = conv.disappearingSeconds,
                expiresAt = expiresAt,
                timestamp = now
            )
            messageDao.insertMessage(entity)
            conversationDao.updateLastMessage(conversationId, label, now)

            val payload = DecryptedMessagePayload(
                messageId = msgId,
                messageType = entity.messageType,
                text = label,
                disappearingSeconds = conv.disappearingSeconds,
                attachmentName = displayName,
                attachmentMime = mime,
                attachmentSize = vaultResult.sizeBytes,
                attachmentKeyB64 = vaultResult.keyB64,
                attachmentSha256 = vaultResult.sha256Hex,
                attachmentCiphertextB64 = CryptoEngine.encodeB64(encryptedBlob)
            )
            dispatchEncryptedPayload(settings, peer, payload, syncSeq, nextRatchet, msgId, now)
        }
    }

    suspend fun decryptAttachmentBytes(message: MessageEntity): ByteArray? = withContext(Dispatchers.IO) {
        val vaultFile = message.attachmentVaultFile ?: return@withContext null
        val keyB64 = message.attachmentKeyB64 ?: return@withContext null
        val sha256 = message.attachmentSha256 ?: return@withContext null
        runCatching {
            CryptoEngine.decryptAttachmentFromVault(context, vaultFile, keyB64, sha256)
        }.getOrNull()
    }

    suspend fun exportAttachmentToUri(message: MessageEntity, destinationUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val decrypted = decryptAttachmentBytes(message)
                    ?: throw IllegalStateException("附件密文已销毁或校验失败")
                context.contentResolver.openOutputStream(destinationUri)?.use { os ->
                    os.write(decrypted)
                } ?: throw IllegalStateException("无法写入目标导出位置")
            }
        }

    suspend fun recallMessage(messageId: String) {
        val msg = messageDao.getMessageById(messageId) ?: return
        if (!msg.isOutgoing || msg.isRecalled) return
        val settings = settingsStore.ensureIdentityInitialized()
        val peer = peerDao.getPeerById(msg.conversationId) ?: return
        val now = System.currentTimeMillis()

        CryptoEngine.shredAttachmentFile(context, msg.attachmentVaultFile)
        messageDao.markRecalledAndWipe(messageId, now)
        refreshConversationPreview(msg.conversationId)

        val syncSeq = settingsStore.nextSyncSeq()
        val recallEnvelope = WireEnvelope(
            envelopeId = UUID.randomUUID().toString(),
            type = EnvelopeType.RECALL,
            senderId = settings.deviceId,
            senderName = settings.displayName,
            senderPublicKeyB64 = settings.publicKeyB64,
            senderLanPort = lanEngine.lanStatus.value.listeningPort,
            recipientId = peer.peerId,
            syncSeq = syncSeq,
            timestamp = now,
            targetMessageId = messageId
        )
        if (!peer.isSelfChannel) {
            deliverOrEnqueueEnvelope(settings, peer, recallEnvelope)
        }
    }

    suspend fun setDisappearingTimer(conversationId: String, seconds: Long) {
        val settings = settingsStore.ensureIdentityInitialized()
        val peer = peerDao.getPeerById(conversationId) ?: return
        conversationDao.updateDisappearingTimer(conversationId, seconds)
        val desc = formatTimerDescription(seconds)
        insertSystemTimerNotice(conversationId, "阅后即焚已设置为：$desc")

        if (!peer.isSelfChannel) {
            val env = WireEnvelope(
                envelopeId = UUID.randomUUID().toString(),
                type = EnvelopeType.TIMER_UPDATE,
                senderId = settings.deviceId,
                senderName = settings.displayName,
                senderPublicKeyB64 = settings.publicKeyB64,
                senderLanPort = lanEngine.lanStatus.value.listeningPort,
                recipientId = peer.peerId,
                syncSeq = settingsStore.nextSyncSeq(),
                disappearingSeconds = seconds
            )
            deliverOrEnqueueEnvelope(settings, peer, env)
        }
    }

    suspend fun sendTypingIndicator(conversationId: String, isTyping: Boolean) {
        val settings = settingsStore.settingsFlow.first()
        if (!settings.typingIndicatorsEnabled) return
        val peer = peerDao.getPeerById(conversationId) ?: return
        if (peer.isSelfChannel) return
        val env = WireEnvelope(
            envelopeId = UUID.randomUUID().toString(),
            type = EnvelopeType.TYPING,
            senderId = settings.deviceId,
            senderName = settings.displayName,
            senderPublicKeyB64 = settings.publicKeyB64,
            senderLanPort = lanEngine.lanStatus.value.listeningPort,
            recipientId = peer.peerId,
            isTyping = isTyping
        )
        sendEphemeralEnvelope(settings, peer, env)
    }

    suspend fun markConversationRead(conversationId: String) {
        conversationDao.clearUnread(conversationId)
        val now = System.currentTimeMillis()
        val unreadDisappearing = messageDao.getUnreadDisappearingMessages(conversationId)
        for (m in unreadDisappearing) {
            messageDao.setExpiresAt(m.messageId, now + m.disappearingSeconds * 1000L)
        }
        val settings = settingsStore.settingsFlow.first()
        if (!settings.readReceiptsEnabled) return
        val peer = peerDao.getPeerById(conversationId) ?: return
        if (peer.isSelfChannel) return
        val latest = messageDao.getLatestMessage(conversationId)
        if (latest != null && !latest.isOutgoing) {
            val env = WireEnvelope(
                envelopeId = UUID.randomUUID().toString(),
                type = EnvelopeType.RECEIPT,
                senderId = settings.deviceId,
                senderName = settings.displayName,
                senderPublicKeyB64 = settings.publicKeyB64,
                senderLanPort = lanEngine.lanStatus.value.listeningPort,
                recipientId = peer.peerId,
                targetMessageId = latest.messageId,
                receiptState = MessageStatus.READ,
                timestamp = now
            )
            sendEphemeralEnvelope(settings, peer, env)
        }
    }

    suspend fun searchMessages(query: String): List<MessageEntity> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        return messageDao.searchGlobal(clean)
    }

    suspend fun togglePinConversation(conversationId: String, currentlyPinned: Boolean) {
        conversationDao.updatePinned(conversationId, !currentlyPinned)
    }

    suspend fun purgeAllLocalMessages() {
        val vaultDir = java.io.File(context.filesDir, "encrypted_vault")
        if (vaultDir.exists()) {
            vaultDir.listFiles()?.forEach { CryptoEngine.shredAttachmentFile(context, it.name) }
        }
        messageDao.deleteAllMessages()
        pendingSyncDao.clearAll()
        val convs = conversationDao.observeAllConversations().first()
        convs.forEach {
            conversationDao.updateLastMessage(it.conversationId, "本地记录已安全清空", System.currentTimeMillis())
        }
        _statusToast.value = "已安全销毁所有本地 SQLite 消息及加密附件"
    }

    fun decryptMessageText(message: MessageEntity): String {
        if (message.isRecalled) return ""
        if (message.ciphertextB64.isBlank()) return message.previewText
        return runCatching {
            CryptoEngine.decryptFromLocalStorage(message.ciphertextB64, message.messageId)
        }.getOrElse { message.previewText }
    }

    private suspend fun dispatchEncryptedPayload(
        settings: VaultSettings,
        peer: PeerEntity,
        payload: DecryptedMessagePayload,
        syncSeq: Long,
        ratchetStep: Int,
        msgId: String,
        timestamp: Long
    ) {
        val rootSecret = CryptoEngine.deriveSharedRootSecret(
            wrappedLocalPrivateKeyB64 = settings.wrappedPrivateKeyB64,
            remotePublicKeyB64 = peer.publicKeyB64
        )
        val msgKey = CryptoEngine.deriveMessageKey(rootSecret, settings.deviceId, ratchetStep)
        val aad = "${settings.deviceId}|${peer.peerId}|$msgId|$ratchetStep"
        val payloadJson = WireJsonCodec.encodePayload(payload)
        val encryptedPayloadB64 = CryptoEngine.encryptAesGcm(
            plaintext = payloadJson.toByteArray(Charsets.UTF_8),
            key32 = msgKey,
            aad = aad
        )

        if (peer.isSelfChannel) {
            // Self-sync channel performs full E2EE encrypt/decrypt verification locally
            CryptoEngine.decryptAesGcm(encryptedPayloadB64, msgKey, aad)
            linkedDeviceDao.updateSyncProgress(settings.deviceId, syncSeq, true)
            return
        }

        val envelope = WireEnvelope(
            envelopeId = msgId,
            type = EnvelopeType.MSG,
            senderId = settings.deviceId,
            senderName = settings.displayName,
            senderPlatform = "Android",
            senderPublicKeyB64 = settings.publicKeyB64,
            senderLanPort = lanEngine.lanStatus.value.listeningPort,
            recipientId = peer.peerId,
            syncSeq = syncSeq,
            ratchetStep = ratchetStep,
            timestamp = timestamp,
            encryptedPayloadB64 = encryptedPayloadB64
        )
        val delivered = deliverOrEnqueueEnvelope(settings, peer, envelope)
        messageDao.updateStatus(
            msgId,
            if (delivered) MessageStatus.SENT else MessageStatus.SENDING
        )
    }

    private suspend fun deliverOrEnqueueEnvelope(
        settings: VaultSettings,
        peer: PeerEntity,
        envelope: WireEnvelope
    ): Boolean {
        val json = WireJsonCodec.encodeEnvelope(envelope)
        val sent = trySendRaw(settings, peer, json)
        if (!sent) {
            pendingSyncDao.enqueue(
                PendingSyncEventEntity(
                    eventId = envelope.envelopeId,
                    targetPeerId = peer.peerId,
                    eventType = envelope.type,
                    envelopeJson = json,
                    retryCount = 0,
                    createdAt = System.currentTimeMillis(),
                    nextRetryAt = System.currentTimeMillis() + 5000L
                )
            )
        }
        return sent
    }

    private suspend fun sendEphemeralEnvelope(
        settings: VaultSettings,
        peer: PeerEntity,
        envelope: WireEnvelope
    ) {
        val json = WireJsonCodec.encodeEnvelope(envelope)
        trySendRaw(settings, peer, json)
    }

    private suspend fun trySendRaw(
        settings: VaultSettings,
        peer: PeerEntity,
        envelopeJson: String
    ): Boolean {
        return when (settings.transportMode) {
            TransportMode.VPS_WSS -> vpsEngine.sendEnvelope(envelopeJson)
            TransportMode.LAN_P2P -> {
                val host = peer.lanHost ?: return false
                lanEngine.sendEnvelope(host, peer.lanPort, envelopeJson).isSuccess
            }
        }
    }

    private suspend fun sendHandshakeToEndpoint(
        host: String,
        port: Int,
        settings: VaultSettings,
        recipientId: String
    ): Result<Unit> {
        val env = WireEnvelope(
            envelopeId = UUID.randomUUID().toString(),
            type = EnvelopeType.HANDSHAKE,
            senderId = settings.deviceId,
            senderName = settings.displayName,
            senderPlatform = "Android",
            senderPublicKeyB64 = settings.publicKeyB64,
            senderLanPort = lanEngine.lanStatus.value.listeningPort,
            recipientId = recipientId,
            syncSeq = settings.syncSeq
        )
        val json = WireJsonCodec.encodeEnvelope(env)
        return if (settings.transportMode == TransportMode.VPS_WSS && vpsEngine.sendEnvelope(json)) {
            Result.success(Unit)
        } else {
            lanEngine.sendEnvelope(host, port, json)
        }
    }

    private fun observeIncomingTraffic() {
        scope.launch {
            merge(lanEngine.incomingPackets, vpsEngine.incomingPackets).collect { packet ->
                handleIncomingPacket(packet)
            }
        }
    }

    private suspend fun handleIncomingPacket(packet: IncomingWirePacket) {
        val env = packet.envelope
        val settings = settingsStore.ensureIdentityInitialized()
        if (env.senderId == settings.deviceId) return

        val peer = upsertPeerWithKeyCheck(
            peerId = env.senderId,
            displayName = env.senderName.ifBlank { env.senderId },
            publicKeyB64 = env.senderPublicKeyB64,
            lanHost = if (packet.viaVps) null else packet.remoteHost,
            lanPort = env.senderLanPort,
            platform = env.senderPlatform,
            isOnline = true,
            localSettings = settings
        )
        ensureConversationExists(peer.peerId)

        when (env.type) {
            EnvelopeType.HANDSHAKE -> {
                if (!packet.viaVps && !peer.lanHost.isNullOrBlank()) {
                    // Send reciprocal handshake only once when we don't already have an active session
                    val latest = messageDao.getLatestMessage(peer.peerId)
                    if (latest == null) {
                        insertSystemSecurityNotice(
                            peer.peerId,
                            "已建立 ECDH P-256 端到端加密通道（安全码指纹：${peer.shortFingerprint}）。"
                        )
                    }
                }
            }

            EnvelopeType.MSG -> handleIncomingEncryptedMessage(settings, peer, env)
            EnvelopeType.RECALL -> handleIncomingRecall(peer, env)
            EnvelopeType.RECEIPT -> handleIncomingReceipt(peer, env)
            EnvelopeType.TYPING -> handleIncomingTyping(peer, env)
            EnvelopeType.TIMER_UPDATE -> handleIncomingTimerUpdate(peer, env)
        }
    }

    private suspend fun handleIncomingEncryptedMessage(
        settings: VaultSettings,
        peer: PeerEntity,
        env: WireEnvelope
    ) {
        val ciphertext = env.encryptedPayloadB64 ?: return
        val decrypted = runCatching {
            val rootSecret = CryptoEngine.deriveSharedRootSecret(
                wrappedLocalPrivateKeyB64 = settings.wrappedPrivateKeyB64,
                remotePublicKeyB64 = peer.publicKeyB64
            )
            val msgKey = CryptoEngine.deriveMessageKey(rootSecret, env.senderId, env.ratchetStep)
            val aad = "${env.senderId}|${env.recipientId}|${env.envelopeId}|${env.ratchetStep}"
            val plainBytes = CryptoEngine.decryptAesGcm(ciphertext, msgKey, aad)
            WireJsonCodec.decodePayload(String(plainBytes, Charsets.UTF_8))
        }.getOrNull() ?: return

        peerDao.updateRecvRatchet(peer.peerId, env.ratchetStep)

        var vaultFileName: String? = null
        if (!decrypted.attachmentCiphertextB64.isNullOrBlank()) {
            val rawEncBytes = CryptoEngine.decodeB64(decrypted.attachmentCiphertextB64)
            vaultFileName = CryptoEngine.saveEncryptedAttachmentBytesToVault(context, rawEncBytes)
        }

        val isViewingNow = _activeConversationId.value == peer.peerId
        val now = System.currentTimeMillis()
        val expiresAt = if (isViewingNow && decrypted.disappearingSeconds > 0L) {
            now + decrypted.disappearingSeconds * 1000L
        } else {
            null
        }
        val localCipher = CryptoEngine.encryptForLocalStorage(decrypted.text, decrypted.messageId)
        val entity = MessageEntity(
            messageId = decrypted.messageId,
            conversationId = peer.peerId,
            senderId = peer.peerId,
            isOutgoing = false,
            syncSeq = settingsStore.nextSyncSeq(),
            ratchetStep = env.ratchetStep,
            messageType = decrypted.messageType,
            ciphertextB64 = localCipher,
            previewText = decrypted.text,
            status = MessageStatus.DELIVERED,
            attachmentVaultFile = vaultFileName,
            attachmentKeyB64 = decrypted.attachmentKeyB64,
            attachmentName = decrypted.attachmentName,
            attachmentMime = decrypted.attachmentMime,
            attachmentSize = decrypted.attachmentSize,
            attachmentSha256 = decrypted.attachmentSha256,
            disappearingSeconds = decrypted.disappearingSeconds,
            expiresAt = expiresAt,
            timestamp = env.timestamp
        )
        messageDao.insertMessage(entity)
        conversationDao.updateLastMessage(peer.peerId, decrypted.text, env.timestamp)
        conversationDao.updateTyping(peer.peerId, false)
        if (!isViewingNow) {
            conversationDao.incrementUnread(peer.peerId)
        }

        // Send DELIVERED or READ receipt back
        val receiptState = if (isViewingNow && settings.readReceiptsEnabled) {
            MessageStatus.READ
        } else {
            MessageStatus.DELIVERED
        }
        val receiptEnv = WireEnvelope(
            envelopeId = UUID.randomUUID().toString(),
            type = EnvelopeType.RECEIPT,
            senderId = settings.deviceId,
            senderName = settings.displayName,
            senderPublicKeyB64 = settings.publicKeyB64,
            senderLanPort = lanEngine.lanStatus.value.listeningPort,
            recipientId = peer.peerId,
            targetMessageId = decrypted.messageId,
            receiptState = receiptState,
            timestamp = now
        )
        sendEphemeralEnvelope(settings, peer, receiptEnv)
    }

    private suspend fun handleIncomingRecall(peer: PeerEntity, env: WireEnvelope) {
        val targetId = env.targetMessageId ?: return
        val existing = messageDao.getMessageById(targetId) ?: return
        if (existing.senderId != env.senderId) return // Prevent unauthorized recall spoofing
        CryptoEngine.shredAttachmentFile(context, existing.attachmentVaultFile)
        messageDao.markRecalledAndWipe(targetId, System.currentTimeMillis())
        refreshConversationPreview(peer.peerId)
    }

    private suspend fun handleIncomingReceipt(peer: PeerEntity, env: WireEnvelope) {
        val targetId = env.targetMessageId ?: return
        val state = env.receiptState ?: return
        if (state == MessageStatus.READ) {
            messageDao.markOutgoingUpToStatus(peer.peerId, MessageStatus.READ, env.timestamp)
        } else if (state == MessageStatus.DELIVERED) {
            messageDao.updateStatus(targetId, MessageStatus.DELIVERED)
        }
    }

    private suspend fun handleIncomingTyping(peer: PeerEntity, env: WireEnvelope) {
        val typing = env.isTyping ?: false
        conversationDao.updateTyping(peer.peerId, typing)
        typingResetJobs[peer.peerId]?.cancel()
        if (typing) {
            typingResetJobs[peer.peerId] = scope.launch {
                delay(4500L)
                conversationDao.updateTyping(peer.peerId, false)
            }
        }
    }

    private suspend fun handleIncomingTimerUpdate(peer: PeerEntity, env: WireEnvelope) {
        val seconds = (env.disappearingSeconds ?: 0L).coerceAtLeast(0L)
        conversationDao.updateDisappearingTimer(peer.peerId, seconds)
        insertSystemTimerNotice(peer.peerId, "${peer.displayName} 将阅后即焚调整为：${formatTimerDescription(seconds)}")
    }

    private suspend fun upsertPeerWithKeyCheck(
        peerId: String,
        displayName: String,
        publicKeyB64: String,
        lanHost: String?,
        lanPort: Int,
        platform: String,
        isOnline: Boolean,
        localSettings: VaultSettings
    ): PeerEntity {
        val existing = peerDao.getPeerById(peerId)
        val safety = CryptoEngine.computeSafetyNumber(
            localSettings.deviceId,
            localSettings.publicKeyB64,
            peerId,
            publicKeyB64
        )
        val shortFp = CryptoEngine.computeShortFingerprint(publicKeyB64)
        val keyChanged = existing != null &&
            existing.publicKeyB64.isNotBlank() &&
            existing.publicKeyB64 != publicKeyB64 &&
            !existing.isSelfChannel

        val updated = PeerEntity(
            peerId = peerId,
            displayName = displayName,
            publicKeyB64 = publicKeyB64,
            previousPublicKeyB64 = if (keyChanged) existing.publicKeyB64 else existing?.previousPublicKeyB64,
            safetyNumber = safety,
            shortFingerprint = shortFp,
            isVerified = if (keyChanged) false else (existing?.isVerified ?: false),
            keyChangedAlert = if (keyChanged) true else (existing?.keyChangedAlert ?: false),
            lanHost = lanHost ?: existing?.lanHost,
            lanPort = lanPort.takeIf { it in 1..65535 } ?: (existing?.lanPort ?: 42880),
            platform = platform.ifBlank { existing?.platform ?: "Android" },
            isOnline = isOnline,
            isSelfChannel = existing?.isSelfChannel ?: false,
            sendRatchetStep = existing?.sendRatchetStep ?: 0,
            recvRatchetStep = existing?.recvRatchetStep ?: 0,
            lastSeenAt = System.currentTimeMillis()
        )
        peerDao.upsertPeer(updated)
        if (keyChanged) {
            insertSystemSecurityNotice(
                peerId,
                "安全提醒：${updated.displayName} 的加密身份密钥已发生变更，请重新核对 60 位安全码指纹。"
            )
        }
        return updated
    }

    private suspend fun ensureSelfSyncChannel(settings: VaultSettings) {
        val safety = CryptoEngine.computeSafetyNumber(
            settings.deviceId,
            settings.publicKeyB64,
            SELF_VAULT_PEER_ID,
            settings.publicKeyB64
        )
        val existing = peerDao.getPeerById(SELF_VAULT_PEER_ID)
        peerDao.upsertPeer(
            PeerEntity(
                peerId = SELF_VAULT_PEER_ID,
                displayName = "我的加密同步空间",
                publicKeyB64 = settings.publicKeyB64,
                safetyNumber = safety,
                shortFingerprint = settings.shortFingerprint,
                isVerified = true,
                keyChangedAlert = false,
                lanHost = "127.0.0.1",
                lanPort = settings.lanListenPort,
                platform = "本机多端同步",
                isOnline = true,
                isSelfChannel = true,
                sendRatchetStep = existing?.sendRatchetStep ?: 0,
                recvRatchetStep = existing?.recvRatchetStep ?: 0
            )
        )
        val existingConv = conversationDao.getConversation(SELF_VAULT_PEER_ID)
        if (existingConv == null) {
            conversationDao.upsertConversation(
                ConversationEntity(
                    conversationId = SELF_VAULT_PEER_ID,
                    peerId = SELF_VAULT_PEER_ID,
                    lastMessagePreview = "端到端加密已就绪 · 支持多端同步、阅后即焚与双向撤回",
                    lastMessageTimestamp = System.currentTimeMillis(),
                    isPinned = true
                )
            )
            insertSystemSecurityNotice(
                SELF_VAULT_PEER_ID,
                "本地 SQLite WAL 加密金库已初始化（ECDH P-256 + HKDF-SHA256 + AES-256-GCM）。您可以在此记录加密备忘、测试附件/撤回/阅后即焚，或在「发现节点」连接局域网设备。"
            )
        }
    }

    private suspend fun ensureCurrentDeviceInLinkedRegistry(settings: VaultSettings) {
        val lan = lanEngine.lanStatus.value
        linkedDeviceDao.upsertDevice(
            LinkedDeviceEntity(
                deviceId = settings.deviceId,
                deviceName = "${settings.displayName}（本机）",
                platform = "Android",
                lanAddress = "${lan.localIp}:${settings.lanListenPort}",
                publicKeyFingerprint = settings.shortFingerprint,
                lastSyncedSeq = settings.syncSeq,
                lastActiveAt = System.currentTimeMillis(),
                isConnected = true
            )
        )
    }

    private suspend fun ensureConversationExists(peerId: String): ConversationEntity {
        val existing = conversationDao.getConversation(peerId)
        if (existing != null) return existing
        val created = ConversationEntity(
            conversationId = peerId,
            peerId = peerId,
            lastMessagePreview = "端到端加密会话已创建",
            lastMessageTimestamp = System.currentTimeMillis()
        )
        conversationDao.upsertConversation(created)
        return created
    }

    private suspend fun insertSystemSecurityNotice(conversationId: String, text: String) {
        val msgId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        messageDao.insertMessage(
            MessageEntity(
                messageId = msgId,
                conversationId = conversationId,
                senderId = "SYSTEM",
                isOutgoing = false,
                syncSeq = settingsStore.nextSyncSeq(),
                messageType = MessageType.SYSTEM_SECURITY,
                previewText = text,
                status = MessageStatus.READ,
                timestamp = now
            )
        )
    }

    private suspend fun insertSystemTimerNotice(conversationId: String, text: String) {
        val msgId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        messageDao.insertMessage(
            MessageEntity(
                messageId = msgId,
                conversationId = conversationId,
                senderId = "SYSTEM",
                isOutgoing = false,
                syncSeq = settingsStore.nextSyncSeq(),
                messageType = MessageType.SYSTEM_TIMER,
                previewText = text,
                status = MessageStatus.READ,
                timestamp = now
            )
        )
    }

    private suspend fun refreshConversationPreview(conversationId: String) {
        val latest = messageDao.getLatestMessage(conversationId)
        val preview = when {
            latest == null -> "暂无消息"
            latest.isRecalled -> if (latest.isOutgoing) "你撤回了一条消息" else "对方撤回了一条消息"
            else -> latest.previewText
        }
        conversationDao.updateLastMessage(
            conversationId = conversationId,
            preview = preview,
            timestamp = latest?.timestamp ?: System.currentTimeMillis()
        )
    }

    private fun startActiveTransport(settings: VaultSettings) {
        lanEngine.start(
            deviceId = settings.deviceId,
            displayName = settings.displayName,
            publicKeyB64 = settings.publicKeyB64,
            shortFingerprint = settings.shortFingerprint,
            preferredPort = settings.lanListenPort
        )
        if (settings.transportMode == TransportMode.VPS_WSS && settings.vpsRelayUrl.isNotBlank()) {
            vpsEngine.connect(
                rawUrl = settings.vpsRelayUrl,
                token = settings.vpsRelayToken,
                deviceId = settings.deviceId,
                displayName = settings.displayName,
                publicKeyB64 = settings.publicKeyB64
            )
        } else {
            vpsEngine.disconnect()
        }
    }

    private fun startDisappearingSweeper() {
        scope.launch {
            while (isActive) {
                delay(1000L)
                val expired = messageDao.getExpiredMessages(System.currentTimeMillis())
                if (expired.isNotEmpty()) {
                    val touchedConversations = mutableSetOf<String>()
                    for (m in expired) {
                        CryptoEngine.shredAttachmentFile(context, m.attachmentVaultFile)
                        messageDao.deleteMessageById(m.messageId)
                        touchedConversations.add(m.conversationId)
                    }
                    touchedConversations.forEach { refreshConversationPreview(it) }
                }
            }
        }
    }

    private fun startOutboxFlusher() {
        scope.launch {
            while (isActive) {
                delay(5000L)
                val now = System.currentTimeMillis()
                val due = pendingSyncDao.getDueEvents(now)
                if (due.isEmpty()) continue
                val settings = settingsStore.settingsFlow.first()
                for (event in due) {
                    val peer = peerDao.getPeerById(event.targetPeerId)
                    if (peer == null) {
                        pendingSyncDao.remove(event.eventId)
                        continue
                    }
                    val delivered = trySendRaw(settings, peer, event.envelopeJson)
                    if (delivered) {
                        pendingSyncDao.remove(event.eventId)
                        if (event.eventType == EnvelopeType.MSG) {
                            messageDao.updateStatus(event.eventId, MessageStatus.SENT)
                        }
                    } else if (event.retryCount >= 12) {
                        pendingSyncDao.remove(event.eventId)
                        if (event.eventType == EnvelopeType.MSG) {
                            messageDao.updateStatus(event.eventId, MessageStatus.FAILED)
                        }
                    } else {
                        val backoff = (5000L * (event.retryCount + 1)).coerceAtMost(60_000L)
                        pendingSyncDao.markRetry(event.eventId, now + backoff)
                    }
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    private fun formatTimerDescription(seconds: Long): String = when (seconds) {
        0L -> "已关闭"
        10L -> "10 秒"
        60L -> "1 分钟"
        3600L -> "1 小时"
        86400L -> "24 小时"
        else -> "${seconds} 秒"
    }
}
