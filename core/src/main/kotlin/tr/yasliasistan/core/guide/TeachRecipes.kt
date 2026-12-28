package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SearchPlace
import tr.yasliasistan.core.decision.TeachTopic
import tr.yasliasistan.core.decision.VolumeChange
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/** Everyday apps a lesson needs; `:app` finds them by intent, never by a fixed package. */
enum class HelperApp { CLOCK, CAMERA, GALLERY, PHONE, CONTACTS, MESSAGES, BROWSER, YOUTUBE, MAPS, WHATSAPP, FILES }

fun interface HelperApps {
    /** The phone's app for [app] as the launcher shows it, or null when there is none. */
    fun find(app: HelperApp): InstalledApp?
}

/** How a job is taught (final plan, B3). */
sealed interface Lesson {
    /** Shown step by step; the user does every step. [already] = said when the wanted state was there before. */
    class Steps(val steps: List<TaskStep>, val finalLine: String?, val already: String? = null) : Lesson

    /** One sentence is enough (a side button, a swipe). */
    data class Tell(val text: String) : Lesson

    /** No ready lesson. */
    data object Unknown : Lesson
}

/** A step about a state: [ScreenAction.Done] as soon as the wanted state is seen, wherever the guide was. */
interface StateStep : StepPlanner

/** A tile of the notification panel's quick settings ("El feneri", "Dikey, Oto. döndür"). */
class QuickTile(names: List<String>, private val on: Boolean) : StateStep {
    private val names = names.map { TurkishText.normalize(it) }

    fun find(screen: ScreenSnapshot): ScreenElement? = screen.elements.firstOrNull { e ->
        e.packageName == GuideRecipes.SYSTEM_UI_PACKAGE && e.clickable && e.role != ElementRole.SLIDER &&
            e.label.orEmpty().split(',').any { TurkishText.normalize(it) in names }
    }

    override fun plan(screen: ScreenSnapshot): ScreenAction? = find(screen)?.let {
        if (it.checkable && it.checked == on) ScreenAction.Done else ScreenAction.Tap(ElementRef.of(it))
    }
}

/** The switch of a lesson: on its own page (its name is the page title) the main bar counts too. */
private class TaughtSwitch(toggle: PhoneToggle, private val on: Boolean) : StateStep {
    private val finder = SwitchFinder(toggle)
    private val title = LabelTap(SwitchFinder.NAMES.getValue(toggle))

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        // "Rahatsız etmeyin" asks for how long first: its own "Aç" button is the next thing to touch.
        SwitchRecipes.confirmButton(screen, on)?.let { return ScreenAction.Tap(ElementRef.of(it)) }
        val top = (screen.elements.maxOfOrNull { it.bounds.bottom } ?: 0) / 4
        val own = screen.elements.any { !it.clickable && it.bounds.top < top && title.matches(it) } &&
            screen.elements.none(title::tappable)
        return SwitchTo(finder, on, own).plan(screen)
    }
}

/**
 * Ready lessons for the everyday jobs. Menu names of the Galaxy A15 (read on the phone) come first,
 * then other makers' names; a step whose name is not on the screen is searched by scrolling, and a
 * step already passed is skipped by [GuideExecutor], so one list serves several menu layouts.
 */
class TeachRecipes(private val apps: HelperApps) {

    fun lesson(task: DailyAction.Teach): Lesson = when {
        task.topic != null -> topic(task.topic)
        task.task != null -> job(task.task)
        else -> Lesson.Unknown
    }

