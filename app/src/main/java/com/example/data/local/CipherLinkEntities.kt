package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object MessageType {
    const val TEXT = "TEXT"
    const val IMAGE = "IMAGE"
    const val FILE = "FILE"
    const val SYSTEM_SECURITY = "SYSTEM_SECURITY"
    const val SYSTEM_TIMER = "SYSTEM_TIMER"
}

object MessageStatus {
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"
    const val READ = "READ"
    const val FAILED = "FAILED"
}

@Entity(
    tableName = "peers",
    indices = [Index(value = ["peerId"], unique = true)]
)
data class PeerEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val publicKeyB64: String,
    val previousPublicKeyB64: String? = null,
    val safetyNumber: String,
    val shortFingerprint: String,
    val isVerified: Boolean = false,
    val keyChangedAlert: Boolean = false,
    val lanHost: String? = null,
    val lanPort: Int = 42880,
    val platform: String = "Android",
    val isOnline: Boolean = false,
    val isSelfChannel: Boolean = false,
    val sendRatchetStep: Int = 0,
    val recvRatchetStep: Int = 0,
    val lastSeenAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["lastMessageTimestamp"]),
        Index(value = ["isPinned"])
    ]
)
data class ConversationEntity(
    @PrimaryKey val conversationId: String,
    val peerId: String,
    val lastMessagePreview: String = "",
    val lastMessageTimestamp: Long = System.currentTimeMillis(),
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val disappearingSeconds: Long = 0L,
    val isTyping: Boolean = false
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["conversationId", "timestamp"]),
        Index(value = ["syncSeq"]),
        Index(value = ["expiresAt"])
    ]
)
data class MessageEntity(
    @PrimaryKey val messageId: String,
    val conversationId: String,
    val senderId: String,
    val isOutgoing: Boolean,
    val syncSeq: Long,
    val ratchetStep: Int = 0,
    val messageType: String = MessageType.TEXT,
    val ciphertextB64: String = "",
    val previewText: String = "",
    val isRecalled: Boolean = false,
    val recalledAt: Long? = null,
    val status: String = MessageStatus.SENDING,
    val attachmentVaultFile: String? = null,
    val attachmentKeyB64: String? = null,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val attachmentSize: Long = 0L,
    val attachmentSha256: String? = null,
    val disappearingSeconds: Long = 0L,
    val expiresAt: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "linked_devices",
    indices = [Index(value = ["deviceId"], unique = true)]
)
data class LinkedDeviceEntity(
    @PrimaryKey val deviceId: String,
    val deviceName: String,
    val platform: String,
    val lanAddress: String,
    val publicKeyFingerprint: String,
    val lastSyncedSeq: Long = 0L,
    val lastActiveAt: Long = System.currentTimeMillis(),
    val isConnected: Boolean = false
)

@Entity(
    tableName = "pending_sync_events",
    indices = [Index(value = ["targetPeerId", "createdAt"])]
)
data class PendingSyncEventEntity(
    @PrimaryKey val eventId: String,
    val targetPeerId: String,
    val eventType: String,
    val envelopeJson: String,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val nextRetryAt: Long = System.currentTimeMillis()
)

data class ConversationWithPeer(
    val conversation: ConversationEntity,
    val peer: PeerEntity
)
