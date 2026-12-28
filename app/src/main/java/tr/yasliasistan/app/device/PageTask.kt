package tr.yasliasistan.app.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhonePage

/**
 * The phone's own pages (28.12.2026). Each has a name in Android itself, the same on every maker's phone; where one is
 * missing the nearest page above it is opened, and at last the settings.
 */
internal class PageTask(private val context: Context) {

    fun run(a: DailyAction.OpenPage): DeviceResult {
        for (intent in intents(a) + Intent(Settings.ACTION_SETTINGS)) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                return if (intent.action == Settings.ACTION_SETTINGS) DeviceResult.Failed(null) else DeviceResult.Done(DailyTexts.pageOpen(a.page, a.app))
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            }
        }
        return DeviceResult.Failed(null)
    }

    private fun intents(a: DailyAction.OpenPage): List<Intent> {
        val names: List<String> = when (a.page) {
            PhonePage.RINGTONE -> listOf(Settings.ACTION_SOUND_SETTINGS)
            PhonePage.STORAGE -> listOf(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "android.os.storage.action.MANAGE_STORAGE")
            PhonePage.BATTERY_USE -> listOf(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS)
            PhonePage.BATTERY_SAVER -> listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS, Intent.ACTION_POWER_USAGE_SUMMARY)
            PhonePage.UPDATE -> listOf("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS)
            PhonePage.FONT -> listOf("android.settings.TEXT_READING_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS)
            PhonePage.LANGUAGE -> listOf(Settings.ACTION_LOCALE_SETTINGS)
            PhonePage.KEYBOARD -> listOf(Settings.ACTION_INPUT_METHOD_SETTINGS)
            PhonePage.FINGERPRINT, PhonePage.LOCK -> listOf(Settings.ACTION_SECURITY_SETTINGS)
            PhonePage.PRIVACY -> listOf(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS)
            PhonePage.APPS -> listOf(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS)
            PhonePage.NFC -> listOf(Settings.ACTION_NFC_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
            PhonePage.HOTSPOT -> listOf("android.settings.TETHER_SETTINGS", "com.android.settings.TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS)
            PhonePage.WIFI_LIST -> listOf(Settings.ACTION_WIFI_SETTINGS)
            PhonePage.BLUETOOTH_LIST -> listOf(Settings.ACTION_BLUETOOTH_SETTINGS)
            PhonePage.DATA_USAGE -> listOf(Settings.ACTION_DATA_USAGE_SETTINGS, "android.settings.MOBILE_DATA_USAGE", Settings.ACTION_WIRELESS_SETTINGS)
            PhonePage.NIGHT_LIGHT -> listOf(Settings.ACTION_NIGHT_DISPLAY_SETTINGS, Settings.ACTION_DISPLAY_SETTINGS)
            PhonePage.SCREEN_SAVER -> listOf(Settings.ACTION_DREAM_SETTINGS, Settings.ACTION_DISPLAY_SETTINGS)
            PhonePage.DISPLAY -> listOf(Settings.ACTION_DISPLAY_SETTINGS)
            PhonePage.DATE_TIME -> listOf(Settings.ACTION_DATE_SETTINGS)
            PhonePage.ACCESSIBILITY -> listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            PhonePage.ACCOUNTS -> listOf(Settings.ACTION_SYNC_SETTINGS)
            PhonePage.DEFAULT_APPS -> listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS)
            PhonePage.CAST -> listOf(Settings.ACTION_CAST_SETTINGS, "android.settings.WIFI_DISPLAY_SETTINGS")
            PhonePage.PRINT -> listOf(Settings.ACTION_PRINT_SETTINGS)
            PhonePage.ABOUT -> listOf(Settings.ACTION_DEVICE_INFO_SETTINGS)
            PhonePage.NOTIFICATIONS -> listOf("android.settings.NOTIFICATION_SETTINGS", Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS, Settings.ACTION_SOUND_SETTINGS)
            PhonePage.EMERGENCY_INFO -> listOf("android.settings.EMERGENCY_GESTURE_SETTINGS", "android.settings.EDIT_EMERGENCY_INFO", Settings.ACTION_SECURITY_SETTINGS)
            PhonePage.LOCATION -> listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            PhonePage.SIM -> listOf("android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS)
            PhonePage.APP_NOTIFICATIONS, PhonePage.APP_INFO -> emptyList()
        }
        val app = a.app?.packageName
        val own = when {
            app == null -> emptyList()
            a.page == PhonePage.APP_NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app), details(app))
            else -> listOf(details(app))
        }
        return own + names.map(::Intent)
    }

    private fun details(app: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app, null))
}
