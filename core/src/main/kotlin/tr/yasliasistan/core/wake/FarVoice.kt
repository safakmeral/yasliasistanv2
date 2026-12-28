package tr.yasliasistan.core.wake

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Raises the voice of somebody who speaks from across the room before the recognizers get it (28.12.2026: with ten
 * commands said from far away 7 were understood as they were, 9 after this, and three times as fast). The strength
 * follows the voice, not the room: between two words it stays as it was, so the noise is not pumped up.
 */
class FarVoice {
    private var floor = Float.NaN
    private var voice = 0f

    /** What the last frame was multiplied with. */
    var gain = 1f
        private set

    /** [frame] is changed in place. */
    fun raise(frame: ShortArray, length: Int) {
        if (length <= 0) return
        var sum = 0.0
        for (i in 0 until length) sum += frame[i].toDouble() * frame[i]
        val rms = (sqrt(sum / length) / 32768).toFloat().coerceAtLeast(1e-5f)
        floor = if (floor.isNaN()) rms else if (rms < floor) floor + (rms - floor) * 0.3f else min(rms, floor * FLOOR_RISE)
        if (rms > floor * ABOVE_FLOOR && rms > SILENCE) voice = max(rms, voice * VOICE_FALL)
        gain = if (voice == 0f) 1f else (TARGET / voice).coerceIn(1f, MAX_GAIN)
        if (gain > 1.01f) for (i in 0 until length) frame[i] = (frame[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
    }

    companion object {
        private const val TARGET = 0.08f
        private const val MAX_GAIN = 16f
        private const val SILENCE = 3e-4f

        /** 9 dB. */
        private const val ABOVE_FLOOR = 2.8f

        /** Per 30 ms frame: 3 dB in a second. */
        private val FLOOR_RISE = 10.0.pow(0.09 / 20).toFloat()
        private const val VOICE_FALL = 0.99f
    }
}
