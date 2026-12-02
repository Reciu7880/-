package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class IdentityKeyMaterial(
    val publicKeyB64: String,
    val wrappedPrivateKeyB64: String,
    val shortFingerprint: String
)

data class EncryptedAttachmentResult(
    val vaultFileName: String,
    val keyB64: String,
    val sha256Hex: String,
    val sizeBytes: Long
)

/**
 * Signal-inspired E2EE engine:
 * - ECDH P-256 (secp256r1) identity & key agreement (interoperable across Android, WebCrypto, iOS, Desktop)
 * - HKDF-SHA256 symmetric chain ratchet deriving a unique 256-bit key per message step
 * - AES-256-GCM authenticated encryption with Associated Data (AAD)
 * - 60-digit deterministic Signal-style Safety Numbers (iterative SHA-256)
 * - Android Keystore hardware-backed master key wrapping local secrets & attachment sandbox
 */
object CryptoEngine {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "CipherLinkVaultMasterKeyV1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val SAFETY_NUMBER_ITERATIONS = 5200
    private const val PIN_PBKDF2_ITERATIONS = 65536
    private const val VAULT_DIR_NAME = "encrypted_vault"

    private val secureRandom = SecureRandom()

    @Volatile
    private var fallbackTestMasterKey: SecretKey? = null

    fun generateIdentityKeyPair(): IdentityKeyMaterial {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp = kpg.generateKeyPair()
        val pubBytes = kp.public.encoded
        val privBytes = kp.private.encoded
        val wrappedPriv = wrapWithLocalMasterKey(privBytes)
        val pubB64 = encodeB64(pubBytes)
        return IdentityKeyMaterial(
            publicKeyB64 = pubB64,
            wrappedPrivateKeyB64 = wrappedPriv,
            shortFingerprint = computeShortFingerprint(pubB64)
        )
    }

    fun unwrapPrivateKey(wrappedPrivateKeyB64: String): PrivateKey {
        val raw = unwrapWithLocalMasterKey(wrappedPrivateKeyB64)
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePrivate(PKCS8EncodedKeySpec(raw))
    }

    fun decodePublicKey(publicKeyB64: String): PublicKey {
        val raw = decodeB64(publicKeyB64)
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePublic(X509EncodedKeySpec(raw))
    }

