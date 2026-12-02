package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.crypto.CryptoEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.cipherLinkDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cipherlink_settings"
)

enum class TransportMode {
    LAN_P2P,
    VPS_WSS
}

data class VaultSettings(
    val deviceId: String = "",
    val displayName: String = "",
    val publicKeyB64: String = "",
    val wrappedPrivateKeyB64: String = "",
    val shortFingerprint: String = "",
    val lanListenPort: Int = 42880,
    val transportMode: TransportMode = TransportMode.LAN_P2P,
    val vpsRelayUrl: String = "",
    val vpsRelayToken: String = "",
    val flagSecureEnabled: Boolean = false,
    val readReceiptsEnabled: Boolean = true,
    val typingIndicatorsEnabled: Boolean = true,
    val appLockEnabled: Boolean = false,
    val pinSaltB64: String = "",
    val pinHashB64: String = "",
    val autoLockSeconds: Int = 60,
    val syncSeq: Long = 0L,
    val onboardingComplete: Boolean = false
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val PUBLIC_KEY_B64 = stringPreferencesKey("public_key_b64")
        val WRAPPED_PRIVATE_KEY_B64 = stringPreferencesKey("wrapped_private_key_b64")
        val SHORT_FINGERPRINT = stringPreferencesKey("short_fingerprint")
        val LAN_LISTEN_PORT = intPreferencesKey("lan_listen_port")
        val TRANSPORT_MODE = stringPreferencesKey("transport_mode")
        val VPS_RELAY_URL = stringPreferencesKey("vps_relay_url")
        val VPS_RELAY_TOKEN = stringPreferencesKey("vps_relay_token")
        val FLAG_SECURE_ENABLED = booleanPreferencesKey("flag_secure_opt_in")
        val READ_RECEIPTS_ENABLED = booleanPreferencesKey("read_receipts_enabled")
        val TYPING_INDICATORS_ENABLED = booleanPreferencesKey("typing_indicators_enabled")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val PIN_SALT_B64 = stringPreferencesKey("pin_salt_b64")
        val PIN_HASH_B64 = stringPreferencesKey("pin_hash_b64")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val SYNC_SEQ = longPreferencesKey("sync_seq")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
    }

    val settingsFlow: Flow<VaultSettings> = context.cipherLinkDataStore.data.map { prefs ->
        VaultSettings(
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            displayName = prefs[Keys.DISPLAY_NAME] ?: defaultDeviceName(),
            publicKeyB64 = prefs[Keys.PUBLIC_KEY_B64] ?: "",
            wrappedPrivateKeyB64 = prefs[Keys.WRAPPED_PRIVATE_KEY_B64] ?: "",
            shortFingerprint = prefs[Keys.SHORT_FINGERPRINT] ?: "",
            lanListenPort = prefs[Keys.LAN_LISTEN_PORT] ?: 42880,
            transportMode = runCatching {
                TransportMode.valueOf(prefs[Keys.TRANSPORT_MODE] ?: TransportMode.LAN_P2P.name)
            }.getOrDefault(TransportMode.LAN_P2P),
            vpsRelayUrl = prefs[Keys.VPS_RELAY_URL] ?: "",
            vpsRelayToken = prefs[Keys.VPS_RELAY_TOKEN] ?: "",
            flagSecureEnabled = prefs[Keys.FLAG_SECURE_ENABLED] ?: false,
            readReceiptsEnabled = prefs[Keys.READ_RECEIPTS_ENABLED] ?: true,
            typingIndicatorsEnabled = prefs[Keys.TYPING_INDICATORS_ENABLED] ?: true,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            pinSaltB64 = prefs[Keys.PIN_SALT_B64] ?: "",
            pinHashB64 = prefs[Keys.PIN_HASH_B64] ?: "",
            autoLockSeconds = prefs[Keys.AUTO_LOCK_SECONDS] ?: 60,
            syncSeq = prefs[Keys.SYNC_SEQ] ?: 0L,
            onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false
        )
    }

    suspend fun ensureIdentityInitialized(): VaultSettings {
        val current = settingsFlow.first()
        if (current.deviceId.isNotBlank() && current.publicKeyB64.isNotBlank()) {
            return current
        }
        val newId = "cl-${UUID.randomUUID().toString().take(8)}"
        val keyMaterial = CryptoEngine.generateIdentityKeyPair()
        val defaultName = defaultDeviceName()
        context.cipherLinkDataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = newId
            prefs[Keys.DISPLAY_NAME] = defaultName
            prefs[Keys.PUBLIC_KEY_B64] = keyMaterial.publicKeyB64
            prefs[Keys.WRAPPED_PRIVATE_KEY_B64] = keyMaterial.wrappedPrivateKeyB64
            prefs[Keys.SHORT_FINGERPRINT] = keyMaterial.shortFingerprint
            prefs[Keys.LAN_LISTEN_PORT] = 42880
            prefs[Keys.FLAG_SECURE_ENABLED] = false
            prefs[Keys.READ_RECEIPTS_ENABLED] = true
            prefs[Keys.TYPING_INDICATORS_ENABLED] = true
        }
        return settingsFlow.first()
    }

    suspend fun rotateIdentityKey(): VaultSettings {
        val keyMaterial = CryptoEngine.generateIdentityKeyPair()
        context.cipherLinkDataStore.edit { prefs ->
            prefs[Keys.PUBLIC_KEY_B64] = keyMaterial.publicKeyB64
            prefs[Keys.WRAPPED_PRIVATE_KEY_B64] = keyMaterial.wrappedPrivateKeyB64
            prefs[Keys.SHORT_FINGERPRINT] = keyMaterial.shortFingerprint
        }
        return settingsFlow.first()
    }

    suspend fun nextSyncSeq(): Long {
        var next = 1L
        context.cipherLinkDataStore.edit { prefs ->
            next = (prefs[Keys.SYNC_SEQ] ?: 0L) + 1L
            prefs[Keys.SYNC_SEQ] = next
        }
        return next
    }

    suspend fun updateDisplayName(name: String) {
        val trimmed = name.trim().take(32)
        if (trimmed.isEmpty()) return
        context.cipherLinkDataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = trimmed
            prefs[Keys.ONBOARDING_COMPLETE] = true
        }
    }

    suspend fun updateTransportConfig(
        mode: TransportMode,
        lanPort: Int,
        vpsUrl: String,
        vpsToken: String
    ) {
        context.cipherLinkDataStore.edit { prefs ->
            prefs[Keys.TRANSPORT_MODE] = mode.name
            prefs[Keys.LAN_LISTEN_PORT] = lanPort.coerceIn(1024, 65535)
            prefs[Keys.VPS_RELAY_URL] = vpsUrl.trim()
            prefs[Keys.VPS_RELAY_TOKEN] = vpsToken.trim()
        }
    }

    suspend fun updatePrivacyPreferences(
        flagSecure: Boolean? = null,
        readReceipts: Boolean? = null,
        typingIndicators: Boolean? = null
    ) {
        context.cipherLinkDataStore.edit { prefs ->
            flagSecure?.let { prefs[Keys.FLAG_SECURE_ENABLED] = it }
            readReceipts?.let { prefs[Keys.READ_RECEIPTS_ENABLED] = it }
            typingIndicators?.let { prefs[Keys.TYPING_INDICATORS_ENABLED] = it }
        }
    }

    suspend fun configureAppLockPin(pin: String) {
        val (saltB64, hashB64) = CryptoEngine.hashPin(pin)
        context.cipherLinkDataStore.edit { prefs ->
            prefs[Keys.PIN_SALT_B64] = saltB64
            prefs[Keys.PIN_HASH_B64] = hashB64
            prefs[Keys.APP_LOCK_ENABLED] = true
        }
    }

    suspend fun disableAppLock() {
        context.cipherLinkDataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = false
            prefs[Keys.PIN_SALT_B64] = ""
            prefs[Keys.PIN_HASH_B64] = ""
        }
    }

    suspend fun verifyAppLockPin(pin: String): Boolean {
        val s = settingsFlow.first()
        return CryptoEngine.verifyPin(pin, s.pinSaltB64, s.pinHashB64)
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.take(20)?.trim().orEmpty()
        return if (model.isNotBlank()) "Android-$model" else "密信节点"
    }
}
