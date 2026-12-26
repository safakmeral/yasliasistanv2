package tr.yasliasistan.app.device

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import tr.yasliasistan.app.accessibility.ScreenActions
import tr.yasliasistan.app.emergency.EmergencyActivity
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.PhoneFacts
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.log.SafeLog
import java.time.LocalDateTime
import kotlin.math.roundToInt

/** Time and battery of this phone; the battery is read from the sticky system broadcast (no permission). */
class AndroidPhoneFacts(context: Context) : PhoneFacts {
    private val context = context.applicationContext

    override fun now(): LocalDateTime = LocalDateTime.now()

    override fun battery(): PhoneFacts.Battery? {
        val i = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return PhoneFacts.Battery(level * 100 / scale, charging)
    }
}

/**
 * Android side of the everyday jobs that need one intent or one system call (final plan, B2). Every
 * intent has a fallback or a plain sentence; nothing is chosen by a fixed place or package alone.
 * Labels, numbers and queries are never logged. Switches, sliders, calls and messages, which take
 * several screen steps, are in [SwitchTask], [SliderTask] and [ApprovedPressTask].
 */
internal class DailyDeviceActions(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    fun run(action: DailyAction): DeviceResult = when (action) {
        is DailyAction.SetAlarm -> alarm(action)
        DailyAction.ShowAlarms -> start("Alarmlarınız ekranda.", Intent(AlarmClock.ACTION_SHOW_ALARMS))
        is DailyAction.StartTimer -> start(
            "${DailyTexts.length(action.seconds)} başladı.",
            Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, action.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true),
            failed = "Saat uygulamasında zamanlayıcıyı başlatamadım.",
        )
        is DailyAction.Torch -> torch(action.on)
        is DailyAction.Silence -> silence(action.on)
        is DailyAction.SetVolumeLevel -> volume(action.percent)
        is DailyAction.Move -> move(action.move)
        is DailyAction.OpenCamera -> start(
            if (action.video) "Kamera açık. Çekmek için kırmızı düğmeye basın." else "Kamera açık. Çekmek için büyük yuvarlak düğmeye basın.",
            Intent(if (action.video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            failed = "Kamerayı açamadım.",
        )
        is DailyAction.ShowPhotos -> start(
            if (action.latest) "Fotoğraflarınız ekranda. Son çektiğiniz en üstte ya da en altta duruyor." else "Fotoğraflarınız ekranda.",
            galleryPage().fresh(),
            Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
            failed = "Fotoğraf uygulamasını açamadım.",
        )
        is DailyAction.Search -> search(action)
        // The video is chosen on the screen: PlayTask. This is the plain search for a phone without YouTube.
        is DailyAction.Play -> search(DailyAction.Search(SearchPlace.YOUTUBE, action.query))
        DailyAction.ShowDownloads -> start(
            "İndirilenler klasörü ekranda.",
            Intent("android.intent.action.VIEW_DOWNLOADS").fresh(),
            failed = "Dosya uygulamasını açamadım.",
        )
        DailyAction.ShowCalls -> start(
            "Aramalarınız ekranda.",
            Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE).fresh(),
            Intent(Intent.ACTION_DIAL),
        )
        is DailyAction.AddContact -> start(
            "Bilgileri kontrol edip Kaydet'e dokunun.",
            Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).apply {
                action.name?.let { putExtra(ContactsContract.Intents.Insert.NAME, it) }
                action.number?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
            },
            failed = "Rehberi açamadım.",
        )
        is DailyAction.AddEvent -> start(
            if (action.start == null) "Tarihi seçip Kaydet'e dokunun." else "Bilgileri kontrol edip Kaydet'e dokunun.",
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
                action.title?.let { putExtra(CalendarContract.Events.TITLE, it.replaceFirstChar { c -> c.titlecase(java.util.Locale.forLanguageTag("tr")) }) }
                action.start?.let {
                    // A whole day is given in UTC, as the calendar keeps it.
                    val zone = if (action.allDay) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault()
                    val begin = it.atZone(zone).toInstant().toEpochMilli()
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + if (action.allDay) DAY_MS else HOUR_MS)
                    putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, action.allDay)
                }
            },
            failed = "Takvimi açamadım.",
        )
        DailyAction.Emergency -> {
            EmergencyActivity.start(context)
            DeviceResult.Done("Aramak için kırmızı düğmeye basın.")
        }
        // Several screen steps: AndroidDeviceActions.runAsync.
        is DailyAction.SetSwitch, is DailyAction.CallNumber, is DailyAction.Teach -> DeviceResult.Failed(null)
    }

    private fun alarm(a: DailyAction.SetAlarm): DeviceResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, a.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        a.label?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        // Calendar counts from Sunday = 1; ours from Monday = 1.
        if (a.weekdays.isNotEmpty()) intent.putExtra(AlarmClock.EXTRA_DAYS, ArrayList(a.weekdays.sorted().map { it % 7 + 1 }))
        return start(DailyTexts.alarmDone(a), intent, failed = "Saat uygulamasında alarm kuramadım.")
    }

    private fun torch(on: Boolean): DeviceResult {
        val cameras = context.getSystemService(CameraManager::class.java) ?: return DeviceResult.Failed(NO_TORCH)
        return try {
            val id = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                ?: return DeviceResult.Failed(NO_TORCH)
            cameras.setTorchMode(id, on)
            DeviceResult.Done(if (on) "Fener yanıyor." else "Fener söndü.")
        } catch (e: CameraAccessException) {
            DeviceResult.Failed("Feneri şu an kullanamıyorum. Kamera açıksa kapatıp yeniden deneyin.")
        } catch (e: IllegalArgumentException) {
            DeviceResult.Failed(NO_TORCH)
        }
    }

    /** Full silence needs the Do Not Disturb access, which is not asked for; then vibration is used. */
    private fun silence(on: Boolean): DeviceResult {
        val audio = context.getSystemService(AudioManager::class.java) ?: return DeviceResult.Failed(null)
        fun mode(m: Int): Boolean = try {
            audio.ringerMode = m
            audio.ringerMode == m
        } catch (e: SecurityException) {
            false
        }
        if (!on) return if (mode(AudioManager.RINGER_MODE_NORMAL)) DeviceResult.Done(LOUD) else DeviceResult.Failed(null)
        if (audio.ringerMode == AudioManager.RINGER_MODE_SILENT) return DeviceResult.Done("Telefon zaten sessizde.")
        val mayGoSilent = context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
        return when {
            mayGoSilent && mode(AudioManager.RINGER_MODE_SILENT) -> DeviceResult.Done("Telefon sessizde.")
            mode(AudioManager.RINGER_MODE_VIBRATE) -> DeviceResult.Done("Telefon çalmayacak, yalnızca titreyecek.")
            else -> DeviceResult.Failed("Telefonu sessize alamadım.")
        }
    }

    /** What people call "the volume": media and ringing together; ringing is never taken to zero here. */
    private fun volume(percent: Int): DeviceResult {
        val audio = context.getSystemService(AudioManager::class.java) ?: return DeviceResult.Failed(null)
        fun set(stream: Int, atLeast: Int, flags: Int) {
            val max = audio.getStreamMaxVolume(stream)
            audio.setStreamVolume(stream, (max * percent / 100f).roundToInt().coerceIn(atLeast, max), flags)
        }
        return try {
            set(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
            if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) set(AudioManager.STREAM_RING, 1, 0)
            DeviceResult.Done("Ses yüzde $percent.")
        } catch (e: SecurityException) {
            DeviceResult.Failed("Sesi değiştiremedim.")
        }
    }

    private fun move(m: PhoneMove): DeviceResult {
        val global = ScreenActions.global ?: return DeviceResult.Failed("Önce asistanın erişilebilirlik iznini açmanız gerekiyor.")
        val (code, done) = when (m) {
            PhoneMove.HOME -> AccessibilityService.GLOBAL_ACTION_HOME to "Ana ekrandasınız."
            PhoneMove.BACK -> AccessibilityService.GLOBAL_ACTION_BACK to "Geri döndüm."
            PhoneMove.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS to "Bildirimleriniz ekranda."
            PhoneMove.SCREENSHOT -> {
                // The assistant's own panel should not cover the picture.
                main.postDelayed({ ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }, SCREENSHOT_DELAY_MS)
                return DeviceResult.Done("Ekranın resmini çektim. Fotoğraflarınızda bulabilirsiniz.")
            }
        }
        return if (global(code)) DeviceResult.Done(done) else DeviceResult.Failed(null)
    }

    private fun search(s: DailyAction.Search): DeviceResult {
        val q = Uri.encode(s.query)
        fun view(url: String, pkg: String? = null) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
        val noBrowser = "Bunu açacak bir uygulama bulamadım."
        return when (s.place) {
            SearchPlace.WEB -> start("Sonuçlar ekranda.", view("https://www.google.com/search?q=$q"), failed = noBrowser)
            SearchPlace.YOUTUBE -> start(
                "Videolar ekranda.",
                view("https://www.youtube.com/results?search_query=$q", "com.google.android.youtube"),
                view("https://www.youtube.com/results?search_query=$q"),
                failed = noBrowser,
            )
            SearchPlace.MAP -> start("Harita ekranda.", view("geo:0,0?q=$q"), view("https://www.google.com/maps/search/?api=1&query=$q"), failed = noBrowser)
            SearchPlace.ROUTE -> start(
                "Yol tarifi ekranda. Gitmek için Başlat'a dokunun.",
                view("https://www.google.com/maps/dir/?api=1&destination=$q", "com.google.android.apps.maps"),
                view("geo:0,0?q=$q"),
                view("https://www.google.com/maps/dir/?api=1&destination=$q"),
                failed = noBrowser,
            )
        }
    }

    /**
     * The gallery's own first page. Samsung's gallery does not answer the general "open the gallery" call (its filter
     * has no default category) and the next one, "show the pictures", opened a single broken picture; so it is looked up.
     */
    private fun galleryPage(): Intent {
        val pm = context.packageManager
        val general = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        val pick = pm.queryIntentActivities(general, 0).maxByOrNull { it.priority }?.activityInfo
        return pick?.let { pm.getLaunchIntentForPackage(it.packageName) ?: Intent(general).setClassName(it.packageName, it.name) }
            ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
    }

    /** The app's own first page, not the photo, folder or chat it was left on. */
    private fun Intent.fresh() = addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** The first intent some app answers. */
    private fun start(done: String, vararg intents: Intent, failed: String? = null): DeviceResult {
        for (intent in intents) {
            try {
                context.startActivity(settled(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return DeviceResult.Done(done)
            } catch (e: ActivityNotFoundException) {
                SafeLog.event(TAG, "no app for intent, next", SafeLog.Level.WARN)
            } catch (e: SecurityException) {
                SafeLog.event(TAG, "intent not allowed, next", SafeLog.Level.WARN)
            }
        }
        return DeviceResult.Failed(failed)
    }

    /**
     * Two apps may answer (Samsung: "Dosyalar" and "Dosyalarım") and the phone would ask "hangisiyle";
     * with no default chosen the phone maker's own app is taken, so the user never meets that window.
     */
    private fun settled(intent: Intent): Intent {
        if (intent.component != null || intent.`package` != null || intent.selector != null) return intent
        val pm = context.packageManager
        val best = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return intent
        if (!best.name.contains("Resolver") && best.packageName != "android") return intent
        val all = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo }
        val own = all.filter { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
        val pick = own.firstOrNull { !it.packageName.startsWith("com.google.") && !it.packageName.startsWith("com.android.") } ?: own.firstOrNull() ?: all.firstOrNull() ?: return intent
        return intent.setClassName(pick.packageName, pick.name)
    }

    private companion object {
        const val LOUD = "Telefon artık sesli çalacak."
        const val TAG = "DailyAction"
        const val NO_TORCH = "Bu telefonda fener bulamadım."
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 24 * HOUR_MS
        const val SCREENSHOT_DELAY_MS = 600L
    }
}
