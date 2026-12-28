package tr.yasliasistan.speech.ears

import android.os.SystemClock
import java.io.IOException
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.speech.net.LiveGateway
import tr.yasliasistan.speech.net.LiveLine
import tr.yasliasistan.speech.net.LiveLineListener
import tr.yasliasistan.speech.recognition.AudioFeed

/** Where the user's voice may go; null while they have not allowed it or nothing is set up. */
class LiveAccess(val url: String, val bearer: String)

/**
 * The way to the large recognizer on the internet. [access] is asked before every single turn, so a consent
 * taken back counts at once. After a failure it rests for a while: the phone's own ears go on alone.
 */
object LiveHearing {
    @Volatile
    var access: () -> LiveAccess? = { null }

    /** Names a recognizer would misspell (app names); nothing personal. */
    @Volatile
    var words: () -> List<String> = { emptyList() }

    @Volatile
    private var restsUntil = 0L

    internal fun now(): LiveAccess? = if (SystemClock.elapsedRealtime() < restsUntil) null else access()

    internal fun rest(ms: Long) {
        restsUntil = SystemClock.elapsedRealtime() + ms
    }
}

/**
 * One turn at the large recognizer. The line is opened when the microphone opens; sound travels only from the
 * moment a voice is heard ([Pieces]), and each time the user pauses the words so far are asked for, so the text
 * is usually there before the turn is over. Nothing is kept.
 */
internal class LargeEar(private val feed: AudioFeed, private val onChange: () -> Unit) : LiveLineListener {
    private val pieces = Pieces(feed)
    private var line: LiveLine? = null

    @Volatile
    private var ready = false

    @Volatile
    private var closed = false
    private val lock = Object()
    private val said = StringBuilder()
    private var answered = 0
    private var asked = 0
    private var allAsked = false
    private var gone = false
    private val startedAt = SystemClock.elapsedRealtime()

    fun open(access: LiveAccess) {
        try {
            line = GATEWAY.open(access.url, access.bearer, this)
        } catch (e: IOException) {
            onGone(quota = false)
        }
    }

    fun voice(from: Int) = pieces.begin(from)
    fun quiet(at: Int) = pieces.end(at)
    fun noMoreSound() = pieces.finish()

    val state: Ear
        get() = synchronized(lock) {
            when {
                allAsked && answered >= asked && said.isNotBlank() -> Ear.Said(said.toString().trim())
                gone || (allAsked && answered >= asked) -> Ear.Silent
                else -> Ear.Waiting
            }
        }

    /** What it made of the pieces sent so far, when it owes no answer; the turn may still go on. */
    val soFar: String?
        get() = synchronized(lock) { said.toString().trim().takeIf { asked > 0 && answered >= asked && it.isNotEmpty() } }

    val isReady: Boolean get() = ready

    fun close() {
        closed = true
        pieces.finish()
        line?.close()
        synchronized(lock) { said.setLength(0) }
    }

    override fun onOpen(model: String) {
        line?.send(LiveProtocol.setup(model, LiveHearing.words()))
    }

    override fun onMessage(text: String) {
        val answer = LiveProtocol.read(text)
        if (answer.ready) {
            ready = true
            SafeLog.event(TAG, "line ready after ${SystemClock.elapsedRealtime() - startedAt} ms")
            Thread(::talk, "live-sound").start()
        }
        synchronized(lock) {
            if (closed) return
            answer.words?.let { said.append(it.trim()).append(' ') }
            if (answer.over) answered++
        }
        if (answer.over) onChange()
    }

    override fun onGone(quota: Boolean) {
        if (closed || synchronized(lock) { gone.also { gone = true } }) return
        SafeLog.event(TAG, "line gone quota=$quota", SafeLog.Level.WARN)
        LiveHearing.rest(if (quota) QUOTA_REST_MS else TROUBLE_REST_MS)
        onChange()
    }

    private fun talk() {
        val pcm = ByteArray(CHUNK * 2)
        pieces.send(
            object : Pieces.Out {
                override val open get() = !closed && !gone
                override fun begin() { line?.send(LiveProtocol.BEGIN) }
                override fun sound(bytes: ByteArray, length: Int) { line?.send(LiveProtocol.sound(bytes, length)) }
                override fun end() {
                    synchronized(lock) { asked++ }
                    line?.send(LiveProtocol.END)
                }
            },
            pcm,
        )
        pcm.fill(0)
        synchronized(lock) { allAsked = true }
        onChange()
    }

    private companion object {
        const val TAG = "LargeEar"
        val GATEWAY = LiveGateway()
        const val CHUNK = 1_600
        const val QUOTA_REST_MS = 30_000L
        const val TROUBLE_REST_MS = 10_000L
    }
}