    private fun job(a: Action): Lesson = when (a) {
        is DailyAction.SetAlarm -> clock(
            tap("Alarm", "Alarmlar", "Alarms"),
            tap("Alarm ekle", "Ekle", "Yeni alarm", "Alarm oluştur", "Add alarm", "Add"),
            TaskStep(TimeField(TimeField.Part.HALF, a.hour, a.minute), explore = null),
            TaskStep(TimeField(TimeField.Part.HOUR, a.hour, a.minute), explore = null),
            TaskStep(TimeField(TimeField.Part.MINUTE, a.hour, a.minute), explore = null),
            save("Önce saati ${DailyTexts.time(a.hour, a.minute)} yapın."),
            finalLine = "Alarmınız kuruldu.",
        )
        DailyAction.ShowAlarms -> clock(tap("Alarm", "Alarmlar", "Alarms"), finalLine = "Alarmlarınız bu ekranda.", last = true)
        is DailyAction.CancelAlarm -> clock(tap("Alarm", "Alarmlar", "Alarms"), finalLine = "Kapatmak istediğiniz alarmın sağındaki düğmeye dokunun.", last = true)
        is DailyAction.Ringing -> Lesson.Unknown
        DailyAction.CancelTimer -> clock(tap("Zamanlayıcı", "Süre ölçer", "Timer"), finalLine = "İptal et düğmesine dokunun.", last = true)
        is DailyAction.StartTimer -> clock(
            tap("Zamanlayıcı", "Süre ölçer", "Timer"),
            tap("Başlat", "Başla", "Start", hint = "Önce süreyi ${DailyTexts.length(a.seconds)} yapın."),
            finalLine = "Süre işliyor.",
        )
        is DailyAction.ExtendTimer -> clock(tap("Zamanlayıcı", "Süre ölçer", "Timer"), finalLine = "İptal et düğmesine dokunup süreyi yeniden kurun.", last = true)
        is DailyAction.MoveAlarm -> clock(tap("Alarm", "Alarmlar", "Alarms"), finalLine = "Değiştirmek istediğiniz alarma dokunun, saatini çevirip Kaydet'e dokunun.", last = true)
        is DailyAction.WriteComment -> Lesson.Tell("Videonun altındaki Yorumlar yazısına dokunun. En alttaki kutuya dokunup yorumunuzu yazın, sonra yazının sağındaki düğmeye basın.")
        is DailyAction.ScrollPage -> Lesson.Tell(if (a.down) "Parmağınızı ekranın ortasına koyup yukarı doğru çekin. Sayfa aşağı iner." else "Parmağınızı ekranın ortasına koyup aşağı doğru çekin. Sayfa yukarı çıkar.")
        is DailyAction.Torch -> tile(listOf("El feneri", "Fener", "Flaş", "Flash ışığı", "Flashlight", "Torch"), a.on, "Fener", a.on)
        is DailyAction.SetSwitch -> switch(a)
        is DailyAction.Silence -> settings(
            tap("Sesler ve titreşim", "Ses ve titreşim", "Ses", "Ses ve bildirim", "Sounds and vibration", "Sound & vibration", "Sound"),
            if (a.vibrate) tap("Titreşim", "Titreşim modu", "Vibrate") else if (a.on) tap("Sessiz", "Sessiz mod", "Mute", "Silent") else tap("Ses", "Sesli", "Zil sesi", "Sound", "Ring"),
            finalLine = null,
        )
        is DailyAction.SetVolumeLevel -> Lesson.Tell(VOLUME)
        is Action.AdjustVolume -> Lesson.Tell(if (a.change == VolumeChange.DOWN) VOLUME_DOWN else VOLUME)
        is DailyAction.Move -> Lesson.Tell(
            when (a.move) {
                PhoneMove.HOME -> "Ekranın en altındaki ortadaki düğmeye dokunun. Düğme yoksa parmağınızı ekranın en altından yukarı kaydırın."
                PhoneMove.BACK -> "Ekranın en altındaki ok düğmesine dokunun. Düğme yoksa parmağınızı ekranın kenarından içeri doğru kaydırın."
                PhoneMove.NOTIFICATIONS -> "Parmağınızı ekranın sol üst köşesinden aşağı çekin. Bildirimleriniz orada görünür."
                PhoneMove.SCREENSHOT -> "Yandaki açma düğmesi ile ses kısma düğmesine aynı anda basıp hemen bırakın."
                PhoneMove.RECENTS, PhoneMove.PREVIOUS_APP -> "Ekranın en altındaki üç çizgili düğmeye dokunun. Açık uygulamalarınız yan yana görünür, istediğinize dokunun."
                PhoneMove.CLOSE_APPS -> "Ekranın en altındaki üç çizgili düğmeye dokunun, sonra Tümünü kapat yazısına basın."
                PhoneMove.LOCK -> "Yandaki açma düğmesine bir kez basın."
                PhoneMove.POWER_MENU -> "Yandaki açma düğmesi ile ses kısma düğmesine birlikte basılı tutun. Çıkan ekrandan Gücü kapat ya da Yeniden başlat'ı seçin."
                PhoneMove.ANSWER -> "Yeşil telefon düğmesini kaydırın."
                PhoneMove.HANG_UP -> "Kırmızı telefon düğmesine dokunun."
                PhoneMove.QUICK_SETTINGS -> "İki parmağınızı ekranın üstünden aşağı çekin."
                PhoneMove.CLEAR_NOTIFICATIONS -> "Parmağınızı ekranın üstünden aşağı çekin, sonra Temizle yazısına dokunun."
            },
        )
        is DailyAction.OpenCamera -> open(HelperApp.CAMERA, if (a.video) "Video için kırmızı düğmeye dokunun." else "Çekmek için büyük yuvarlak düğmeye dokunun.")
        is DailyAction.ShowPhotos -> open(HelperApp.GALLERY, "Büyütmek istediğiniz fotoğrafa dokunun.")
        is DailyAction.Search -> topic(
            when (a.place) {
                SearchPlace.WEB, SearchPlace.IMAGES -> TeachTopic.WEB_SEARCH
                SearchPlace.YOUTUBE -> TeachTopic.YOUTUBE_SEARCH
                SearchPlace.MAP, SearchPlace.ROUTE -> TeachTopic.MAP_SEARCH
            },
        )
        is DailyAction.Play -> topic(TeachTopic.YOUTUBE_SEARCH)
        is DailyAction.StoreJob -> Lesson.Tell("Play Store'u açın, üstteki arama kutusuna uygulamanın adını yazın. Çıkan uygulamanın yanındaki Yükle düğmesine dokunun.")
        is DailyAction.RemoveApp -> Lesson.Tell("Uygulamanın simgesine parmağınızı basılı tutun, çıkan listede Kaldır yazısına dokunun.")
        is DailyAction.OpenPage, is DailyAction.OpenThing, is DailyAction.GoHome, is DailyAction.SetHome, is DailyAction.WithPerson -> Lesson.Unknown
        is DailyAction.OpenSite, is DailyAction.LookUp -> topic(TeachTopic.WEB_SEARCH)
        is DailyAction.ReadScreen -> Lesson.Tell("Bana “ekranı oku” demeniz yeterli.")
        is DailyAction.Note -> Lesson.Tell("Bana “not al” deyip aklınızdakini söyleyin. “Notlarımı oku” derseniz okurum.")
        is DailyAction.Press -> Lesson.Tell("Ekrandaki düğmeler arasında buna ait olanı arayın. İsterseniz bana söyleyin, ben basayım.")
        is DailyAction.FindPharmacy -> topic(TeachTopic.WEB_SEARCH)
        is DailyAction.Restore -> Lesson.Tell("Ekranın üstünden parmağınızı aşağı çekin. Parlaklık çubuğu orada durur; sesi yandaki düğmelerle, yazıları Ayarlar'da Ekran bölümünden değiştirirsiniz.")
        is DailyAction.OpenNth -> Lesson.Tell("İstediğiniz videonun resmine bir kez dokunun.")
        is DailyAction.SetPlayer -> Lesson.Tell("Videoya bir kez dokunun. Sağ üstteki üç noktaya basın. Hız ve kalite oradadır.")
        is DailyAction.PressMedia -> Lesson.Tell("Ekranın üstünden parmağınızı aşağı çekin. Çalanın yanındaki durdurma ve ileri düğmeleri orada durur.")
        DailyAction.ShowDownloads -> open(HelperApp.FILES, "İndirdiğiniz dosyalar bu ekranda.", tap("İndirilenler", "İndirmeler", "Downloads", "Download"))
        DailyAction.ShowCalls -> open(
            HelperApp.PHONE, "Kaçırdığınız aramalar bu listede kırmızı görünür.",
            tap("Son aramalar", "Aramalar", "Geçmiş", "Son", "Yakındakiler", "Recents", "Call history"),
        )
        is DailyAction.AddContact -> open(
            HelperApp.CONTACTS, "Kişi kaydedildi.",
            tap("Kişi ekle", "Yeni kişi", "Yeni kişi oluştur", "Kişi oluştur", "Ekle", "Create contact", "Add"),
            save("Önce adı ve numarayı yazın."),
        )
        is DailyAction.AddEvent -> Lesson.Unknown
        is DailyAction.CallNumber -> topic(TeachTopic.CALL)
        is Action.CallContact -> if (a.app == null) topic(TeachTopic.CALL) else topic(TeachTopic.WHATSAPP_CALL)
        is Action.MessageContact -> topic(TeachTopic.MESSAGE)
        DailyAction.Emergency -> Lesson.Tell(
            "Telefon uygulamasını açın, tuşlardan 1, 1, 2 yazın ve yeşil düğmeye basın. Bana \"imdat\" derseniz o sayfayı ben açarım.",
        )
        is Action.OpenApp -> Lesson.Steps(listOf(opener(a.app), done()), null, already = "${a.app.label} zaten açık.")
        is Action.OpenSystemScreen -> Lesson.Steps(GuideRecipes.settings(a.screen), null)
        is DailyAction.Teach, is Action.SendPhoto, is Action.RunPlan, is Action.OpenFix, Action.RequestContactsPermission -> Lesson.Unknown
    }

