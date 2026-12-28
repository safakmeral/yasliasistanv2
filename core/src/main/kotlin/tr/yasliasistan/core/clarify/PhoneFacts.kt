package tr.yasliasistan.core.clarify

import java.time.LocalDateTime

/** Facts the phone knows without the internet; read only when asked (B2). */
interface PhoneFacts {
    fun now(): LocalDateTime

    /** null = could not be read. */
    fun battery(): Battery?

    /** The district the user said they live in; null = never asked. */
    fun district(): String? = null

    /** The home address the user said; null = never asked. It stays on the phone. */
    fun home(): String? = null

    /** Pharmacies on duty found a moment ago ("Serap Eczanesi, adres"), to choose one of them. */
    fun duty(): List<String> = emptyList()

    /** What sounds now; null = not known, then nothing is guessed from it. */
    fun sound(): Sound? = null

    /** Free and whole storage; null = not known. */
    fun storage(): Storage? = null

    /** "Samsung Galaxy A15"; null = not known. */
    fun model(): String? = null

    /** "Android 16"; null = not known. */
    fun system(): String? = null

    data class Storage(val freeBytes: Long, val totalBytes: Long)

    enum class Ringer { NORMAL, VIBRATE, SILENT }

    /** [mediaPlaying]: music or a video sounds, or did when the user began to speak. */
    data class Sound(val ringer: Ringer, val mediaPlaying: Boolean, val inCall: Boolean = false)

    data class Battery(val percent: Int, val charging: Boolean)
}
