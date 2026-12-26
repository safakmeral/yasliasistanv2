package tr.yasliasistan.speech.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.SystemClock
import tr.yasliasistan.core.log.SafeLog

/**
 * A loudspeaker amplifier and, much more, a Bluetooth headset fall asleep between sentences and swallow the
 * first syllable of the next one ("dam" for "adam"). While the assistant talks, a track of pure silence keeps
 * them awake; the first sentence after a rest waits a moment for them. Main thread only.
 */
internal class OutputWarmer(context: Context, private val handler: Handler) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var track: AudioTrack? = null
    private var awakeSince = 0L
    private val rest = Runnable(::sleep)

    /** Wakes the output and keeps it so for a while; returns how long the next sentence should wait. */
    fun wake(): Long {
        handler.removeCallbacks(rest)
        handler.postDelayed(rest, KEEP_MS)
        val now = SystemClock.elapsedRealtime()
        if (track == null) {
            track = open() ?: return 0
            awakeSince = now
        }
        val needed = if (wireless()) WIRELESS_MS else SPEAKER_MS
        return (awakeSince + needed - now).coerceAtLeast(0)
    }

    fun sleep() {
        handler.removeCallbacks(rest)
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }

    private fun wireless(): Boolean = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type in BLE_TYPES
    }

    private fun open(): AudioTrack? = try {
        val silence = ByteArray(RATE * 2) // one second, repeated
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(silence.size)
            .build()
            .also {
                it.write(silence, 0, silence.size)
                it.setLoopPoints(0, RATE, -1)
                it.play()
            }
    } catch (e: RuntimeException) {
        SafeLog.event("Tts", "output not kept awake: ${e.javaClass.simpleName}", SafeLog.Level.WARN)
        null
    }

    private companion object {
        const val RATE = 24_000
        const val KEEP_MS = 20_000L
        const val SPEAKER_MS = 150L
        const val WIRELESS_MS = 600L

        /** BLE headset and speaker (constants of Android 12). */
        val BLE_TYPES = setOf(26, 27)
    }
}
