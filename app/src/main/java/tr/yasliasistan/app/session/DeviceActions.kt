package tr.yasliasistan.app.session

import tr.yasliasistan.core.decision.Action

/** Outcome of a device action; texts are already in Turkish (strings.xml). */
sealed interface DeviceResult {
    /** [back]: another page was opened only to do the job; the user is brought back to where they were. */
    data class Done(val text: String, val back: Boolean = false) : DeviceResult

    /** [text] null = the generic "Bunu yapamadım."; [final]: stopped by the user or simply so, no other way is tried. */
    data class Failed(val text: String?, val final: Boolean = false) : DeviceResult
}

/**
 * Runs the actions of the clarification rules (G-37): dialer, message screen, volume, settings
 * screens, our contacts permission screen. Opening an app stays in [SessionPorts.launch].
 */
fun interface DeviceActions {
    fun run(action: Action): DeviceResult

    /** Actions that take several screen steps ("Sen yap"); [done] is called once, on the main thread. */
    fun runAsync(action: Action, done: (DeviceResult) -> Unit) = done(run(action))

    /** Something plays now. */
    fun playing(): Boolean = false

    /** What the user asked to hear plays with the sound at nothing: it is made loud enough. */
    fun letHear() = Unit

    companion object {
        val NONE = DeviceActions { DeviceResult.Failed(null) }
    }
}
