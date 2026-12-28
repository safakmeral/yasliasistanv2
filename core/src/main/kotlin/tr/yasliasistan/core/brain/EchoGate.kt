package tr.yasliasistan.core.brain

import kotlin.math.sqrt

/**
 * Over the phone's own loudspeaker the microphone hears the assistant as well, and the model would take that for the
 * user talking over it. While we play, only sound clearly louder than our own echo passes; how loud the echo is
 * comes from the sound itself, so it fits every phone and volume. Silence goes out instead, to keep the time.
 */
class EchoGate {
    private var echo = 0.0
    private var frames = 0
    private var open = 0

    fun reset() {
        frames = 0
        open = 0
    }

    /** True: this frame is the user's. Call only while our voice is heard. */
    fun passes(frame: ShortArray): Boolean {
        val loud = level(frame)
        frames++
        if (frames <= LEARN) {
            echo = if (frames == 1) maxOf(loud, echo * 0.7) else maxOf(echo, loud)
            return false
        }
        if (loud > maxOf(echo * CLEARLY, FLOOR)) open = HOLD else if (open > 0) open-- else echo = maxOf(echo * 0.995, loud)
        return open > 0
    }

    companion object {
        fun level(frame: ShortArray): Double {
            var sum = 0.0
            for (s in frame) sum += s.toDouble() * s
            return if (frame.isEmpty()) 0.0 else sqrt(sum / frame.size)
        }

        private const val LEARN = 10
        private const val CLEARLY = 2.2
        private const val FLOOR = 350.0
        private const val HOLD = 20
    }
}
