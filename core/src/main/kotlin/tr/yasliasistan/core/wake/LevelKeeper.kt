package tr.yasliasistan.core.wake

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Makes a far or quiet voice as loud as a near one, frame by frame. The model that knows "Liva" was trained on sound
 * that went through exactly these numbers (tools/liva/veri.py), so they are changed in both places or in none.
 */
class LevelKeeper {
    private var envelope = START

    /** [frame] (−1..1, [FRAME] samples) is changed in place. */
    fun level(frame: FloatArray) {
        var sum = 0.0
        for (v in frame) sum += v * v
        val rms = sqrt(sum / frame.size + 1e-12).toFloat()
        envelope = if (rms < envelope) max(rms, envelope * FALL) else envelope + (rms - envelope) * RISE
        val gain = min(MAX_GAIN, TARGET / max(envelope, 1e-4f))
        for (i in frame.indices) frame[i] = (frame[i] * gain).coerceIn(-1f, 1f)
    }

    fun reset() {
        envelope = START
    }

    companion object {
        /** 30 ms at 16 kHz. */
        const val FRAME = 480
        private const val START = 0.003f
        private const val FALL = 0.985f
        private const val RISE = 0.6f
        private const val TARGET = 0.1f
        private const val MAX_GAIN = 100f
    }
}

/**
 * When a score is a call. Two readings in a row must agree, and after calls that came to nothing (a television says
 * something like it) it takes a clearer one for some minutes: a little after one, much after several.
 */
class CallGate(private val threshold: Float = THRESHOLD) {
    private var before = 0f
    @Volatile private var strictUntil = Long.MIN_VALUE
    @Volatile private var misses = 0
    private var quietUntil = Long.MIN_VALUE

    fun isCall(score: Float, nowMs: Long): Boolean {
        val mean = (before + score) / 2
        before = score
        if (nowMs < quietUntil) return false
        if (nowMs >= strictUntil) misses = 0
        val needed = when (misses) {
            0 -> threshold
            1 -> maxOf(threshold, CLEARER)
            else -> STRICT
        }
        if (mean < needed) return false
        quietUntil = nowMs + PAUSE_MS
        before = 0f
        return true
    }

    /** Nobody said anything after the last call. */
    fun wasNoCall(nowMs: Long) {
        misses++
        strictUntil = nowMs + STRICT_MS
    }

    /** Somebody really spoke to the assistant. */
    fun wasCall() {
        misses = 0
    }

    fun reset() {
        before = 0f
    }

    companion object {
        // They belong to the models in assets/liva: measured together (docs/olcum/liva-2026-12-28.md), changed together.
        const val THRESHOLD = 0.88f
        const val CLEARER = 0.91f
        const val STRICT = 0.94f
        private const val PAUSE_MS = 1_500L
        private const val STRICT_MS = 5 * 60_000L
    }
}
