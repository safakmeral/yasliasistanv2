package tr.yasliasistan.speech.ears

import tr.yasliasistan.speech.recognition.AudioFeed

/** The spoken parts of a turn's sound, cut at the pauses; sent one after another by one thread. */
internal class Pieces(private val feed: AudioFeed) {
    interface Out {
        val open: Boolean
        fun begin()
        fun sound(bytes: ByteArray, length: Int)
        fun end()
    }

    private class Piece(val from: Int, var to: Int? = null)

    private val lock = Object()
    private val list = ArrayList<Piece>()
    private var finished = false

    /** A voice since sample [from]; ignored while a piece is open. */
    fun begin(from: Int): Unit = synchronized(lock) {
        if (finished || list.lastOrNull()?.let { it.to == null } == true) return
        list += Piece(maxOf(from, list.lastOrNull()?.to ?: 0, 0))
        lock.notifyAll()
    }

    fun end(at: Int): Unit = synchronized(lock) {
        list.lastOrNull()?.let { if (it.to == null) it.to = maxOf(at, it.from) }
        lock.notifyAll()
    }

    /** No more sound. A voice too soft for the detector: then everything goes. */
    fun finish(): Unit = synchronized(lock) {
        if (finished) return
        finished = true
        if (list.isEmpty() && feed.size > 0) list += Piece(0)
        list.lastOrNull()?.let { if (it.to == null) it.to = maxOf(feed.size, it.from) }
        lock.notifyAll()
    }

    /** Blocks until everything is sent or [out] is closed. */
    fun send(out: Out, buffer: ByteArray) {
        var next = 0
        while (out.open) {
            val piece = synchronized(lock) {
                if (next >= list.size && !finished) lock.wait(WAIT_MS)
                if (next >= list.size && finished) return
                list.getOrNull(next)
            } ?: continue
            next++
            out.begin()
            var at = piece.from
            while (out.open) {
                val to = synchronized(lock) { piece.to }
                if (to != null && at >= to) break
                val n = feed.read(at, buffer) / 2
                if (n < 0 || (n == 0 && to != null)) break
                if (n == 0) continue
                val length = if (to != null) minOf(n, to - at) else n
                out.sound(buffer, length * 2)
                at += length
            }
            if (out.open) out.end()
        }
    }

    private companion object {
        const val WAIT_MS = 100L
    }
}
