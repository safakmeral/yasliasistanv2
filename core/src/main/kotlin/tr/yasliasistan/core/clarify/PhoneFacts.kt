package tr.yasliasistan.core.clarify

import java.time.LocalDateTime

/** Facts the phone knows without the internet; read only when asked (B2). */
interface PhoneFacts {
    fun now(): LocalDateTime

    /** null = could not be read. */
    fun battery(): Battery?

    data class Battery(val percent: Int, val charging: Boolean)
}
