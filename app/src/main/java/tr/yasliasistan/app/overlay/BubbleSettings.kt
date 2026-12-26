package tr.yasliasistan.app.overlay

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The floating "Konuş" button is off: the assistant is called by voice. The user may turn it on, and it
 * comes by itself while "Hey yardımcı" cannot listen, so there is always a way to call.
 */
object BubbleSettings {
    private var prefs: SharedPreferences? = null
    private val mutableOn = MutableStateFlow(false)
    val on: StateFlow<Boolean> = mutableOn.asStateFlow()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("bubble_choice", Context.MODE_PRIVATE).also { prefs = it }
        mutableOn.value = p.getBoolean(KEY, false)
    }

    fun set(on: Boolean) {
        prefs?.edit()?.putBoolean(KEY, on)?.apply()
        mutableOn.value = on
    }

    private const val KEY = "on"
}
