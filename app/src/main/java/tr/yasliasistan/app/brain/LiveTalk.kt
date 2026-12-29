package tr.yasliasistan.app.brain

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.serialization.json.JsonObject
import tr.yasliasistan.core.brain.EchoGate
import tr.yasliasistan.core.brain.LiveEvent
import tr.yasliasistan.core.brain.LivePrompt
import tr.yasliasistan.core.brain.LiveWire
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.speech.ears.LiveAccess
import tr.yasliasistan.speech.ears.LiveMic
import tr.yasliasistan.speech.net.LiveGateway
import tr.yasliasistan.speech.net.LiveLine
import tr.yasliasistan.speech.net.LiveLineListener
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * One talk from "Liva" to silence: the user's sound goes to the live model, its voice comes back, its tool calls go
 * to [Host.call]. It ends by itself, without a word, when nobody has anything left to say. Main thread, except the
 * sound and the line. The words are never logged or kept.
 */
internal class LiveTalk(private val access: LiveAccess, private val host: Host, private val lessons: String) {

    interface Host {
        fun call(call: LiveEvent.Call, answer: (JsonObject) -> Unit)

        /** Something to show has changed. */
        fun changed()

        /** [sound]: what the user has said so far, when the line never opened and somebody else must listen to it. */
        fun over(sound: ShortArray?)

        /** Our voice stays in the user's ears and not in the room. */
        fun headphones(): Boolean
        fun musicPlays(): Boolean

        /** A job on the screen goes on: the talk stays open for it. */
        fun working(): Boolean
    }

    var heard: String = ""
        private set
    var said: String = ""
        private set

    /** The last sentences of both, for the one who works on the screen; only as long as the talk. */
    val lately: List<String> get() = lines.takeLast(LATELY).map { it.toString().trim() }
    private val lines = ArrayList<StringBuilder>()

    private fun write(who: String, text: String, begins: Boolean) {
        if (begins || lines.lastOrNull()?.startsWith(who) != true) lines += StringBuilder(who)
        lines.last().append(text)
        if (lines.size > LATELY) lines.removeAt(0)
    }

    /** How often the user has said something: a yes must come after its question. */
    var turns = 0
        private set
    val speaking: Boolean get() = voice.sounding
    var ready = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private val voice = LiveVoice()
    private val gate = EchoGate()
    private val began = SystemClock.elapsedRealtime()

    @Volatile private var line: LiveLine? = null
    @Volatile private var open = false
    @Volatile private var over = false
    @Volatile private var loudAt = 0L
    private val early = ArrayList<ShortArray>()
    private var floor = 200.0
    private var lastSign = began
    private var calls = 0
    private var newTurn = true
    private var newSaid = true
    private var resume: String? = null
    private var retried = false
    private var wasSounding = false
    private val toSend = java.io.ByteArrayOutputStream()

    private val mic = LiveMic(::onSound) { main.post { end("microphone") } }

    fun start() {
        voice.start()
        mic.start()
        connect()
        main.postDelayed(tick, TICK_MS)
    }

    /** Written words, or news of a job. */
    fun tell(text: String) {
        sign()
        trace?.invoke("told $text")
        line?.send(LiveWire.words(text))
    }

    /** Written by the user. */
    fun typed(text: String) {
        onHeard(text)
        tell(text)
    }

    fun sign() {
        lastSign = SystemClock.elapsedRealtime()
    }

    fun end(why: String) {
        if (over) return
        over = true
        SafeLog.event(TAG, "over: $why after ${SystemClock.elapsedRealtime() - began} ms, turns=$turns")
        mic.stop()
        main.removeCallbacksAndMessages(null)
        voice.close()
        line?.close()
        val unheard = if (ready) null else synchronized(early) { joined(early) }
        synchronized(early) { early.clear() }
        host.over(unheard)
    }

    private fun connect() {
        val mine = Line()
        try {
            line = LiveGateway().open(access.url, access.bearer, mine)
        } catch (e: java.io.IOException) {
            main.post { end("blocked") }
        }
    }

    private inner class Line : LiveLineListener {
        override fun onOpen(model: String) {
            line?.send(LiveWire.setup(LivePrompt.SYSTEM + lessons, LivePrompt.TOOLS, resume))
        }

        override fun onMessage(text: String) {
            val events = LiveWire.read(text)
            trace?.let { t -> events.filterNot { it is LiveEvent.Voice || it is LiveEvent.Resume }.forEach { t(if (it is LiveEvent.Call) "$it ${it.args}" else it.toString()) } }
            // The voice does not wait for the main thread.
            events.forEach { if (it is LiveEvent.Voice && !over) voice.play(it.pcm) else if (it == LiveEvent.Interrupted) voice.hush() }
            main.post { if (!over) events.forEach(::on) }
        }

        override fun onGone(quota: Boolean) {
            open = false
            main.post {
                if (over) return@post
                // A line that breaks in the middle is opened once more and goes on where it was.
                if (ready && !quota && !retried && resume != null) {
                    retried = true
                    SafeLog.event(TAG, "line opened again")
                    connect()
                } else {
                    end(if (quota) "quota" else "line gone")
                }
            }
        }
    }

