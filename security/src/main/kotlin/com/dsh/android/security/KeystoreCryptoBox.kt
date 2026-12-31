package com.dsh.android.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.dsh.android.core.CryptoBox
import com.dsh.android.core.ErrorCodes
import com.dsh.android.core.SecretException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreCryptoBox(
    private val keyStoreProvider: () -> KeyStore = { loadKeyStore() }
) : CryptoBox {
    override fun encrypt(plain: ByteArray, alias: String): ByteArray {
        val key = getOrCreateKey(alias)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain)
        return iv + encrypted
    }

    override fun decrypt(cipherText: ByteArray, alias: String): ByteArray {
        if (cipherText.size <= IV_LENGTH) {
            throw SecretException(ErrorCodes.CREDENTIAL_DECRYPT_FAILED, "cipher text too short")
        }
        val key = try {
            keyStoreProvider().getKey(alias, null) as? SecretKey
        } catch (error: Exception) {
            throw SecretException(ErrorCodes.KEYSTORE_UNAVAILABLE, "keystore unavailable", error)
        } ?: throw SecretException(ErrorCodes.CREDENTIAL_DECRYPT_FAILED, "key not found")
        val iv = cipherText.copyOfRange(0, IV_LENGTH)
        val payload = cipherText.copyOfRange(IV_LENGTH, cipherText.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return try {
            cipher.doFinal(payload)
        } catch (error: Exception) {
            throw SecretException(ErrorCodes.CREDENTIAL_DECRYPT_FAILED, "decrypt failed", error)
        }
    }

    override fun deleteKey(alias: String) {
        keyStoreProvider().deleteEntry(alias)
    }

    override fun keyExists(alias: String): Boolean = keyStoreProvider().containsAlias(alias)

    private fun getOrCreateKey(alias: String): SecretKey {
        val keyStore = keyStoreProvider()
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) {
            return existing
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128

        fun loadKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }
}
