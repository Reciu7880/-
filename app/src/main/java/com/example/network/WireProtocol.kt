package com.example.network

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object EnvelopeType {
    const val HANDSHAKE = "HANDSHAKE"
    const val MSG = "MSG"
    const val RECALL = "RECALL"
    const val RECEIPT = "RECEIPT"
    const val TYPING = "TYPING"
    const val TIMER_UPDATE = "TIMER_UPDATE"
    const val SYNC_DELTA_REQ = "SYNC_DELTA_REQ"
    const val SYNC_DELTA_RES = "SYNC_DELTA_RES"
    const val VPS_REGISTER = "VPS_REGISTER"
}

/**
 * Open cross-platform CipherLink v1 JSON wire envelope.
 * Identical framing across LAN TCP sockets and VPS WebSocket relay so
 * Android, Desktop, Web, and iOS clients interoperate without protocol translation.
 */
@JsonClass(generateAdapter = true)
data class WireEnvelope(
    val protocolVersion: Int = 1,
    val envelopeId: String,
    val type: String,
    val senderId: String,
    val senderName: String,
    val senderPlatform: String = "Android",
    val senderPublicKeyB64: String,
    val senderLanPort: Int = 42880,
    val recipientId: String,
    val syncSeq: Long = 0L,
    val ratchetStep: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val encryptedPayloadB64: String? = null,
    val targetMessageId: String? = null,
    val receiptState: String? = null,
    val isTyping: Boolean? = null,
    val disappearingSeconds: Long? = null
)

@JsonClass(generateAdapter = true)
data class DecryptedMessagePayload(
    val messageId: String,
    val messageType: String,
    val text: String,
    val disappearingSeconds: Long = 0L,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val attachmentSize: Long = 0L,
    val attachmentKeyB64: String? = null,
    val attachmentSha256: String? = null,
    val attachmentCiphertextB64: String? = null
)

@JsonClass(generateAdapter = true)
data class LanBeaconPacket(
    val magic: String = "CIPHERLINK_V1",
    val deviceId: String,
    val displayName: String,
    val platform: String = "Android",
    val tcpPort: Int,
    val publicKeyB64: String,
    val shortFingerprint: String
)

@JsonClass(generateAdapter = true)
data class PeerInviteCard(
    val v: Int = 1,
    val id: String,
    val name: String,
    val platform: String = "Android",
    val host: String,
    val port: Int,
    val pubKey: String
)

data class DiscoveredLanPeer(
    val deviceId: String,
    val displayName: String,
    val platform: String,
    val host: String,
    val port: Int,
    val publicKeyB64: String,
    val shortFingerprint: String,
    val discoveredAt: Long = System.currentTimeMillis()
)

data class IncomingWirePacket(
    val remoteHost: String,
    val envelope: WireEnvelope,
    val viaVps: Boolean
)

object WireJsonCodec {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val envelopeAdapter = moshi.adapter(WireEnvelope::class.java)
    private val payloadAdapter = moshi.adapter(DecryptedMessagePayload::class.java)
    private val beaconAdapter = moshi.adapter(LanBeaconPacket::class.java)
    private val inviteAdapter = moshi.adapter(PeerInviteCard::class.java)

    fun encodeEnvelope(envelope: WireEnvelope): String = envelopeAdapter.toJson(envelope)

    fun decodeEnvelope(json: String): WireEnvelope? = runCatching {
        envelopeAdapter.fromJson(json)
    }.getOrNull()

    fun encodePayload(payload: DecryptedMessagePayload): String = payloadAdapter.toJson(payload)

    fun decodePayload(json: String): DecryptedMessagePayload? = runCatching {
        payloadAdapter.fromJson(json)
    }.getOrNull()

    fun encodeBeacon(beacon: LanBeaconPacket): String = beaconAdapter.toJson(beacon)

    fun decodeBeacon(json: String): LanBeaconPacket? = runCatching {
        beaconAdapter.fromJson(json)
    }.getOrNull()

    fun encodeInviteCard(card: PeerInviteCard): String = inviteAdapter.toJson(card)

    fun decodeInviteCard(json: String): PeerInviteCard? = runCatching {
        inviteAdapter.fromJson(json.trim())
    }.getOrNull()

    fun sampleProtocolSpecJson(): String = """
{
  "protocolVersion": 1,
  "envelopeId": "uuid-v4",
  "type": "MSG | RECALL | RECEIPT | TYPING | TIMER_UPDATE | HANDSHAKE",
  "senderId": "cl-a1b2c3d4",
  "senderPlatform": "Android | Desktop | Web | iOS",
  "senderPublicKeyB64": "<ECDH-P256-SPKI-Base64>",
  "recipientId": "cl-e5f6g7h8",
  "syncSeq": 42,
  "ratchetStep": 7,
  "encryptedPayloadB64": "<AES-256-GCM(IV||CT||TAG)>"
}
    """.trimIndent()
}
