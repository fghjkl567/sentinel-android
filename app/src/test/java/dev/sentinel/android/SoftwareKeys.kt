package dev.sentinel.android

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A fresh instance per test, shared by stores simulating a process restart. */
internal class SoftwareKeys : KeyStoreBridge {
    private val entries = mutableMapOf<KeySlot, SecretKey>()

    override fun read(slot: KeySlot) = entries[slot]
    override fun contains(slot: KeySlot) = slot in entries
    override fun delete(slot: KeySlot) { entries.remove(slot) }

    override fun create(slot: KeySlot): SecretKey {
        check(!contains(slot)) { "Unexpected key replacement" }
        val algorithm = if (slot == KeySlot.JOURNAL || slot == KeySlot.API_KEYS || slot == KeySlot.CELL_CACHE) "AES" else "HmacSHA256"
        return KeyGenerator.getInstance(algorithm).run {
            init(256)
            generateKey().also { entries[slot] = it }
        }
    }
}
