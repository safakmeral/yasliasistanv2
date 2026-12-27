package tr.yasliasistan.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import tr.yasliasistan.core.log.SafeLog

/**
 * While the assistant listens, whatever plays is asked to go quieter (the phone's own "duck"), so that the
 * user is heard over a song and need not shout. The song goes on; it is as loud as before once the listening
 * is over. Main thread only.
 */
internal class MusicQuieter(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var held: AudioFocusRequest? = null

    fun set(on: Boolean) {
        val a = audio ?: return
        if (!on) {
            held?.let { a.abandonAudioFocusRequest(it) }
            held = null
            return
        }
        if (held != null || !a.isMusicActive) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            // Another app started to play: ours is gone, it may be asked for again.
            .setOnAudioFocusChangeListener { change -> if (change == AudioManager.AUDIOFOCUS_LOSS) held = null }
            .build()
        if (a.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) held = request
        SafeLog.event("Music", "asked to be quieter: ${held != null}")
    }
}
