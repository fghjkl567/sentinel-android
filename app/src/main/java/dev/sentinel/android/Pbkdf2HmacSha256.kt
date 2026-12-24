package dev.sentinel.android

import android.os.Build
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA-256 with a platform implementation on API 26+ and a
 * byte-compatible HMAC implementation for API 23-25.
 *
 * Android exposes PBKDF2WithHmacSHA256 from API 26. Keep the same KDF and
 * parameters on older supported releases instead of silently weakening to SHA-1.
 */
internal object Pbkdf2HmacSha256 {
    fun derive(password: CharArray, salt: ByteArray, iterations: Int, outputBytes: Int): ByteArray {
        require(iterations > 0)
        require(outputBytes > 0)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val spec = PBEKeySpec(password, salt, iterations, outputBytes * 8)
            return try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }
        return derivePortable(password, salt, iterations, outputBytes)
    }

    /** Exposed internally so the fallback can be checked against published vectors. */
    internal fun derivePortable(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        outputBytes: Int
    ): ByteArray {
        require(iterations > 0)
        require(outputBytes > 0)
        val passwordBytes = StandardCharsets.UTF_8.newEncoder()
            .encode(CharBuffer.wrap(password)).let { encoded ->
                ByteArray(encoded.remaining()).also(encoded::get).also {
                    if (encoded.hasArray()) encoded.array().fill(0)
                }
            }
        val mac = Mac.getInstance("HmacSHA256")
        val block = ByteArray(salt.size + 4)
        var uToWipe: ByteArray? = null
        var accumulatorToWipe: ByteArray? = null
        val output = ByteArray(outputBytes)
        try {
            mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
            salt.copyInto(block)
            var outputOffset = 0
            var blockIndex = 1
            while (outputOffset < outputBytes) {
                val blockSize = block.size
                block[blockSize - 4] = (blockIndex ushr 24).toByte()
                block[blockSize - 3] = (blockIndex ushr 16).toByte()
                block[blockSize - 2] = (blockIndex ushr 8).toByte()
                block[blockSize - 1] = blockIndex.toByte()

                var currentU = mac.doFinal(block)
                uToWipe = currentU
                val blockAccumulator = currentU.copyOf()
                accumulatorToWipe = blockAccumulator
                for (round in 1 until iterations) {
                    val next = mac.doFinal(currentU)
                    currentU.fill(0)
                    currentU = next
                    uToWipe = currentU
                    for (i in blockAccumulator.indices) {
                        blockAccumulator[i] =
                            (blockAccumulator[i].toInt() xor currentU[i].toInt()).toByte()
                    }
                }
                val count = minOf(blockAccumulator.size, outputBytes - outputOffset)
                blockAccumulator.copyInto(output, outputOffset, 0, count)
                outputOffset += count
                currentU.fill(0)
                uToWipe = null
                blockAccumulator.fill(0)
                accumulatorToWipe = null
                blockIndex++
            }
            return output
        } catch (error: Throwable) {
            output.fill(0)
            throw error
        } finally {
            passwordBytes.fill(0)
            block.fill(0)
            uToWipe?.fill(0)
            accumulatorToWipe?.fill(0)
        }
    }
}
