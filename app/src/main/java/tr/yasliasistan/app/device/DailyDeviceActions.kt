package tr.yasliasistan.app.device

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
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

/** Time and battery of this phone; the battery is read from the sticky system broadcast (no permission). */
class AndroidPhoneFacts(context: Context) : PhoneFacts {
    private val context = context.applicationContext

    private val sound = SoundControl(this.context)

    override fun now(): LocalDateTime = LocalDateTime.now()

    override fun district(): String? = DutyMemory.district(context)

    override fun notes(): List<String> = OwnWords.with(context).read(tr.yasliasistan.core.context.NoteBook.NOTES)

    override fun home(): String? = OwnWords.with(context).home()

    override fun duty(): List<String> = DutyMemory.lately()

    override fun sound(): PhoneFacts.Sound? = sound.state()

    override fun reading(): Boolean = Reading.pages.open()

    override fun front(): String? = tr.yasliasistan.app.accessibility.ScreenActions.front?.invoke()

    override fun storage(): PhoneFacts.Storage? = runCatching {
        val s = android.os.StatFs(android.os.Environment.getDataDirectory().path)
        PhoneFacts.Storage(s.availableBytes, s.totalBytes)
    }.getOrNull()

    /** Read from the phone's own settings table; a value this phone hides stays unknown. */
    override fun isOn(toggle: tr.yasliasistan.core.decision.PhoneToggle): Boolean? = runCatching {
        val r = context.contentResolver
        fun global(name: String) = Settings.Global.getInt(r, name)
        when (toggle) {
            tr.yasliasistan.core.decision.PhoneToggle.WIFI -> global(Settings.Global.WIFI_ON) != 0
            tr.yasliasistan.core.decision.PhoneToggle.BLUETOOTH -> global(Settings.Global.BLUETOOTH_ON) != 0
            tr.yasliasistan.core.decision.PhoneToggle.AIRPLANE -> global(Settings.Global.AIRPLANE_MODE_ON) != 0
            tr.yasliasistan.core.decision.PhoneToggle.MOBILE_DATA -> global("mobile_data") != 0
            tr.yasliasistan.core.decision.PhoneToggle.LOCATION -> context.getSystemService(android.location.LocationManager::class.java)!!.isLocationEnabled
            tr.yasliasistan.core.decision.PhoneToggle.ROTATION -> Settings.System.getInt(r, Settings.System.ACCELEROMETER_ROTATION) != 0
            tr.yasliasistan.core.decision.PhoneToggle.DO_NOT_DISTURB -> context.getSystemService(android.app.NotificationManager::class.java)!!.currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            tr.yasliasistan.core.decision.PhoneToggle.DARK_MODE -> context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }.getOrNull()

    override fun nextAlarm(): LocalDateTime? =
        context.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.let { java.time.Instant.ofEpochMilli(it.triggerTime).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime() }

    override fun timerLeft(): Int? = RunningTimer.left()

    override fun runningMinutes(): Long = android.os.SystemClock.elapsedRealtime() / 60_000

    /** The name on the box when the phone tells it ("Galaxy A15"), else the maker's code. */
    override fun model(): String? {
        val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.titlecase() }
        val name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { n -> Regex("(?i)galaxy|redmi|xiaomi|poco|pixel|moto|oppo|realme|vivo|huawei|honor|nokia|tecno|infinix|casper|reeder|general mobile").containsMatchIn(n) && "'" !in n && "’" !in n }
        return listOfNotNull(maker, name ?: Build.MODEL).joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    override fun system(): String = "Android ${Build.VERSION.RELEASE}"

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
    private val sound = SoundControl(context)

    fun run(action: DailyAction): DeviceResult = when (action) {
        is DailyAction.SetAlarm -> alarm(action)
        DailyAction.ShowAlarms -> start("Alarmlarınız ekranda.", Intent(AlarmClock.ACTION_SHOW_ALARMS))
        is DailyAction.StartTimer -> start(
            DailyTexts.timerDone(action).also { RunningTimer.started(action) },
            Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, action.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .apply { action.label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it.replaceFirstChar { c -> c.titlecase(java.util.Locale.forLanguageTag("tr")) }) } },
            failed = "Saat uygulamasında zamanlayıcıyı başlatamadım.",
        )
        is DailyAction.Torch -> torch(action.on)
        is DailyAction.Silence -> sound.silence(action) ?: DeviceResult.Failed(null)
        is DailyAction.SetVolumeLevel -> sound.level(action)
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
        is DailyAction.PressMedia -> sound.press(action.key, action.seconds)
        DailyAction.ShowDownloads -> start(
            "İndirilenler klasörü ekranda.",
            Intent("android.intent.action.VIEW_DOWNLOADS").fresh(),
            failed = "Dosya uygulamasını açamadım.",
        )
        is DailyAction.OpenPage -> PageTask(context).run(action)
        is DailyAction.OpenSite -> Reading.opened().let { start("${action.name} ekranda.", Intent(Intent.ACTION_VIEW, Uri.parse(action.url)), failed = "Bunu açacak bir uygulama bulamadım.") }
        is DailyAction.GoHome -> {
            if (action.remember) OwnWords.with(context).rememberHome(action.address)
            search(DailyAction.Search(SearchPlace.ROUTE, action.address))
        }
        is DailyAction.SetHome -> {
            OwnWords.with(context).rememberHome(action.address)
            DeviceResult.Done(if (action.address == null) "Ev adresinizi sildim." else "Ev adresinizi yazdım. \"Eve nasıl giderim\" deyince yolu gösteririm.")
        }
        is DailyAction.Note -> DeviceResult.Done(tr.yasliasistan.core.context.NoteBook(OwnWords.with(context)).run(action))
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
        is DailyAction.SetSwitch, is DailyAction.CallNumber, is DailyAction.Teach, is DailyAction.CancelAlarm, is DailyAction.Ringing, DailyAction.CancelTimer,
        is DailyAction.ExtendTimer, is DailyAction.MoveAlarm, is DailyAction.ScrollPage, is DailyAction.WriteComment,
        is DailyAction.OpenThing, is DailyAction.ReadScreen, is DailyAction.LookUp, is DailyAction.WithPerson,
        is DailyAction.Press, is DailyAction.OpenNth, is DailyAction.SetPlayer, is DailyAction.StoreJob, is DailyAction.RemoveApp, is DailyAction.FindPharmacy, is DailyAction.Restore -> DeviceResult.Failed(null)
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
        val cameras = context.getSystemService(CameraManager::class.java) ?: return DeviceResult.Failed(NO_TORCH, final = true)
        return try {
            val id = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                ?: return DeviceResult.Failed(NO_TORCH, final = true)
            cameras.setTorchMode(id, on)
            DeviceResult.Done(if (on) "Fener yanıyor." else "Fener söndü.")
        } catch (e: CameraAccessException) {
            DeviceResult.Failed("Feneri şu an kullanamıyorum. Kamera açıksa kapatıp yeniden deneyin.", final = true)
        } catch (e: IllegalArgumentException) {
            DeviceResult.Failed(NO_TORCH, final = true)
        }
    }

    private fun move(m: PhoneMove): DeviceResult {
        val global = ScreenActions.global ?: return DeviceResult.Failed("Önce asistanın erişilebilirlik iznini açmanız gerekiyor.")
        val (code, done) = when (m) {
            PhoneMove.HOME -> AccessibilityService.GLOBAL_ACTION_HOME to "Ana ekrandasınız."
            PhoneMove.BACK -> AccessibilityService.GLOBAL_ACTION_BACK to "Geri döndüm."
            PhoneMove.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS to "Hızlı ayarlar ekranda."
            PhoneMove.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS to "Bildirimleriniz ekranda."
            PhoneMove.SCREENSHOT -> {
                // The assistant's own panel should not cover the picture.
                main.postDelayed({ ScreenActions.global?.invoke(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }, SCREENSHOT_DELAY_MS)
                return DeviceResult.Done("Ekranın resmini çektim. Fotoğraflarınızda bulabilirsiniz.")
            }
            PhoneMove.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS to "Son uygulamalarınız ekranda."
            PhoneMove.LOCK -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN to "Kilitledim." else return DeviceResult.Failed("Bu telefonda kilitleyemiyorum, yandaki düğmeye bir kez basın.", final = true)
            PhoneMove.POWER_MENU -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG to "Kapatmak ya da yeniden başlatmak için ekrandakine dokunun."
            // The key of a headset: takes a ringing call, ends a running one. No permission is needed for it.
            PhoneMove.ANSWER, PhoneMove.HANG_UP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AccessibilityService.GLOBAL_ACTION_KEYCODE_HEADSETHOOK to "" else return DeviceResult.Failed("Bu telefonda aramaya ben dokunamıyorum.", final = true)
            PhoneMove.CLOSE_APPS, PhoneMove.PREVIOUS_APP, PhoneMove.CLEAR_NOTIFICATIONS -> return DeviceResult.Failed(null) // several steps: PressTask
        }
        return if (global(code)) DeviceResult.Done(done) else DeviceResult.Failed(null)
    }

    private fun search(s: DailyAction.Search): DeviceResult {
        val q = Uri.encode(s.query)
        fun view(url: String, pkg: String? = null) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
        val noBrowser = "Bunu açacak bir uygulama bulamadım."
        return when (s.place) {
            SearchPlace.WEB -> start("Sonuçlar ekranda.", view("https://www.google.com/search?q=$q"), failed = noBrowser)
            SearchPlace.IMAGES -> start("Resimler ekranda.", view("https://www.google.com/search?udm=2&q=$q"), failed = noBrowser)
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
        const val TAG = "DailyAction"
        const val NO_TORCH = "Bu telefonda fener bulamadım."
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 24 * HOUR_MS
        const val SCREENSHOT_DELAY_MS = 600L
    }
}
