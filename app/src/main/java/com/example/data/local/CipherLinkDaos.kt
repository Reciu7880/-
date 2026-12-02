package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers ORDER BY isSelfChannel DESC, isOnline DESC, lastSeenAt DESC")
    fun observeAllPeers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE peerId = :peerId LIMIT 1")
    fun observePeer(peerId: String): Flow<PeerEntity?>

    @Query("SELECT * FROM peers WHERE peerId = :peerId LIMIT 1")
    suspend fun getPeerById(peerId: String): PeerEntity?

    @Query("SELECT * FROM peers WHERE lanHost = :host AND lanPort = :port LIMIT 1")
    suspend fun getPeerByEndpoint(host: String, port: Int): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: PeerEntity)

    @Query("UPDATE peers SET isOnline = :online, lastSeenAt = :lastSeenAt WHERE peerId = :peerId")
    suspend fun updateOnlineStatus(peerId: String, online: Boolean, lastSeenAt: Long = System.currentTimeMillis())

    @Query("UPDATE peers SET isVerified = :verified, keyChangedAlert = 0 WHERE peerId = :peerId")
    suspend fun markVerified(peerId: String, verified: Boolean)

    @Query("UPDATE peers SET sendRatchetStep = sendRatchetStep + 1 WHERE peerId = :peerId")
    suspend fun incrementSendRatchet(peerId: String)

    @Query("UPDATE peers SET recvRatchetStep = :step WHERE peerId = :peerId")
    suspend fun updateRecvRatchet(peerId: String, step: Int)

    @Query("SELECT COUNT(*) FROM peers")
    fun observePeerCount(): Flow<Int>
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY isPinned DESC, lastMessageTimestamp DESC")
    fun observeAllConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE conversationId = :conversationId LIMIT 1")
    fun observeConversation(conversationId: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE conversationId = :conversationId LIMIT 1")
    suspend fun getConversation(conversationId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("UPDATE conversations SET lastMessagePreview = :preview, lastMessageTimestamp = :timestamp WHERE conversationId = :conversationId")
    suspend fun updateLastMessage(conversationId: String, preview: String, timestamp: Long)

    @Query("UPDATE conversations SET unreadCount = unreadCount + 1 WHERE conversationId = :conversationId")
    suspend fun incrementUnread(conversationId: String)

    @Query("UPDATE conversations SET unreadCount = 0 WHERE conversationId = :conversationId")
    suspend fun clearUnread(conversationId: String)

    @Query("UPDATE conversations SET disappearingSeconds = :seconds WHERE conversationId = :conversationId")
    suspend fun updateDisappearingTimer(conversationId: String, seconds: Long)

    @Query("UPDATE conversations SET isTyping = :typing WHERE conversationId = :conversationId")
    suspend fun updateTyping(conversationId: String, typing: Boolean)

    @Query("UPDATE conversations SET isPinned = :pinned WHERE conversationId = :conversationId")
    suspend fun updatePinned(conversationId: String, pinned: Boolean)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE messageId = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND previewText LIKE '%' || :query || '%' AND isRecalled = 0 ORDER BY timestamp DESC LIMIT 50")
    suspend fun searchInConversation(conversationId: String, query: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE previewText LIKE '%' || :query || '%' AND isRecalled = 0 ORDER BY timestamp DESC LIMIT 50")
    suspend fun searchGlobal(query: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE messageId = :messageId")
    suspend fun updateStatus(messageId: String, status: String)

    @Query("UPDATE messages SET status = :status WHERE conversationId = :conversationId AND isOutgoing = 1 AND status != 'READ' AND timestamp <= :upToTimestamp")
    suspend fun markOutgoingUpToStatus(conversationId: String, status: String, upToTimestamp: Long)

    @Query(
        """
        UPDATE messages 
        SET isRecalled = 1, 
            recalledAt = :recalledAt, 
            ciphertextB64 = '', 
            previewText = '', 
            attachmentVaultFile = NULL, 
            attachmentKeyB64 = NULL, 
            attachmentName = NULL, 
            attachmentMime = NULL, 
            attachmentSize = 0, 
            attachmentSha256 = NULL 
        WHERE messageId = :messageId
        """
    )
    suspend fun markRecalledAndWipe(messageId: String, recalledAt: Long)

    @Query("SELECT * FROM messages WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun getExpiredMessages(now: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND isOutgoing = 0 AND disappearingSeconds > 0 AND expiresAt IS NULL")
    suspend fun getUnreadDisappearingMessages(conversationId: String): List<MessageEntity>

    @Query("UPDATE messages SET expiresAt = :expiresAt WHERE messageId = :messageId")
    suspend fun setExpiresAt(messageId: String, expiresAt: Long)

    @Query("DELETE FROM messages WHERE messageId = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("SELECT * FROM messages WHERE syncSeq > :afterSeq ORDER BY syncSeq ASC LIMIT 200")
    suspend fun getMessagesAfterSyncSeq(afterSeq: Long): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages")
    fun observeTotalMessageCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM messages WHERE attachmentVaultFile IS NOT NULL")
    fun observeAttachmentCount(): Flow<Int>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestMessage(conversationId: String): MessageEntity?

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()
}

@Dao
interface LinkedDeviceDao {
    @Query("SELECT * FROM linked_devices ORDER BY isConnected DESC, lastActiveAt DESC")
    fun observeLinkedDevices(): Flow<List<LinkedDeviceEntity>>

    @Query("SELECT * FROM linked_devices")
    suspend fun getAllLinkedDevices(): List<LinkedDeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: LinkedDeviceEntity)

    @Query("UPDATE linked_devices SET lastSyncedSeq = :seq, lastActiveAt = :now, isConnected = :connected WHERE deviceId = :deviceId")
    suspend fun updateSyncProgress(deviceId: String, seq: Long, connected: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM linked_devices WHERE deviceId = :deviceId")
    suspend fun removeDevice(deviceId: String)
}

@Dao
interface PendingSyncEventDao {
    @Query("SELECT * FROM pending_sync_events ORDER BY createdAt ASC")
    fun observePendingEvents(): Flow<List<PendingSyncEventEntity>>

    @Query("SELECT COUNT(*) FROM pending_sync_events")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM pending_sync_events WHERE nextRetryAt <= :now ORDER BY createdAt ASC LIMIT 50")
    suspend fun getDueEvents(now: Long): List<PendingSyncEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(event: PendingSyncEventEntity)

    @Query("DELETE FROM pending_sync_events WHERE eventId = :eventId")
    suspend fun remove(eventId: String)

    @Query("UPDATE pending_sync_events SET retryCount = retryCount + 1, nextRetryAt = :nextRetryAt WHERE eventId = :eventId")
    suspend fun markRetry(eventId: String, nextRetryAt: Long)

    @Query("DELETE FROM pending_sync_events")
    suspend fun clearAll()
}
