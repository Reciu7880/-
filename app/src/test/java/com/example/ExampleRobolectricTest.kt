package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.crypto.CryptoEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches CipherLink branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("密信 CipherLink", appName)
    }

    @Test
    fun `ecdh hkdf aes gcm roundtrip and safety number symmetry`() {
        val alice = CryptoEngine.generateIdentityKeyPair()
        val bob = CryptoEngine.generateIdentityKeyPair()

        val rootAlice = CryptoEngine.deriveSharedRootSecret(alice.wrappedPrivateKeyB64, bob.publicKeyB64)
        val rootBob = CryptoEngine.deriveSharedRootSecret(bob.wrappedPrivateKeyB64, alice.publicKeyB64)
        assertTrue("ECDH derived roots must match", rootAlice.contentEquals(rootBob))

        val keyAlice = CryptoEngine.deriveMessageKey(rootAlice, "alice", 1)
        val keyBob = CryptoEngine.deriveMessageKey(rootBob, "alice", 1)
        val aad = "alice|bob|msg-1|1"
        val ct = CryptoEngine.encryptAesGcm("端到端加密消息测试".toByteArray(Charsets.UTF_8), keyAlice, aad)
        val pt = String(CryptoEngine.decryptAesGcm(ct, keyBob, aad), Charsets.UTF_8)
        assertEquals("端到端加密消息测试", pt)

        val safetyA = CryptoEngine.computeSafetyNumber("alice", alice.publicKeyB64, "bob", bob.publicKeyB64)
        val safetyB = CryptoEngine.computeSafetyNumber("bob", bob.publicKeyB64, "alice", alice.publicKeyB64)
        assertEquals(safetyA, safetyB)
        assertEquals(60, safetyA.filter { it.isDigit() }.length)
    }

    @Test
    fun `pbkdf2 pin hashing verifies correctly`() {
        val (salt, hash) = CryptoEngine.hashPin("258369")
        assertTrue(CryptoEngine.verifyPin("258369", salt, hash))
        assertFalse(CryptoEngine.verifyPin("000000", salt, hash))
    }
}
