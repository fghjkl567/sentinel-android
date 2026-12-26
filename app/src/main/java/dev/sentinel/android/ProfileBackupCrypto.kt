package dev.sentinel.android

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable passphrase-encrypted backup container (.sprofile) using PBKDF2-HMAC-SHA256 + AES-256-GCM
 * for Sentinel environment profiles, Auto-Profile settings, Zero-PII trusted Wi-Fi hashes,
 * and ultrasonic beacon ignore/notify rules.
 */
internal object ProfileBackupCrypto {
    private val MAGIC = "SNPB".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION = 1
    internal const val DEFAULT_ITERATIONS = 310_000
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val KEY_BYTES = 32
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val MAX_PLAINTEXT_BYTES = 64 * 1024
    private const val MAX_ENVELOPE_BYTES = MAX_PLAINTEXT_BYTES + 256
    const val MIN_PASSPHRASE_LENGTH = 8

    @Throws(GeneralSecurityException::class, IOException::class)
    fun encrypt(
        payload: SentinelProfileBackupPayload,
        passphrase: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "Backup passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Unsupported KDF iteration count" }

        val plaintext = SentinelProfileBackupCodec.encode(payload).toByteArray(Charsets.UTF_8)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        var derivedKey: ByteArray? = null
        var aad: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Profile backup payload is too large" }
            derivedKey = Pbkdf2HmacSha256.derive(passphrase, salt, iterations, KEY_BYTES)
            aad = buildAad(iterations, salt)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, nonce)
            )
            cipher.updateAAD(aad)
            ciphertext = cipher.doFinal(plaintext)

            val out = ByteArrayOutputStream(aad.size + 1 + nonce.size + 4 + ciphertext.size)
            DataOutputStream(out).use { stream ->
                stream.write(aad)
                stream.writeByte(nonce.size)
                stream.write(nonce)
                stream.writeInt(ciphertext.size)
                stream.write(ciphertext)
            }
            return out.toByteArray()
        } finally {
            plaintext.fill(0)
            salt.fill(0)
            nonce.fill(0)
            derivedKey?.fill(0)
            aad?.fill(0)
            ciphertext?.fill(0)
        }
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    fun decrypt(
        envelope: ByteArray,
        passphrase: CharArray
    ): SentinelProfileBackupPayload {
        require(passphrase.isNotEmpty()) { "Backup passphrase is required" }
        if (envelope.size > MAX_ENVELOPE_BYTES) throw IOException("Backup file is too large")

        var salt: ByteArray? = null
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        var derivedKey: ByteArray? = null
        var aad: ByteArray? = null
        var plaintext: ByteArray? = null
        try {
            DataInputStream(ByteArrayInputStream(envelope)).use { input ->
                val magic = ByteArray(MAGIC.size)
                input.readFully(magic)
                if (!magic.contentEquals(MAGIC)) throw IOException("Invalid Sentinel profile backup header")
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) throw IOException("Unsupported backup version: $version")
                val iterations = input.readInt()
                if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw IOException("Invalid KDF iterations")
                val saltLen = input.readUnsignedByte()
                if (saltLen != SALT_BYTES) throw IOException("Invalid salt length")
                salt = ByteArray(saltLen).also(input::readFully)
                val nonceLen = input.readUnsignedByte()
                if (nonceLen != NONCE_BYTES) throw IOException("Invalid nonce length")
                nonce = ByteArray(nonceLen).also(input::readFully)
                val cipherLen = input.readInt()
                if (cipherLen < GCM_TAG_BYTES || cipherLen > MAX_ENVELOPE_BYTES || cipherLen != input.available()) {
                    throw IOException("Invalid ciphertext length")
                }
                ciphertext = ByteArray(cipherLen).also(input::readFully)

                val s = salt
                val n = nonce
                val c = ciphertext
                derivedKey = Pbkdf2HmacSha256.derive(passphrase, s, iterations, KEY_BYTES)
                aad = buildAad(iterations, s)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(derivedKey, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, n)
                )
                cipher.updateAAD(aad)
                val decrypted = cipher.doFinal(c)
                plaintext = decrypted
                return SentinelProfileBackupCodec.decode(String(decrypted, Charsets.UTF_8))
                    ?: throw IOException("Corrupted Sentinel profile backup payload")
            }
        } finally {
            salt?.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
            derivedKey?.fill(0)
            aad?.fill(0)
            plaintext?.fill(0)
        }
    }

    private fun buildAad(iterations: Int, salt: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(MAGIC.size + 1 + 4 + 1 + salt.size)
        DataOutputStream(out).use { stream ->
            stream.write(MAGIC)
            stream.writeByte(FORMAT_VERSION)
            stream.writeInt(iterations)
            stream.writeByte(salt.size)
            stream.write(salt)
        }
        return out.toByteArray()
    }
}
