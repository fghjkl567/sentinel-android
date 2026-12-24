package dev.sentinel.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

internal enum class KeySlot(val alias: String) {
    JOURNAL("sentinel_vault_aes_gcm_v1"),
    VAULT_PEPPER("sentinel.vault.pin-pepper.v1"),
    LOCK_VERIFIER("sentinel.app-lock.hmac.v1"),
    API_KEYS("sentinel_api_keys_aes_gcm_v1"),
    CELL_CACHE("sentinel_cell_cache_aes_gcm_v1")
}

// Reads must never provision a replacement for a lost key.
internal interface KeyStoreBridge {
    fun read(slot: KeySlot): SecretKey?
    fun create(slot: KeySlot): SecretKey
    fun delete(slot: KeySlot)
    fun contains(slot: KeySlot): Boolean
}

/** A provider can return from delete without removing the key. Reads never provision keys. */
internal fun KeyStoreBridge.revoke(slot: KeySlot): Boolean {
    delete(slot)
    return !contains(slot) && read(slot) == null
}

internal object AndroidKeyStoreBridge : KeyStoreBridge {
    private const val PROVIDER = "AndroidKeyStore"
    private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun read(slot: KeySlot) = store().getKey(slot.alias, null) as? SecretKey
    override fun contains(slot: KeySlot) = store().containsAlias(slot.alias)

    override fun delete(slot: KeySlot) {
        val keys = store()
        if (keys.containsAlias(slot.alias)) keys.deleteEntry(slot.alias)
    }

    override fun create(slot: KeySlot): SecretKey {
        val generator = when (slot) {
            KeySlot.JOURNAL, KeySlot.API_KEYS, KeySlot.CELL_CACHE -> KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply {
                init(KeyGenParameterSpec.Builder(slot.alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build())
            }
            KeySlot.VAULT_PEPPER, KeySlot.LOCK_VERIFIER ->
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply {
                    init(KeyGenParameterSpec.Builder(slot.alias,
                        KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build())
                }
        }
        return generator.generateKey()
    }
}