    private fun on(e: LiveEvent) {
        when (e) {
            LiveEvent.Ready -> {
                SafeLog.event(TAG, "ready in ${SystemClock.elapsedRealtime() - began} ms")
                synchronized(early) {
                    early.forEach(::send)
                    early.clear()
                    open = true
                }
                ready = true
                sign()
            }
            is LiveEvent.Heard -> onHeard(e.text)
            is LiveEvent.Said -> {
                write("Levi: ", e.text, newSaid)
                if (newSaid) said = ""
                newSaid = false
                said += e.text
                newTurn = true
                sign()
            }
            is LiveEvent.Call -> {
                calls++
                newTurn = true
                SafeLog.event(TAG, "tool ${e.name}")
                val asked = SystemClock.elapsedRealtime()
                host.call(e) { result ->
                    calls--
                    sign()
                    SafeLog.event(TAG, "tool ${e.name} answered in ${SystemClock.elapsedRealtime() - asked} ms")
                    trace?.invoke("answer $result")
                    if (!over) line?.send(LiveWire.answer(e.id, e.name, result))
                    host.changed()
                }
            }
            LiveEvent.TurnOver -> {
                newSaid = true
                sign()
            }
            is LiveEvent.Resume -> resume = e.handle
            LiveEvent.Interrupted, LiveEvent.GoingAway, is LiveEvent.Voice -> return
        }
        host.changed()
    }

    private fun onHeard(text: String) {
        write("Kullanıcı: ", text, newTurn)
        if (newTurn) {
            heard = ""
            turns++
        }
        newTurn = false
        heard += text
        sign()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (over) return
            val now = SystemClock.elapsedRealtime()
            if (!ready && now - began > OPEN_MS) return end("no answer")
            if (voice.sounding || calls > 0 || host.working()) sign()
            if (voice.sounding != wasSounding) {
                wasSounding = voice.sounding
                if (wasSounding && !host.headphones()) mic.cancelEcho()
                host.changed()
            }
            // Somebody is in the middle of a long sentence, of which the model tells nothing until it is over; people
            // stop to think in it. Noise that never ends does not hold the line for ever.
            val talking = now - loudAt < PAUSE_MS && now - lastSign < LONGEST_MS
            val quiet = if (host.musicPlays()) QUIET_WITH_MUSIC_MS else QUIET_MS
            if (ready && !talking && now - lastSign > quiet) return end("quiet")
            main.postDelayed(this, TICK_MS)
        }
    }

    // --- Sound; the microphone's thread ---

    private fun onSound(frame: ShortArray) {
        if (over) return
        if (frame.size > 480) trace?.invoke("carried ${frame.size / 16} ms")
        val ours = voice.sounding && !host.headphones()
        val passes = if (ours) gate.passes(frame) else true.also { gate.reset() }
        val out = if (passes) frame else ShortArray(frame.size)
        if (passes) {
            val loud = EchoGate.level(frame)
            floor = if (loud < floor) loud * 0.2 + floor * 0.8 else floor * 1.002 + 0.05
            if (loud > maxOf(floor * 3, 250.0)) loudAt = SystemClock.elapsedRealtime()
        }
        synchronized(early) {
            if (open) send(out) else if (early.sumOf { it.size } < MAX_EARLY) early += out
        }
    }

    /** About 90 ms at a time: small enough to be quick, large enough not to be mostly wrapping. */
    private fun send(samples: ShortArray) {
        val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(samples)
        toSend.write(bytes.array())
        if (toSend.size() < PIECE) return
        traceSound?.invoke(toSend.toByteArray())
        line?.send(LiveWire.sound(toSend.toByteArray()))
        toSend.reset()
    }

    private fun joined(parts: List<ShortArray>): ShortArray {
        val all = ShortArray(parts.sumOf { it.size })
        var at = 0
        parts.forEach { it.copyInto(all, at); at += it.size }
        return all
    }

    companion object {
        /** Only the probes of the debug build set this, for talks with made-up speech: what was heard and said. */
        @Volatile internal var trace: ((String) -> Unit)? = null
        @Volatile internal var traceSound: ((ByteArray) -> Unit)? = null

        private const val TAG = "LiveTalk"
        private const val TICK_MS = 200L
        private const val OPEN_MS = 5_000L

        /** After the last sign of anything. The user need not say "kapan". */
        private const val QUIET_MS = 8_000L
        private const val QUIET_WITH_MUSIC_MS = 5_000L
        private const val PAUSE_MS = 3_000L
        private const val LONGEST_MS = 30_000L
        private const val PIECE = 2_880
        private const val LATELY = 6
        private const val MAX_EARLY = 16_000 * 12
    }
}
