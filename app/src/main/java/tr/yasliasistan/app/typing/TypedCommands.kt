package tr.yasliasistan.app.typing

/**
 * Hands typed text from [TypeCommandActivity] to the accessibility service in the same process.
 * Nothing is stored: if no service listens, the text is dropped. Main thread only.
 */
object TypedCommands {

    interface Listener {
        fun onTyped(text: String)
        fun onTypingCancelled()

        /** The big "Konuş" button of the home screen: the same as a tap on the bubble (B6). */
        fun onSpeakRequested()
    }

    private var listener: Listener? = null

    fun register(listener: Listener?) {
        this.listener = listener
    }

    fun submit(text: String) {
        listener?.onTyped(text)
    }

    /** False when the service is off (nobody can listen). */
    fun speak(): Boolean {
        listener?.onSpeakRequested() ?: return false
        return true
    }

    fun cancel() {
        listener?.onTypingCancelled()
    }
}
