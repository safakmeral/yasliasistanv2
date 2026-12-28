package tr.yasliasistan.speech.ears

import android.os.Handler
import android.os.SystemClock
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.speech.recognition.AudioFeed
import tr.yasliasistan.speech.recognition.SpeechOutcome

/** Whether a sentence is a harmless command the phone does by itself; set by the app, asked off the main thread. */
object WholeCommands {
    @Volatile
    var knows: (String) -> Boolean = { false }
}

/**
 * The second and third opinion about one listening turn ([EarJudge]). Both start working at the user's first
 * pause, so when the phone's recognizer says the turn is over their words are usually there already.
 * Main thread, except [voice] and [quiet] (recorder thread). Owns the end of [feed]: [close] wipes it.
 */
internal class Ears(
    private val handler: Handler,
    private val feed: AudioFeed,
    /** The words of the phone's recognizer so far. */
    private val phone: () -> String? = { null },
    /** The sentence is certain before the turn is over ([EarJudge.settled]). */
    private val onSettled: ((SpeechOutcome.Heard) -> Unit)? = null,
) {
    private var large: LargeEar? = null
    private var firstVoice = -1

    @Volatile
    private var lastVoice = 0

    /** What the small model made of the sound up to sample [smallUpTo]. */
    private var small: Ear = Ear.Waiting
    private var smallUpTo = -1
    private var smallKnown = false

    @Volatile
    private var smallAsked = -1
    private var ask: Question? = null
    private var closed = false

    private class Question(val phone: SpeechOutcome.Heard?, val then: (SpeechOutcome) -> Unit) {
        val askedAt = SystemClock.elapsedRealtime()
    }

    /** From now on the sound may go out, if the user allowed that. */
    fun allowLarge() {
        if (closed || large != null) return
        val access = LiveHearing.now() ?: return
        large = LargeEar(feed) {
            handler.post {
                judge()
                settle()
            }
        }.also {
            it.open(access)
            if (firstVoice >= 0) it.voice(firstVoice)
        }
    }

    /** A voice since sample [from]. */
    fun voice(from: Int) {
        if (firstVoice < 0) firstVoice = maxOf(0, from)
        lastVoice = Int.MAX_VALUE
        large?.voice(from)
    }

    /** The voice paused; the sound so far has [at] samples. */
    fun quiet(at: Int) {
        lastVoice = at
        large?.quiet(at)
        askSmall(at)
    }

    private fun askSmall(upTo: Int) {
        if (!SmallEar.available || smallAsked == upTo) return
        val from = maxOf(0, firstVoice, upTo - MAX_SAMPLES)
        if (upTo - from < MIN_SAMPLES) return
        smallAsked = upTo
        SmallEar.hear(feed.part(from, upTo), wanted = { !closed && smallAsked == upTo }) { text ->
            val known = ask == null && onSettled != null && !text.isNullOrBlank() && WholeCommands.knows(text)
            handler.post {
                if (closed || smallAsked != upTo) return@post
                small = if (text.isNullOrBlank()) Ear.Silent else Ear.Said(text)
                smallUpTo = upTo
                smallKnown = known
                judge()
                settle()
            }
        }
    }

    /** Ends the turn early when nobody is talking and the sentence is certain. */
    fun settle() {
        val then = onSettled ?: return
        val text = (small as? Ear.Said)?.text ?: return
        if (closed || ask != null || lastVoice != smallUpTo) return
        val heard = phone()
        if (!EarJudge.settled(text, smallKnown, heard, large?.soFar)) return
        SafeLog.event(TAG, "settled early, known=$smallKnown phone=${!heard.isNullOrBlank()}")
        SafeLog.content(TAG) { "small=$text | phone=$heard | large=${large?.soFar}" }
        then(SpeechOutcome.Heard(text, partialOnly = false, alternatives = listOfNotNull(heard, large?.soFar).filter { it.isNotBlank() && !EarJudge.same(it, text) }))
    }

    /** The turn is over; [phone]: what the phone's recognizer heard. [then] comes exactly once unless [close] is called. */
    fun decide(phone: SpeechOutcome.Heard?, then: (SpeechOutcome) -> Unit) {
        ask = Question(phone, then)
        val end = if (lastVoice in 1 until Int.MAX_VALUE) lastVoice else feed.size
        large?.quiet(feed.size)
        large?.noMoreSound()
        if (firstVoice < 0) firstVoice = 0
        when {
            !SmallEar.available || end < MIN_SAMPLES -> small = Ear.Silent
            smallAsked < 0 || smallAsked < end -> askSmall(end)
        }
        if (smallAsked < 0) small = Ear.Silent
        handler.postDelayed(::judge, if (large?.isReady == true) LARGE_MS else LARGE_UNREADY_MS)
        handler.postDelayed(::judge, SMALL_MS)
        judge()
    }

    private fun judge() {
        val q = ask ?: return
        if (closed) return
        val waited = SystemClock.elapsedRealtime() - q.askedAt
        val s = if (small != Ear.Waiting && smallUpTo == smallAsked || smallAsked < 0) small else if (waited >= SMALL_MS) Ear.Silent else Ear.Waiting
        val l = large?.let { ear -> ear.state.let { if (it == Ear.Waiting && waited >= if (ear.isReady) LARGE_MS else LARGE_UNREADY_MS) Ear.Silent else it } } ?: Ear.Silent
        val pick = EarJudge.pick(q.phone?.text, q.phone?.partialOnly == false, q.phone?.alternatives.orEmpty(), s, l) ?: return
        ask = null
        SafeLog.event(TAG, "decided by ${pick.by} after $waited ms")
        SafeLog.content(TAG) { "phone=${q.phone?.text} | small=${(s as? Ear.Said)?.text} | large=${(l as? Ear.Said)?.text}" }
        q.then(pick.text?.let { SpeechOutcome.Heard(it, partialOnly = pick.unsure, alternatives = pick.others) } ?: SpeechOutcome.NothingHeard)
    }

    fun close() {
        if (closed) return
        closed = true
        ask = null
        large?.close()
        feed.wipe()
    }

    private companion object {
        const val TAG = "Ears"
        const val RATE = 16_000
        const val MIN_SAMPLES = RATE * 3 / 10
        const val MAX_SAMPLES = RATE * 25

        /** After the turn: how long the large recognizer may still take, with its line open or not even that. */
        const val LARGE_MS = 1_000L
        const val LARGE_UNREADY_MS = 600L
        const val SMALL_MS = 1_200L
    }
}
