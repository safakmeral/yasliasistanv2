package tr.yasliasistan.speech.whisper

/** Knows one word only, "Liva", and hears it in the running sound: from further away and through noise. */
interface CallSpotter {
    /** One frame of the microphone; how sure it is that the word has just ended (0..1), below 0 = nothing new to say. */
    fun hear(frame: ShortArray, length: Int): Float

    /** Forgets everything heard and is ready for a new microphone at once. */
    fun reset()

    /** Lets the models go; it is not used after this. */
    fun close()
}

/** Set while the user lets the app keep what opened it; gets the ear ("model", "kulak"), how sure it was (0..100) and the sound. */
object CallSounds {
    @Volatile
    var keep: ((String, Int, ShortArray) -> Unit)? = null
}

/** The app hands over how a [CallSpotter] is made; null = this phone has none, then only the small ear listens. */
object CallSpotters {
    @Volatile
    var create: (() -> CallSpotter?)? = null
}
