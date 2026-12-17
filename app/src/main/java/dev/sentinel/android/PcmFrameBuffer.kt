package dev.sentinel.android

/** Accumulates partial non-blocking PCM reads into one complete FFT frame. */
internal class PcmFrameBuffer(size: Int) {
    init { require(size >= 2) }
    val samples = ShortArray(size)
    var filled = 0
        private set
    val remaining: Int get() = samples.size - filled

    fun advance(count: Int): Boolean {
        require(count in 1..remaining)
        filled += count
        return remaining == 0
    }

    fun reset() { filled = 0 }

    fun clear() {
        samples.fill(0)
        reset()
    }
}
