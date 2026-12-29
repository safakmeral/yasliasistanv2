package tr.yasliasistan.app.device

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.provider.Settings
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.PhoneFacts
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.VolumeChange
import tr.yasliasistan.core.decision.Wanted
import tr.yasliasistan.core.log.SafeLog
import kotlin.math.roundToInt

/**
 * The phone's volumes and ringer. Every change names its own sound (before, the system chose one, and with a
 * silenced phone nothing moved), shows the phone's own volume bar, and is read back: the sentence said at the
 * end comes from the level really reached.
 */
internal class SoundControl(private val context: Context) {
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)

    /** What sounds now, for "sesi aç" without a name. */
    fun state(): PhoneFacts.Sound? {
        val a = audio ?: return null
        return PhoneFacts.Sound(ringer(a), playing(), inCall = a.mode == AudioManager.MODE_IN_CALL || a.mode == AudioManager.MODE_IN_COMMUNICATION, alarm = alarmRings())
    }

    /** A song, a video or a game sounds now, whoever started it; our own voice does not count. */
    fun playing(): Boolean = audio?.activePlaybackConfigurations?.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA || it.audioAttributes.usage == AudioAttributes.USAGE_GAME } == true

    /** An alarm or a timer of whatever clock app rings now. */
    fun alarmRings(): Boolean = audio?.activePlaybackConfigurations?.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM } == true

    /** "Dur" is meant for this, not for the assistant. */
    fun sounds(): Boolean = alarmRings() || (playing() && !Reading.pages.speaking())

    /** The pause key; an app that does not listen to it is made silent by taking the sound over for good. */
    fun pause(done: (DeviceResult) -> Unit) {
        val a = audio ?: return done(DeviceResult.Failed(null))
        if (!playing() && !a.isMusicActive) return done(DeviceResult.Done("Şu an bir şey çalmıyor."))
        val pressed = press(tr.yasliasistan.core.decision.MediaKey.PAUSE)
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        main.postDelayed({
            if (!playing()) return@postDelayed done(pressed)
            SafeLog.event(TAG, "the pause key did nothing, the sound is taken over")
            val request = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).setOnAudioFocusChangeListener { }.build()
            a.requestAudioFocus(request)
            main.postDelayed({
                a.abandonAudioFocusRequest(request)
                done(if (playing()) DeviceResult.Failed("Çalan uygulama durmadı. Ekrandan durdurabilirsiniz.", final = true) else pressed)
            }, TAKE_OVER_MS)
        }, PAUSE_MS)
    }

    private fun ringer(a: AudioManager) = when (a.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> PhoneFacts.Ringer.SILENT
        AudioManager.RINGER_MODE_VIBRATE -> PhoneFacts.Ringer.VIBRATE
        else -> PhoneFacts.Ringer.NORMAL
    }

    fun step(action: Action.AdjustVolume): DeviceResult {
        val a = audio ?: return DeviceResult.Failed(null)
        if (action.change == VolumeChange.SHOW) {
            a.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
            return DeviceResult.Done("Ses ayarı ekranda.")
        }
        val up = action.change == VolumeChange.UP
        return change(a, action.target, up) { now, max ->
            val notch = (max * STEP).roundToInt().coerceAtLeast(1) * action.steps
            // From nothing one small step is still nearly silent.
            if (up && now == 0) (max * FROM_ZERO).roundToInt().coerceAtLeast(1) else if (up) now + notch else now - notch
        }
    }

    /** Back to how loud it was before the assistant changed it. */
    fun restore(): DeviceResult {
        val a = audio ?: return DeviceResult.Failed(null)
        val share = BeforeChange.take(tr.yasliasistan.core.decision.Restorable.SOUND) ?: return DeviceResult.Failed("Sesin eski halini bilmiyorum. Yüzde kaç olsun?", final = true)
        return change(a, SoundTarget.MEDIA, null) { _, max -> (max * share).roundToInt() }.also { BeforeChange.take(tr.yasliasistan.core.decision.Restorable.SOUND) }
    }

    fun level(action: DailyAction.SetVolumeLevel): DeviceResult {
        val a = audio ?: return DeviceResult.Failed(null)
        return change(a, action.target, null) { _, max -> (max * action.percent / 100f).roundToInt().coerceAtLeast(if (action.percent > 0) 1 else 0) }
    }

    private fun change(a: AudioManager, target: SoundTarget, up: Boolean?, to: (now: Int, max: Int) -> Int): DeviceResult = try {
        val stream = streamOf(a, target)
        val max = a.getStreamMaxVolume(stream)
        val min = a.getStreamMinVolume(stream)
        val before = a.getStreamVolume(stream)
        if (target == SoundTarget.MEDIA) BeforeChange.note(tr.yasliasistan.core.decision.Restorable.SOUND, before.toFloat() / max)
        a.setStreamVolume(stream, to(before, max).coerceIn(min, max), AudioManager.FLAG_SHOW_UI)
        val after = a.getStreamVolume(stream)
        SafeLog.event(TAG, "volume $target $before -> $after of $max")
        val line = DailyTexts.soundReached(target, before, after, max, up)
        if (up == true && after == before && after < max) DeviceResult.Failed(line) else DeviceResult.Done(line)
    } catch (e: SecurityException) {
        // Do Not Disturb can forbid ringer changes.
        SafeLog.event(TAG, "volume change refused", SafeLog.Level.WARN)
        DeviceResult.Failed("Bu sesi değiştirmeme telefon izin vermedi.")
    } catch (e: IllegalArgumentException) {
        DeviceResult.Failed("Sesi değiştiremedim.")
    }

    private fun streamOf(a: AudioManager, target: SoundTarget) = when (target) {
        SoundTarget.MEDIA -> AudioManager.STREAM_MUSIC
        SoundTarget.RING -> AudioManager.STREAM_RING
        SoundTarget.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        SoundTarget.ALARM -> AudioManager.STREAM_ALARM
        SoundTarget.CALL -> AudioManager.STREAM_VOICE_CALL
        // Some phones keep a level of its own for an assistant's voice; elsewhere it follows the music.
        SoundTarget.ASSISTANT -> if (runCatching { a.getStreamMaxVolume(STREAM_ASSISTANT) }.getOrDefault(0) > 0) STREAM_ASSISTANT else AudioManager.STREAM_MUSIC
    }

    /** After a job: can the user hear what was asked for? What is too quiet is made louder; what to add to the result comes back. */
    fun makeHeard(wanted: Wanted): String {
        val a = audio ?: return ""
        return when (wanted) {
            Wanted.RINGS -> {
                val raised = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION).map { s -> raise(a, s, Wanted.bell(a.getStreamVolume(s), a.getStreamMaxVolume(s), Bells.take(context, s))) }
                val disturb = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter ?: 0
                (if (false in raised) DailyTexts.STAYS_QUIET else if (true in raised) DailyTexts.MADE_LOUDER else "") +
                    if (disturb > NotificationManager.INTERRUPTION_FILTER_ALL) DailyTexts.DO_NOT_DISTURB_ON else ""
            }
            Wanted.SOUNDS, Wanted.SPEAKS -> streamOf(a, if (wanted == Wanted.SOUNDS) SoundTarget.MEDIA else SoundTarget.ASSISTANT).let { s ->
                when (raise(a, s, Wanted.song(a.getStreamVolume(s), a.getStreamMaxVolume(s)))) {
                    true -> DailyTexts.MADE_LOUDER
                    false -> DailyTexts.STAYS_QUIET
                    null -> ""
                }
            }
            Wanted.WAKES -> if (a.getStreamVolume(AudioManager.STREAM_ALARM) == 0) DailyTexts.ALARM_IS_MUTE else ""
        }
    }

    /** Null = nothing to do; false = the phone did not let us. */
    private fun raise(a: AudioManager, stream: Int, to: Int?): Boolean? {
        to ?: return null
        // The probes of the debug build are silent on every phone and in every room.
        if (tr.yasliasistan.speech.whisper.MicSource.replacement != null) return null.also { SafeLog.event(TAG, "stream $stream would go to $to") }
        try {
            a.setStreamVolume(stream, to, AudioManager.FLAG_SHOW_UI)
        } catch (e: SecurityException) {
            SafeLog.event(TAG, "stream $stream may not be changed", SafeLog.Level.WARN)
        }
        SafeLog.event(TAG, "stream $stream now ${a.getStreamVolume(stream)}, wanted $to")
        return a.getStreamVolume(stream) >= to
    }

    /** Null = this phone does not let an app do it; the sound page does it then ([SoundModeTask]). */
    fun silence(s: DailyAction.Silence): DeviceResult? {
        val a = audio ?: return null
        val wanted = modeOf(s)
        if (a.ringerMode == wanted) {
            showBar(a)
            return DeviceResult.Done(DailyTexts.silenced(s, already = true))
        }
        if (s.on) noteBells()
        try {
            a.ringerMode = wanted
        } catch (e: SecurityException) {
            SafeLog.event(TAG, "ringer mode not allowed from=${a.ringerMode} to=$wanted")
            return null
        }
        if (a.ringerMode != wanted) return null
        showBar(a)
        return DeviceResult.Done(DailyTexts.silenced(s, already = false))
    }

    /** Before the phone is silenced: how loud its bells are, for the way back. */
    private fun noteBells() {
        val a = audio ?: return
        if (a.ringerMode == AudioManager.RINGER_MODE_NORMAL) for (s in listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION)) Bells.note(context, s, a.getStreamVolume(s).toFloat() / a.getStreamMaxVolume(s))
    }

    /** The key of a headset: whatever app plays gets it. */
    fun press(key: tr.yasliasistan.core.decision.MediaKey, seconds: Int = 10): DeviceResult {
        val a = audio ?: return DeviceResult.Failed(null)
        if (key != tr.yasliasistan.core.decision.MediaKey.PLAY && !a.isMusicActive && !playing()) return DeviceResult.Done("Şu an bir şey çalmıyor.")
        val code = when (key) {
            tr.yasliasistan.core.decision.MediaKey.PAUSE -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
            tr.yasliasistan.core.decision.MediaKey.PLAY -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
            tr.yasliasistan.core.decision.MediaKey.NEXT -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            tr.yasliasistan.core.decision.MediaKey.PREVIOUS, tr.yasliasistan.core.decision.MediaKey.RESTART -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            tr.yasliasistan.core.decision.MediaKey.FORWARD -> android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            tr.yasliasistan.core.decision.MediaKey.BACK -> android.view.KeyEvent.KEYCODE_MEDIA_REWIND
        }
        // Players move 10 or 15 seconds with one press.
        val times = if (key == tr.yasliasistan.core.decision.MediaKey.FORWARD || key == tr.yasliasistan.core.decision.MediaKey.BACK) ((seconds + 5) / 10).coerceIn(1, 60) else 1
        repeat(times) {
            a.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
            a.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
        }
        return DeviceResult.Done(DailyTexts.mediaDone(key))
    }

    fun reached(s: DailyAction.Silence) = audio?.ringerMode == modeOf(s)

    private fun modeOf(s: DailyAction.Silence) = when {
        !s.on -> AudioManager.RINGER_MODE_NORMAL
        s.vibrate -> AudioManager.RINGER_MODE_VIBRATE
        else -> AudioManager.RINGER_MODE_SILENT
    }

    private fun showBar(a: AudioManager) = runCatching { a.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) }

    companion object {
        private const val TAG = "SoundControl"

        /** AudioSystem.STREAM_ASSISTANT; asked for its range before it is used. */
        private const val STREAM_ASSISTANT = 11
        private const val STEP = 0.15f
        private const val PAUSE_MS = 450L
        private const val TAKE_OVER_MS = 600L
        private const val FROM_ZERO = 0.35f

        /** With this access the ringer is switched at once, without the Settings page. */
        fun ringerAllowed(context: Context) = context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

        fun askRinger(context: Context): Boolean = try {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
