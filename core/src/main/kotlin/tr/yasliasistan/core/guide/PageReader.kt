package tr.yasliasistan.core.guide

/**
 * Reads a long text a part at a time: after each part the user says whether to go on. A part broken off ("dur") is
 * taken up again about where it was left. In memory only, forgotten after [KEEP_MS].
 */
class PageReader(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var sentences: List<String> = emptyList()
    private var from = 0
    private var next = 0
    private var at = 0L

    @Synchronized
    fun begin(lines: List<String>): String? {
        sentences = lines.flatMap { it.split(END).filter(String::isNotBlank) }
        next = 0
        return part()
    }

    /** Is there something left to read? */
    @Synchronized
    fun open(): Boolean = sentences.isNotEmpty() && clock() - at < KEEP_MS && resumeAt() < sentences.size

    /** The next part; null = nothing is left. */
    @Synchronized
    fun more(): String? {
        if (!open()) return null
        next = resumeAt()
        return part()
    }

    /** A part is most likely still being said: "dur" is meant for the reading then, not for a silent video on the page. */
    @Synchronized
    fun speaking(): Boolean = sentences.isNotEmpty() && (clock() - at) * CHARS_PER_SECOND / 1000 < (from until next).sumOf { sentences[it].length + 1 }

    @Synchronized
    fun close() {
        sentences = emptyList()
    }

    private fun resumeAt(): Int {
        val heard = (clock() - at) * CHARS_PER_SECOND / 1000
        var sum = 0L
        for (i in from until next) {
            sum += sentences[i].length + 1
            if (sum > heard) return i
        }
        return next
    }

    private fun part(): String? {
        from = next
        var length = 0
        while (next < sentences.size && (length == 0 || length + sentences[next].length <= PART)) length += sentences[next++].length + 1
        at = clock()
        if (from == next) return null
        val text = sentences.subList(from, next).joinToString(" ").take(MAX_PART)
        return if (next < sentences.size) "$text $ASK" else text
    }

    companion object {
        const val ASK = "Devamını okuyayım mı?"
        private const val PART = 600
        private const val MAX_PART = 1_500
        private const val KEEP_MS = 10 * 60_000L

        /** A little faster than the voice reads, so that rather a sentence is heard twice than lost. */
        private const val CHARS_PER_SECOND = 13
        private val END = Regex("(?<=[.!?…])\\s+(?=[\\p{Lu}“\"(])")
    }
}