    private fun topic(t: TeachTopic): Lesson = when (t) {
        TeachTopic.CALL -> open(
            HelperApp.PHONE, "Aramak istediğiniz kişiye dokunun, sonra yeşil telefon düğmesine basın.",
            tap("Kişiler", "Rehber", "Contacts"),
        )
        TeachTopic.MESSAGE -> open(
            HelperApp.MESSAGES, "Kişiyi seçin, mesajınızı yazın ve ok şeklindeki gönder düğmesine dokunun.",
            tap("Yeni mesaj", "Yeni mesaj oluştur", "Mesaj oluştur", "Sohbet başlat", "Yeni sohbet başlat", "Compose", "Start chat"),
        )
        TeachTopic.WHATSAPP -> open(
            HelperApp.WHATSAPP, "Kişiyi seçin, mesajınızı yazın ve yeşil gönder düğmesine dokunun.",
            tap("Yeni sohbet", "Yeni sohbet başlat", "New chat"),
        )
        TeachTopic.WHATSAPP_CALL -> open(
            HelperApp.WHATSAPP, "Kişinin sohbetine girin. Yukarıdaki kamera görüntülü, telefon sesli arar.",
            tap("Yeni sohbet", "Yeni sohbet başlat", "New chat"),
        )
        TeachTopic.WEB_SEARCH -> open(HelperApp.BROWSER, "Üstteki kutuya dokunun, aradığınızı yazın ve klavyedeki Git düğmesine basın.")
        TeachTopic.YOUTUBE_SEARCH -> open(
            HelperApp.YOUTUBE, "Aradığınızı yazın ve klavyedeki büyütece basın.",
            tap("Ara", "Arama", "YouTube'da ara", "Search"),
        )
        TeachTopic.MAP_SEARCH -> open(
            HelperApp.MAPS, "Gitmek istediğiniz yeri yazın, sonra Yol tarifi düğmesine dokunun.",
            tap("Burada ara", "Ara", "Haritalar'da ara", "Search here", "Search"),
        )
    }

