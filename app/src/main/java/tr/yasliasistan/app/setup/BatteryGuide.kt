package tr.yasliasistan.app.setup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import tr.yasliasistan.app.R

/** Which maker's battery menu is described. Pure logic; menu names differ, the job is the same (B7). */
enum class BatteryMenu(val steps: Int) {
    SAMSUNG(R.string.battery_steps_samsung),
    XIAOMI(R.string.battery_steps_xiaomi),
    OPPO(R.string.battery_steps_oppo),
    OTHER(R.string.battery_steps_other);

    companion object {
        fun of(maker: String): BatteryMenu = when (maker.lowercase(java.util.Locale.ROOT)) {
            "samsung" -> SAMSUNG
            "xiaomi", "redmi", "poco" -> XIAOMI
            "oppo", "realme", "oneplus" -> OPPO
            else -> OTHER
        }
    }
}

/** Battery limits of the phone can stop the assistant; only the user can lift them, in Settings. */
object BatteryGuide {

    fun unrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    /** The phone's own small window "Arka planda çalışsın mı?": one tap, the same on every maker. */
    @android.annotation.SuppressLint("BatteryLife")
    fun ask(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))) || open(context)

    /** The app's own page has the battery choice on every maker; the general list is the fallback. */
    fun open(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) ||
            start(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) ||
            start(context, Intent(Settings.ACTION_SETTINGS))

    /**
     * Xiaomi: an app that is not in front may not open another one ("Permission Denied Activity" in its log) until
     * the user allows it on Xiaomi's own permission page. Android has no question of its own for it.
     */
    fun openXiaomiPermissions(context: Context): Boolean =
        start(context, Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", context.packageName)) || open(context)

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
