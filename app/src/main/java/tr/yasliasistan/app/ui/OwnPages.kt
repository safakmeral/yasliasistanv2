package tr.yasliasistan.app.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether one of the app's own pages is in front (fed by the activity callbacks of AssistantApp). */
object OwnPages {
    private val mutableInFront = MutableStateFlow(false)
    val inFront: StateFlow<Boolean> = mutableInFront.asStateFlow()

    internal fun set(value: Boolean) {
        mutableInFront.value = value
    }
}