    // --- Settings ----------------------------------------------------------------------------------

    private fun switch(s: DailyAction.SetSwitch): Lesson {
        val already = DailyTexts.switched(s, already = true)
        val to = TaskStep(TaughtSwitch(s.toggle, s.on), inPackage = GuideRecipes.SETTINGS_PACKAGE, explore = ScrollDirection.DOWN, name = SwitchFinder(s.toggle).shownName)
        val way = when (s.toggle) {
            PhoneToggle.ROTATION -> return tile(listOf("Otomatik döndür", "Oto. döndür", "Otomatik döndürme", "Dikey", "Yatay", "Auto rotate", "Auto-rotate", "Portrait"), s.on, null, s.on, already)
            PhoneToggle.WIFI -> listOf(CONNECTIONS, tap("Wi-Fi", "WLAN", "İnternet", "Internet"))
            PhoneToggle.BLUETOOTH -> listOf(
                tap("Bağlantılar", "Bağlı cihazlar", "Bluetooth ve cihaz bağlantısı", "Connections", "Connected devices"),
                tap("Bluetooth", "Bağlantı tercihleri", "Connection preferences"),
            )
            PhoneToggle.AIRPLANE -> listOf(CONNECTIONS)
            PhoneToggle.MOBILE_DATA -> listOf(CONNECTIONS, tap("Veri kullanımı", "SIM kartlar ve mobil ağlar", "SIM'ler", "Mobil ağ", "Data usage", "SIMs"))
            PhoneToggle.LOCATION -> listOf(tap("Konum", "Konum bilgisi", "Location"))
            PhoneToggle.DARK_MODE -> listOf(tap("Ekran", "Ekran ve parlaklık", "Ekran ve dokunma", "Display", "Display & touch"))
            PhoneToggle.DO_NOT_DISTURB -> listOf(
                tap("Bildirimler", "Modlar", "Ses ve titreşim", "Notifications", "Modes"),
                tap("Rahatsız etmeyin", "Rahatsız Etme", "Do not disturb", "Do Not Disturb"),
            )
        }
        return Lesson.Steps(listOf(settingsApp()) + way + to + done(), null, already)
    }

