package tr.yasliasistan.core.wake

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * How far a word stands above the room it was said in. [LevelKeeper] makes everything equally loud, so to the model a
 * murmur from the next table is a voice like any other. Measured on 29.12.2026: 22 openings somebody went on after stood
 * 13 to 33 dB above the room, the five nobody had asked for 5 to 9; of 40 recorded calls, far and beside a television
 * too, 38 stood 12 dB or more above it. tools/liva/acilis.py counts the same way.
 */
object WordLevel {
    /** Less than this and it was not said to the phone. */
    const val LEAST = 10f

    private const val FRAME = 480

    /** The word is said over about 0.3 s. */
    private const val WORD = 10

    /** Too little sound to know the room from the word. */
    private const val ENOUGH = 50

    /** In dB; null = the microphone has not been open long enough to say. */
    fun above(sound: ShortArray): Float? {
        val n = sound.size / FRAME
        if (n < ENOUGH) return null
        val db = FloatArray(n) { f ->
            var sum = 0.0
            for (i in f * FRAME until (f + 1) * FRAME) (sound[i] / 32768.0).let { sum += it * it }
            20 * log10(sqrt(sum / FRAME) + 1e-6).toFloat()
        }
        val room = db.sorted()[n / 5]
        return (0..n - WORD).maxOf { at -> (at until at + WORD).sumOf { db[it].toDouble() } / WORD }.toFloat() - room
    }
}
