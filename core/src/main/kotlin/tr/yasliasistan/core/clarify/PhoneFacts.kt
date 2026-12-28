package tr.yasliasistan.core.clarify

import java.time.LocalDateTime

/** Facts the phone knows without the internet; read only when asked (B2). */
interface PhoneFacts {
    fun now(): LocalDateTime

    /** null = could not be read. */
    fun battery(): Battery?

    /** The district the user said they live in; null = never asked. */
    fun district(): String? = null

    /** The user's own notes, oldest first. */
    fun notes(): List<String> = emptyList()

    /** The home address the user said; null = never asked. It stays on the phone. */
    fun home(): String? = null

    /** Pharmacies on duty found a moment ago ("Serap Eczanesi, adres"), to choose one of them. */
    fun duty(): List<String> = emptyList()

    /** The package of the app in front; null = not known. Only looked at on the phone. */
    fun front(): String? = null

    /** A page is being read aloud part by part, and something of it is left. */
    fun reading(): Boolean = false

    /** What sounds now; null = not known, then nothing is guessed from it. */
    fun sound(): Sound? = null

    /** Free and whole storage; null = not known. */
    fun storage(): Storage? = null

    /** "Samsung Galaxy A15"; null = not known. */
    fun model(): String? = null

    /** "Android 16"; null = not known. */
    fun system(): String? = null

    /** The next time an alarm rings; null = none is set. */
    fun nextAlarm(): LocalDateTime? = null

    /** Seconds until the timer we started rings; null = none is known to run. */
    fun timerLeft(): Int? = null

    /** Since when the phone runs; null = not known. */
    fun runningMinutes(): Long? = null

    /** Is this switch on now? null = the phone does not tell. */
    fun isOn(toggle: tr.yasliasistan.core.decision.PhoneToggle): Boolean? = null

    data class Storage(val freeBytes: Long, val totalBytes: Long)

    enum class Ringer { NORMAL, VIBRATE, SILENT }

    /** [mediaPlaying]: music or a video sounds, or did when the user began to speak. */
    data class Sound(val ringer: Ringer, val mediaPlaying: Boolean, val inCall: Boolean = false, /** An alarm or a timer rings. */ val alarm: Boolean = false)

    data class Battery(val percent: Int, val charging: Boolean)
}