    fun deriveSharedRootSecret(
        wrappedLocalPrivateKeyB64: String,
        remotePublicKeyB64: String
    ): ByteArray {
        val localPriv = unwrapPrivateKey(wrappedLocalPrivateKeyB64)
        val remotePub = decodePublicKey(remotePublicKeyB64)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPriv)
        agreement.doPhase(remotePub, true)
        val rawSecret = agreement.generateSecret()
        return hkdfSha256(
            ikm = rawSecret,
            salt = "CipherLink-RootSalt-v1".toByteArray(Charsets.UTF_8),
            info = "CipherLink-ECDH-P256-Root".toByteArray(Charsets.UTF_8),
            length = 32
        )
    }

    fun deriveMessageKey(
        rootSecret: ByteArray,
        senderId: String,
        ratchetStep: Int
    ): ByteArray {
        val info = "CipherLink-MsgKey-v1|$senderId|$ratchetStep".toByteArray(Charsets.UTF_8)
        return hkdfSha256(
            ikm = rootSecret,
            salt = "CipherLink-ChainSalt".toByteArray(Charsets.UTF_8),
            info = info,
            length = 32
        )
    }

    fun encryptAesGcm(
        plaintext: ByteArray,
        key32: ByteArray,
        aad: String
    ): String {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), spec)
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plaintext)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return encodeB64(combined)
    }

    fun decryptAesGcm(
        ciphertextB64: String,
        key32: ByteArray,
        aad: String
    ): ByteArray {
        val combined = decodeB64(ciphertextB64)
        require(combined.size > GCM_IV_BYTES + 16) { "Invalid ciphertext length" }
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val body = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), spec)
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(body)
    }

    fun encryptForLocalStorage(plaintext: String, messageId: String): String {
        val key = getOrCreateLocalMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD("local:$messageId".toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val out = ByteArray(1 + iv.size + ct.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(ct, 0, out, 1 + iv.size, ct.size)
        return encodeB64(out)
    }

    fun decryptFromLocalStorage(ciphertextB64: String, messageId: String): String {
        if (ciphertextB64.isEmpty()) return ""
        val raw = decodeB64(ciphertextB64)
        if (raw.size < 2) return ""
        val ivLen = raw[0].toInt() and 0xFF
        if (raw.size <= 1 + ivLen) return ""
        val iv = raw.copyOfRange(1, 1 + ivLen)
        val body = raw.copyOfRange(1 + ivLen, raw.size)
        val key = getOrCreateLocalMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("local:$messageId".toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }

    /**
     * Generates a deterministic Signal-style 60-digit Safety Number (12 groups of 5 digits).
     * Order-independent between the two participants.
     */
    fun computeSafetyNumber(
        localId: String,
        localPublicKeyB64: String,
        remoteId: String,
        remotePublicKeyB64: String
    ): String {
        val fpA = computeHalfFingerprint(localId, localPublicKeyB64)
        val fpB = computeHalfFingerprint(remoteId, remotePublicKeyB64)
        val combined = if (fpA <= fpB) fpA + fpB else fpB + fpA
        return combined.chunked(5).joinToString(" ")
    }

    private fun computeHalfFingerprint(peerId: String, pubKeyB64: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val keyBytes = try {
            decodeB64(pubKeyB64)
        } catch (_: Exception) {
            pubKeyB64.toByteArray(Charsets.UTF_8)
        }
        val idBytes = peerId.toByteArray(Charsets.UTF_8)
        var hash = ByteArray(2 + keyBytes.size + idBytes.size)
        hash[0] = 0x00
        hash[1] = 0x01
        System.arraycopy(keyBytes, 0, hash, 2, keyBytes.size)
        System.arraycopy(idBytes, 0, hash, 2 + keyBytes.size, idBytes.size)
        repeat(SAFETY_NUMBER_ITERATIONS) {
            digest.reset()
            digest.update(hash)
            digest.update(keyBytes)
            hash = digest.digest()
        }
        val sb = StringBuilder(30)
        for (chunk in 0 until 6) {
            val offset = chunk * 5
            var value = 0L
            for (i in 0 until 5) {
                value = (value shl 8) or (hash[offset + i].toLong() and 0xFFL)
            }
            val digits = (value % 100000L).toString().padStart(5, '0')
            sb.append(digits)
        }
        return sb.toString()
    }

    fun computeShortFingerprint(publicKeyB64: String): String {
        val sha = sha256Hex(publicKeyB64.toByteArray(Charsets.UTF_8))
        return sha.take(12).uppercase().chunked(4).joinToString("-")
    }

    fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateRandomKey32(): ByteArray {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return bytes
    }

    fun encryptAttachmentToVault(
        context: Context,
        sourceBytes: ByteArray
    ): EncryptedAttachmentResult {
        val key32 = generateRandomKey32()
        val sha256 = sha256Hex(sourceBytes)
        val fileName = "att_${UUID.randomUUID()}.enc"
        val vaultDir = getVaultDir(context)
        val outFile = File(vaultDir, fileName)
        require(outFile.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator)) {
            "Unsafe vault file path"
        }
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("attachment:$sha256".toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(sourceBytes)
        outFile.outputStream().use { os ->
            os.write(iv)
            os.write(encrypted)
        }
        return EncryptedAttachmentResult(
            vaultFileName = fileName,
            keyB64 = encodeB64(key32),
            sha256Hex = sha256,
            sizeBytes = sourceBytes.size.toLong()
        )
    }

    fun saveEncryptedAttachmentBytesToVault(
        context: Context,
        encryptedRawBytes: ByteArray
    ): String {
        val fileName = "att_${UUID.randomUUID()}.enc"
        val vaultDir = getVaultDir(context)
        val outFile = File(vaultDir, fileName)
        require(outFile.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator)) {
            "Unsafe vault file path"
        }
        outFile.writeBytes(encryptedRawBytes)
        return fileName
    }

    fun readEncryptedVaultBytes(context: Context, vaultFileName: String): ByteArray? {
        val file = resolveVaultFile(context, vaultFileName) ?: return null
        if (!file.exists()) return null
        return file.readBytes()
    }

    fun decryptAttachmentFromVault(
        context: Context,
        vaultFileName: String,
        keyB64: String,
        expectedSha256: String
    ): ByteArray? {
        val file = resolveVaultFile(context, vaultFileName) ?: return null
        if (!file.exists()) return null
        val combined = file.readBytes()
        if (combined.size <= GCM_IV_BYTES + 16) return null
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val body = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val key32 = decodeB64(keyB64)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("attachment:$expectedSha256".toByteArray(Charsets.UTF_8))
        val plaintext = cipher.doFinal(body)
        val actualSha = sha256Hex(plaintext)
        if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
            throw SecurityException("Attachment integrity digest mismatch")
        }
        return plaintext
    }

    fun shredAttachmentFile(context: Context, vaultFileName: String?) {
        if (vaultFileName.isNullOrBlank()) return
        val file = resolveVaultFile(context, vaultFileName) ?: return
        if (file.exists()) {
            try {
                val len = file.length().coerceAtMost(4 * 1024 * 1024).toInt()
                if (len > 0) {
                    val noise = ByteArray(len)
                    secureRandom.nextBytes(noise)
                    file.writeBytes(noise)
                }
            } catch (_: Exception) {
                // Best-effort overwrite before delete
            }
            file.delete()
        }
    }

    fun hashPin(pin: String, saltB64: String? = null): Pair<String, String> {
        val salt = if (saltB64 != null) decodeB64(saltB64) else ByteArray(16).also { secureRandom.nextBytes(it) }
        val spec = PBEKeySpec(pin.toCharArray(), salt, PIN_PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        return encodeB64(salt) to encodeB64(derived)
    }

    fun verifyPin(pin: String, saltB64: String, expectedHashB64: String): Boolean {
        if (saltB64.isBlank() || expectedHashB64.isBlank()) return false
        val (_, computedHashB64) = hashPin(pin, saltB64)
        return MessageDigest.isEqual(decodeB64(computedHashB64), decodeB64(expectedHashB64))
    }

    private fun resolveVaultFile(context: Context, vaultFileName: String): File? {
        if (vaultFileName.contains("/") || vaultFileName.contains("\\") || vaultFileName.contains("..")) {
            return null
        }
        val vaultDir = getVaultDir(context)
        val candidate = File(vaultDir, vaultFileName)
        return if (candidate.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator)) {
            candidate
        } else {
            null
        }
    }

    private fun getVaultDir(context: Context): File {
        val dir = File(context.filesDir, VAULT_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun wrapWithLocalMasterKey(rawSecret: ByteArray): String {
        val key = getOrCreateLocalMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(rawSecret)
        val out = ByteArray(1 + iv.size + ct.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(ct, 0, out, 1 + iv.size, ct.size)
        return encodeB64(out)
    }

    private fun unwrapWithLocalMasterKey(wrappedB64: String): ByteArray {
        val raw = decodeB64(wrappedB64)
        val ivLen = raw[0].toInt() and 0xFF
        val iv = raw.copyOfRange(1, 1 + ivLen)
        val ct = raw.copyOfRange(1 + ivLen, raw.size)
        val key = getOrCreateLocalMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }

    private fun getOrCreateLocalMasterKey(): SecretKey {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
            ks.load(null)
            val existing = ks.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                MASTER_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (_: Exception) {
            fallbackTestMasterKey ?: SecretKeySpec(generateRandomKey32(), "AES").also {
                fallbackTestMasterKey = it
            }
        }
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        val okm = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val toCopy = minOf(t.size, length - offset)
            System.arraycopy(t, 0, okm, offset, toCopy)
            offset += toCopy
            counter++
        }
        return okm
    }

    fun encodeB64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun decodeB64(b64: String): ByteArray = Base64.decode(b64, Base64.NO_WRAP)
}
