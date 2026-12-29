package tr.yasliasistan.app.wake

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The user's choice for "Liva"; off until the user turns it on (B8). */
object WakeSettings {
    private var prefs: SharedPreferences? = null
    private val mutableOn = MutableStateFlow(false)
    val on: StateFlow<Boolean> = mutableOn.asStateFlow()

    /** Another page of ours needs the microphone for itself; "Liva" waits. */
    val held = MutableStateFlow(false)

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("wake", Context.MODE_PRIVATE).also { prefs = it }
        mutableOn.value = p.getBoolean(KEY, false)
    }

    fun set(on: Boolean) {
        prefs?.edit()?.putBoolean(KEY, on)?.apply()
        mutableOn.value = on
    }

    private const val KEY = "on"
}
