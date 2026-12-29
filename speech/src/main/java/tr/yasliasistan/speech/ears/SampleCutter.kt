package tr.yasliasistan.speech.ears

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Cuts one spoken word after another out of the running microphone for "sesimi tanıt". What is spoken must stand out
 * from the loudest of the room (a television), not only from its silence: a sentence of the news saved as "Liva"
 * would teach the wrong word. Pure Kotlin.
 */
class SampleCutter {
    /** What came of one attempt; [Take.sound] has [LEAD] samples of the room before the word and [TAIL] after it. */
    sealed interface Result
    class Take(val sound: ShortArray) : Result
    enum class Again : Result { NOTHING, TOO_LONG, TOO_LOUD }

    private var longest = WORD_FRAMES
    private val room = FloatArray(ROOM_FRAMES)
    private var roomSize = 0
    private var roomAt = 0
    private val sound = ArrayDeque<ShortArray>()
    private val levels = ArrayList<Float>()
    private var threshold = 0f
    private var speaking = false
    private var quiet = 0
    private var waited = 0

    /** A new word ([sentence]: a longer text with pauses in it) is asked for; the room is listened to first. */
    fun ask(sentence: Boolean) {
        longest = if (sentence) SENTENCE_FRAMES else WORD_FRAMES
        wipe()
    }

    /** One frame of [FRAME] samples; null = go on. */
    fun hear(frame: ShortArray, length: Int): Result? {
        var sum = 0.0
        for (i in 0 until length) sum += frame[i].toDouble() * frame[i]
        val level = sqrt(sum / length.coerceAtLeast(1)).toFloat()
        sound.addLast(frame.copyOf(length))
        if (!speaking) return waiting(level)
        levels += level
        quiet = if (level < threshold) quiet + 1 else 0
        return when {
            levels.size - quiet > longest -> Again.TOO_LONG
            quiet < TAIL_FRAMES -> null
            levels.size - quiet < SHORTEST_FRAMES -> null.also { goOnWaiting() } // a knock, a click
            sound.sumOf { f -> f.count { abs(it.toInt()) >= FULL } } > MAX_FULL -> Again.TOO_LOUD
            else -> Take(joined())
        }?.also { wipe() }
    }

    private fun waiting(level: Float): Result? {
        while (sound.size > LEAD_FRAMES + ONSET_FRAMES) sound.removeFirst().fill(0)
        threshold = maxOf(loudRoom() * ABOVE_ROOM, QUIETEST)
        levels += level
        if (levels.size > ONSET_FRAMES) add(levels.removeAt(0))
        if (roomSize == ROOM_FRAMES && levels.size == ONSET_FRAMES && levels.all { it >= threshold }) {
            speaking = true
            quiet = 0
            return null
        }
        if (++waited < PATIENCE_FRAMES) return null
        waited = 0
        return Again.NOTHING
    }

    private fun goOnWaiting() {
        levels.forEach(::add)
        levels.clear()
        speaking = false
    }

    private fun add(level: Float) {
        room[roomAt++ % ROOM_FRAMES] = level
        roomSize = minOf(roomSize + 1, ROOM_FRAMES)
    }

    /** The level nine tenths of the last moments stay under. */
    private fun loudRoom(): Float = if (roomSize == 0) 0f else room.copyOf(roomSize).also { it.sort() }[roomSize * 9 / 10]

    private fun joined(): ShortArray {
        val all = ShortArray(sound.sumOf { it.size })
        var at = 0
        sound.forEach { it.copyInto(all, at); at += it.size }
        return all
    }

    fun wipe() {
        sound.forEach { it.fill(0) }
        sound.clear()
        levels.clear()
        roomSize = 0
        roomAt = 0
        speaking = false
        waited = 0
    }

    companion object {
        /** 30 ms at 16 kHz. */
        const val FRAME = 480

        /** tools/liva/sesim.py finds the word by these two: change them in both places or in none. */
        const val LEAD = 33 * FRAME
        const val TAIL = 17 * FRAME

        private const val LEAD_FRAMES = LEAD / FRAME
        private const val TAIL_FRAMES = TAIL / FRAME
        private const val ROOM_FRAMES = 40
        private const val ONSET_FRAMES = 3
        private const val SHORTEST_FRAMES = 7
        private const val WORD_FRAMES = 55
        private const val SENTENCE_FRAMES = 280
        private const val PATIENCE_FRAMES = 270

        /** 5 dB. */
        private const val ABOVE_ROOM = 1.8f
        private const val QUIETEST = 45f
        private const val FULL = 32_600
        private const val MAX_FULL = 16
    }
}
