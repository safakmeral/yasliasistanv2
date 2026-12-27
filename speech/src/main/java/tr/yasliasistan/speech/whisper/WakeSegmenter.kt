package tr.yasliasistan.speech.whisper

/**
 * Cuts the microphone stream into short spoken pieces for "Liva" (B8): only speech reaches the
 * model, and of a long sentence only its beginning, where the call would be. Audio stays in memory
 * and is wiped after use (NFG-49). Pure Kotlin, unit-tested on the JVM.
 */
class WakeSegmenter(private val vad: EnergyVad = EnergyVad()) {

    private val buffer = SpeechAudioBuffer(maxSamples = MAX_SAMPLES + LEAD_SAMPLES, initialCapacity = MAX_SAMPLES + LEAD_SAMPLES)
    /** Somebody is talking right now. */
    @Volatile
    var speaking = false
        private set
    private var taken = false

    /** Returns a clip to recognize, or null. */
    fun onFrame(frame: ShortArray, length: Int): FloatArray? {
        val speech = vad.process(frame, length)
        if (!speech) {
            val clip = if (speaking && !taken) buffer.speechClip(PAD_SAMPLES, MIN_SAMPLES, ONSET_SAMPLES) else null
            if (speaking) buffer.wipe()
            speaking = false
            taken = false
            // Quiet frames are kept only as the lead-in of the next word.
            if (buffer.size >= LEAD_SAMPLES) buffer.wipe()
            buffer.append(frame, length, isSpeech = false)
            return clip
        }
        speaking = true
        if (taken) return null
        buffer.append(frame, length, isSpeech = true)
        if (buffer.size < MAX_SAMPLES) return null
        taken = true // the rest of a long sentence is not looked at
        return buffer.speechClip(PAD_SAMPLES, MIN_SAMPLES, ONSET_SAMPLES).also { buffer.wipe() }
    }

    fun wipe() {
        buffer.wipe()
        vad.reset()
        speaking = false
        taken = false
    }

    companion object {
        private const val RATE = WavAudio.WHISPER_RATE
        const val MAX_SAMPLES = RATE * 5 / 2
        const val LEAD_SAMPLES = RATE * 3 / 10
        private const val PAD_SAMPLES = RATE / 10
        private const val ONSET_SAMPLES = RATE / 10
        private const val MIN_SAMPLES = RATE * 5 / 4
    }
}