    private fun settings(vararg steps: TaskStep, finalLine: String?) =
        Lesson.Steps(listOf(settingsApp()) + steps + done(), finalLine)

    /** A free goal in Settings along [labels] a route answer named (each is checked on the live screen). */
    fun route(labels: List<String>): Lesson {
        val clean = SettingsRoutes.clean(labels)
        if (clean.isEmpty()) return Lesson.Unknown
        return Lesson.Steps(listOf(settingsApp()) + clean.map { tap(it) } + done(), "Aradığınız ayar bu ekranda.")
    }

    // --- Building blocks ---------------------------------------------------------------------------

    private fun clock(vararg steps: TaskStep, finalLine: String, last: Boolean = false): Lesson =
        open(HelperApp.CLOCK, finalLine, *steps).let { if (last && it is Lesson.Steps) Lesson.Steps(it.steps, finalLine, finalLine) else it }

    private fun open(app: HelperApp, finalLine: String, vararg steps: TaskStep): Lesson {
        val found = apps.find(app) ?: return Lesson.Unknown
        val inApp = steps.map { s ->
            TaskStep(s.planner, inPackage = found.packageName, explore = null, name = s.name, hint = s.hint)
        }
        return Lesson.Steps(listOf(opener(found)) + inApp + done(), finalLine, already = finalLine.takeIf { steps.isEmpty() })
    }

    private fun tile(names: List<String>, on: Boolean, what: String?, wanted: Boolean, already: String? = null) = Lesson.Steps(
        listOf(TaskStep(QuickTile(names, on), explore = null, name = names.first()), done()),
        null,
        already ?: "$what zaten ${if (wanted) "açık" else "kapalı"}.",
    )

    private fun opener(app: InstalledApp) = TaskStep(StepPlanner.fixed(ScreenAction.OpenApp(app)), explore = null, name = app.label)
    private fun settingsApp() = opener(InstalledApp("Ayarlar", GuideRecipes.SETTINGS_PACKAGE, ""))
    private fun done() = TaskStep(StepPlanner.fixed(ScreenAction.Done), explore = null)

    private companion object {
        fun tap(vararg names: String, hint: String? = null) = TaskStep(
            LabelTap(names.toList()), inPackage = GuideRecipes.SETTINGS_PACKAGE, explore = ScrollDirection.DOWN, name = names.first(), hint = hint,
        )

        fun save(hint: String) = tap("Kaydet", "Tamam", "Bitti", "Save", "Done", "OK", hint = hint)

        val CONNECTIONS = tap("Bağlantılar", "Ağ ve internet", "Bağlantı ve paylaşım", "Kablosuz ve ağlar", "Connections", "Network & internet")

        const val VOLUME = "Telefonun yanındaki uzun düğmenin üst ucuna basın; ses yükselir. Alt ucuna basarsanız kısılır."
        const val VOLUME_DOWN = "Telefonun yanındaki uzun düğmenin alt ucuna basın; ses kısılır. Üst ucuna basarsanız yükselir."
    }
}
