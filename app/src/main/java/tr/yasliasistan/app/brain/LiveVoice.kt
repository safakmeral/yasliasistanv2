package tr.yasliasistan.app.brain

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.LinkedBlockingQueue
import tr.yasliasistan.core.brain.LiveWire

/** Plays the model's voice as it comes in; [hush] drops the rest at once. */
internal class LiveVoice {
    /** One piece of sound and the answer it belongs to; a hushed answer is not played any more. */
    private class Piece(val answer: Int, val pcm: ByteArray)

    private val waiting = LinkedBlockingQueue<Piece>()

    @Volatile private var answer = 0
    private val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(LiveWire.VOICE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(LiveWire.VOICE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), LiveWire.VOICE_RATE / 5))
        .build()

    @Volatile private var closed = false
    @Volatile private var endsAt = 0L

    private val writer = Thread({
        runCatching {
            while (!closed) {
                val piece = waiting.take()
                // Small bites, so that "hush" is heard within a moment.
                var at = 0
                while (at < piece.pcm.size && !closed && piece.answer == answer) {
                    val n = track.write(piece.pcm, at, minOf(BITE, piece.pcm.size - at))
                    if (n <= 0) break
                    at += n
                }
            }
        }
        runCatching { track.release() }
    }, "live-voice")

    fun start() {
        track.play()
        writer.start()
    }

    fun play(pcm: ByteArray) {
        val now = android.os.SystemClock.elapsedRealtime()
        endsAt = maxOf(endsAt, now + LEAD_MS) + pcm.size * 1000L / (LiveWire.VOICE_RATE * 2)
        waiting.put(Piece(answer, pcm))
    }

    /** Our voice is in the room now (with a little for its echo). */
    val sounding: Boolean get() = android.os.SystemClock.elapsedRealtime() < endsAt + ECHO_MS

    fun hush() {
        waiting.clear()
        answer++
        endsAt = 0
        runCatching {
            track.pause()
            track.flush()
            track.play()
        }
    }

    fun close() {
        closed = true
        waiting.clear()
        runCatching { track.pause(); track.flush() }
        writer.interrupt()
    }

    private companion object {
        const val BITE = 4_800 // 100 ms
        const val LEAD_MS = 100L
        const val ECHO_MS = 250L
    }
}
