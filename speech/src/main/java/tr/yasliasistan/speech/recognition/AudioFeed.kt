package tr.yasliasistan.speech.recognition

/**
 * The sound of one listening turn, in memory only (NFG-49): written by the recorder thread, read by the
 * thread that hands it to the recognizer. It is kept until the turn ends, so a recognizer that got stuck
 * can be replaced and hears the same words again; [wipe] overwrites it.
 */
class AudioFeed(private val maxSamples: Int) {
    private var data = ShortArray(minOf(maxSamples, 16_000 * 10).coerceAtLeast(1))
    private var ended = false

    @get:Synchronized
    var size = 0
        private set

    @Synchronized
    fun append(frame: ShortArray, length: Int) {
        val n = minOf(length, maxSamples - size)
        if (ended || n <= 0) return
        if (size + n > data.size) {
            val grown = data.copyOf(minOf(maxSamples, maxOf(data.size * 2, size + n)))
            data.fill(0)
            data = grown
        }
        System.arraycopy(frame, 0, data, size, n)
        size += n
        lock().notifyAll()
    }

    /** No more sound will come; readers still get what is there. */
    @Synchronized
    fun end() {
        ended = true
        lock().notifyAll()
    }

    /** Copies sound from sample [from] as little-endian bytes into [out]; waits for it. Bytes copied, 0 after a quiet wait, -1 at the end. */
    @Synchronized
    fun read(from: Int, out: ByteArray, waitMs: Long = 100): Int {
        if (from >= size && !ended) lock().wait(waitMs)
        if (from >= size) return if (ended) -1 else 0
        val n = minOf(out.size / 2, size - from)
        for (i in 0 until n) {
            val s = data[from + i].toInt()
            out[i * 2] = s.toByte()
            out[i * 2 + 1] = (s shr 8).toByte()
        }
        return n * 2
    }

    /** The last [maxLength] samples as floats, for the small on-device model. */
    @Synchronized
    fun samples(maxLength: Int): FloatArray {
        val from = maxOf(0, size - maxLength)
        return FloatArray(size - from) { data[from + it] / 32768f }
    }

    /** Samples [from] until [to] as floats. */
    @Synchronized
    fun part(from: Int, to: Int): FloatArray {
        val end = minOf(to, size)
        val start = from.coerceIn(0, end)
        return FloatArray(end - start) { data[start + it] / 32768f }
    }

    @Synchronized
    fun wipe() {
        end()
        data.fill(0)
        size = 0
    }

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private fun lock() = this as Object
}
