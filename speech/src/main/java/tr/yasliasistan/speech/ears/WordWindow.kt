package tr.yasliasistan.speech.ears

import kotlin.math.abs

/**
 * Takes the few seconds after the page said "now" as they are, for "sesimi tanıt". It does not wait for a loud voice:
 * that only let shouting through, and the model has to learn the normal voice, also from far away and beside a
 * television. Where the word is in it is found later on the computer (tools/liva/bul.py). Pure Kotlin.
 */
class WordWindow {
    /** What came of one attempt; [Take.sound] begins [BEFORE_FRAMES] before the word was asked for. */
    sealed interface Result
    class Take(val sound: ShortArray) : Result
    enum class Again : Result { TOO_LOUD, NO_SOUND }

    private val sound = ArrayDeque<ShortArray>()
    private var missing = 0

    /** "Now": the next seconds count ([sentence]: a longer text). */
    fun ask(sentence: Boolean) {
        missing = if (sentence) SENTENCE_FRAMES else WORD_FRAMES
    }

    /** One frame of the microphone; null = go on. */
    fun hear(frame: ShortArray, length: Int): Result? {
        sound.addLast(frame.copyOf(length))
        if (missing == 0) {
            while (sound.size > BEFORE_FRAMES) sound.removeFirst().fill(0)
            return null
        }
        if (--missing > 0) return null
        val loudest = sound.maxOf { f -> f.maxOfOrNull { abs(it.toInt()) } ?: 0 }
        return when {
            loudest == 0 -> Again.NO_SOUND // the phone's own switch for the microphone is off
            sound.sumOf { f -> f.count { abs(it.toInt()) >= FULL } } > MAX_FULL -> Again.TOO_LOUD
            else -> Take(joined())
        }.also { wipe() }
    }

    private fun joined(): ShortArray {
        val all = ShortArray(sound.sumOf { it.size })
        var at = 0
        sound.forEach { it.copyInto(all, at); at += it.size }
        return all
    }

    fun wipe() {
        sound.forEach { it.fill(0) }
        sound.clear()
        missing = 0
    }

    companion object {
        /** Frames of 30 ms: 0.6 s of the room, 3 s for the word, 5 s for a sentence. */
        const val BEFORE_FRAMES = 20
        const val WORD_FRAMES = 100
        const val SENTENCE_FRAMES = 167

        private const val FULL = 32_600
        private const val MAX_FULL = 16
    }
}
