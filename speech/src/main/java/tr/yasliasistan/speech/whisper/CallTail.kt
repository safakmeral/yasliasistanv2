package tr.yasliasistan.speech.whisper

/**
 * "Liva feneri aç" in one breath: by the time the call is recognized the command is over, or half over. The
 * last seconds the wake microphone heard are handed to the next listening turn, so nothing has to be said twice.
 * In memory only: overwritten all the time, wiped when it is taken or too old, never stored (NFG-49).
 */
class CallTail(private val seconds: Int = 7) {
    private val ring = ShortArray(RATE * seconds)

    /** Samples heard so far (the ring keeps the last ones). */
    var heard = 0L
        private set

    @Synchronized
    fun append(frame: ShortArray, length: Int) {
        for (i in 0 until length) ring[((heard + i) % ring.size).toInt()] = frame[i]
        heard += length
    }

    /** Everything from sample [from] on, as far as it is still there. */
    @Synchronized
    fun since(from: Long, until: Long = Long.MAX_VALUE): ShortArray {
        val start = maxOf(from, heard - ring.size, 0)
        return ShortArray((minOf(heard, until) - start).toInt().coerceAtLeast(0)) { ring[((start + it) % ring.size).toInt()] }
    }

    @Synchronized
    fun wipe() {
        ring.fill(0)
        heard = 0
    }

    /** The sound since a call, still growing. */
    class Live(private val tail: CallTail, private val from: Long, private val over: () -> Unit) {
        /** A turn is opening its own microphone and will [take] the sound. */
        @Volatile
        var claimed = false
            internal set

        /** Our own voice is in what came after this. */
        @Volatile
        private var until = Long.MAX_VALUE

        internal fun cut() {
            if (until == Long.MAX_VALUE) until = tail.heard
        }

        fun take(): ShortArray = tail.since(from, until).also { over() }

        /** Nobody needs it after all. */
        fun drop() = over()
    }

    companion object {
        private const val RATE = WavAudio.WHISPER_RATE
        private const val FRESH_MS = 2_000L
        private var waiting: Pair<ShortArray, Long>? = null
        private var live: Pair<Live, Long>? = null
        private var last: Live? = null

        /** The wake microphone goes on until the next one is open, so no word falls between the two. */
        @Synchronized
        fun offerLive(l: Live, nowMs: Long) {
            live = l to nowMs
            last = l
        }

        /** The turn was given up ("dur", a question of ours): its microphone hands nothing over. */
        @Synchronized
        fun withdraw(l: Live) {
            if (live?.first === l) live = null
            if (last === l) last = null
            l.drop()
        }

        /** The assistant begins to speak: what the microphone hears from here on is not only the user. */
        @Synchronized
        fun ourVoiceStarted() {
            last?.cut()
        }

        /** For the turn that opens now; its microphone takes the sound with [Live.take] once it is open itself. */
        @Synchronized
        fun takeLive(nowMs: Long): Live? = live?.also { live = null }?.takeIf { (_, at) -> nowMs - at <= FRESH_MS }?.first?.also { it.claimed = true }

        /** For the turn that opens now. */
        @Synchronized
        fun offer(samples: ShortArray, nowMs: Long) {
            waiting?.first?.fill(0)
            waiting = samples to nowMs
        }

        /** Null when nothing was said after the call, or it is too long ago. */
        @Synchronized
        fun take(nowMs: Long): ShortArray? {
            val (samples, at) = waiting ?: return null
            waiting = null
            if (nowMs - at <= FRESH_MS) return samples
            samples.fill(0)
            return null
        }
    }
}
