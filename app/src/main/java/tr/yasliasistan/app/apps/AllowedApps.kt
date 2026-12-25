package tr.yasliasistan.app.apps

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tr.yasliasistan.core.risk.AllowedAppChoices

/**
 * "İzinli uygulamalar": the apps the assistant may act in. The default list plus what the user added,
 * minus what the user took off. The bank block is not here: it stands above this list ([tr.yasliasistan.core.risk.AppPolicy]).
 */
object AllowedApps {

    private var prefs: SharedPreferences? = null
    private var choices = AllowedAppChoices()
    private val mutableCurrent = MutableStateFlow(choices.allowed())

    val current: StateFlow<Set<String>> = mutableCurrent.asStateFlow()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        choices = AllowedAppChoices(
            added = p.getStringSet(KEY_ADDED, null).orEmpty().toSet(),
            removed = p.getStringSet(KEY_REMOVED, null).orEmpty().toSet(),
        )
        mutableCurrent.value = choices.allowed()
    }

    fun set(packageName: String, on: Boolean) = save(choices.with(packageName, on))

    fun reset() = save(AllowedAppChoices())

    private fun save(new: AllowedAppChoices) {
        choices = new
        prefs?.edit()?.putStringSet(KEY_ADDED, new.added)?.putStringSet(KEY_REMOVED, new.removed)?.apply()
        mutableCurrent.value = new.allowed()
    }

    private const val FILE = "allowed_apps"
    private const val KEY_ADDED = "added"
    private const val KEY_REMOVED = "removed"
}
