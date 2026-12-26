package tr.yasliasistan.app.apps

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tr.yasliasistan.core.risk.AllowedAppChoices

/**
 * The assistant may act in every app; here are the ones the user turned off. The bank block is not here:
 * it stands above this list ([tr.yasliasistan.core.risk.AppPolicy]).
 */
object AllowedApps {

    private var prefs: SharedPreferences? = null
    private var packages: PackageManager? = null
    private var choices = AllowedAppChoices()
    private val labels = ConcurrentHashMap<String, String>()
    private val mutableRemoved = MutableStateFlow(choices.removed)

    val removed: StateFlow<Set<String>> = mutableRemoved.asStateFlow()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        packages = context.applicationContext.packageManager
        choices = AllowedAppChoices(removed = p.getStringSet(KEY_REMOVED, null).orEmpty().toSet())
        mutableRemoved.value = choices.removed
    }

    fun set(packageName: String, on: Boolean) = save(choices.with(packageName, on))

    fun reset() = save(AllowedAppChoices())

    /** The app's own name (a bank is also known by it); null when the phone does not show it to us. */
    fun labelOf(packageName: String): String? {
        labels[packageName]?.let { return it }
        val pm = packages ?: return null
        return try {
            pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString().also { labels[packageName] = it }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun save(new: AllowedAppChoices) {
        choices = new
        prefs?.edit()?.putStringSet(KEY_REMOVED, new.removed)?.apply()
        mutableRemoved.value = new.removed
    }

    private const val FILE = "allowed_apps"
    private const val KEY_REMOVED = "removed"
}
