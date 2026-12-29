package tr.yasliasistan.app.device

import android.content.Context
import android.content.pm.PackageManager
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.risk.AppPolicy

/**
 * The pages of this phone's settings that may be opened from outside, by their own names (AOSP keeps one activity
 * for each, `Settings$...Activity`). Shortcuts, dialogs and steps of routines are left out: they switch things.
 */
internal fun Context.settingPages(): List<InstalledApp> = AppPolicy.SETTINGS_PARTS.flatMap { p ->
    val info = try {
        packageManager.getPackageInfo(p, PackageManager.GET_ACTIVITIES)
    } catch (e: PackageManager.NameNotFoundException) {
        return@flatMap emptyList()
    }
    val whole = info.applicationInfo?.loadLabel(packageManager)?.toString()
    info.activities.orEmpty()
        .filter { it.exported && it.enabled && it.permission == null && (if (p == SETTINGS) ("Settings$" in it.name || it.name.endsWith("Fragment")) else it.name.endsWith("Activity") && OTHER.none { o -> o in it.name }) }
        .map { InstalledApp(it.loadLabel(packageManager).toString().trim(), p, it.name) }
        .filter { it.label.isNotEmpty() && it.label != whole }
    // The page itself has the shortest name; the same page for one app or a desktop is longer.
}.sortedBy { it.activityName.length }.distinctBy { it.label }

private const val SETTINGS = "com.android.settings"
private val OTHER = listOf("Shortcut", "Routine", "Dialog", "Widget", "Tutorial")
