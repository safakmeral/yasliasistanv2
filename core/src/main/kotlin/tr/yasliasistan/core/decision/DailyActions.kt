package tr.yasliasistan.core.decision

/** Phone switches the assistant can bring to a wanted state (B2). */
enum class PhoneToggle { WIFI, BLUETOOTH, DARK_MODE, AIRPLANE, LOCATION, MOBILE_DATA, ROTATION, DO_NOT_DISTURB }

/** The phone's separate sounds. ASSISTANT is our own voice. */
enum class SoundTarget { MEDIA, RING, NOTIFICATION, ALARM, CALL, ASSISTANT }

/** Accessibility global actions a user can ask for. */
enum class PhoneMove { HOME, BACK, NOTIFICATIONS, SCREENSHOT, RECENTS, CLOSE_APPS, PREVIOUS_APP, LOCK, POWER_MENU, ANSWER, HANG_UP, CLEAR_NOTIFICATIONS, QUICK_SETTINGS }

/** Pages every Android phone opens by itself when asked; nothing on them is changed by the assistant. */
enum class PhonePage {
    RINGTONE, STORAGE, BATTERY_USE, BATTERY_SAVER, UPDATE, LANGUAGE, KEYBOARD, FINGERPRINT, LOCK, PRIVACY, APPS, NFC, HOTSPOT, WIFI_LIST, BLUETOOTH_LIST,
    DATA_USAGE, NIGHT_LIGHT, SCREEN_SAVER, DISPLAY, DATE_TIME, ACCESSIBILITY, ACCOUNTS, DEFAULT_APPS, CAST, PRINT, ABOUT, NOTIFICATIONS, EMERGENCY_INFO,
    LOCATION, SIM, APP_NOTIFICATIONS, APP_INFO, FONT,
}

/** Folders of the gallery, by the names galleries give them; [spoken] is how the assistant says it. */
enum class PhotoAlbum(val spoken: String, val way: List<String>, val names: List<String>) {
    SCREENSHOTS("Ekran görüntüleriniz", ALBUMS, listOf("Ekran görüntüleri", "Ekran resimleri", "Screenshots", "Screenshot")),
    CAMERA("Çektiğiniz fotoğraflar", ALBUMS, listOf("Kamera", "Camera")),
    DOWNLOADS("İndirdiğiniz resimler", ALBUMS, listOf("İndirilenler", "İndirilen", "Download", "Downloads")),
    WHATSAPP("WhatsApp resimleriniz", ALBUMS, listOf("WhatsApp Images", "WhatsApp Resimleri", "WhatsApp")),
    TRASH("Silinen fotoğraflarınız", listOf("Menü", "Menu", "Koleksiyonlar", "Collections", "Kitaplık", "Library", "Albümler", "Albums"), listOf("Çöp kutusu", "Çöp", "Geri dönüşüm kutusu", "Son silinenler", "Trash", "Recycle bin", "Recently deleted")),
}

private val ALBUMS get() = listOf("Albümler", "Albums", "Koleksiyonlar", "Collections", "Kitaplık", "Library")

/** Things every phone has under some name: an app of that kind or a page of the map. */
enum class PhoneThing { RECORDER, STOPWATCH, WORLD_CLOCK, CONTACTS, MESSAGES, MAIL, FILES, CALENDAR, STORE_UPDATES, TRAFFIC, MY_PLACE, QR, SCREEN_RECORD }

/** What is done with a saved person besides calling and writing. */
enum class PersonDeed { OPEN_CHAT, VOICE_MESSAGE, SAY_NUMBER, SHOW_CARD, SEND_LOCATION, SEND_LIVE_LOCATION, SEND_CONTACT }

/** A button of what is open in front, by what it does; its name differs between apps. */
enum class ScreenDeed { LIKE, SUBSCRIBE, SHARE, FULL_SCREEN, SKIP_AD, CAPTIONS, WATCH_LATER, FAVOURITE, DELETE, REFRESH, NEW_TAB, SHUTTER, SPEAKER, FLIP_CAMERA, COMMENTS, DISLIKE, CLOSE_POPUP, REFUSE_COOKIES;

    /** Of the page in front and nowhere else; the others ("yeni sekme aç", "çek") may well open their app first. */
    val ofThePage: Boolean get() = this != NEW_TAB && this != SHUTTER && this != FLIP_CAMERA && this != SPEAKER
}

/** What is counted on the page in front. */
enum class NthKind { VIDEO, /** Of a channel: its newest one. */ NEWEST_VIDEO, PICTURE, /** A search result or a story, never an advertisement. */ RESULT }

/** The keys of whatever plays now (the phone's own media keys). */
enum class MediaKey { PAUSE, PLAY, NEXT, PREVIOUS, FORWARD, BACK, RESTART }

/** Lessons that need no person, number or query. */
enum class TeachTopic { CALL, MESSAGE, WHATSAPP, WHATSAPP_CALL, WEB_SEARCH, YOUTUBE_SEARCH, MAP_SEARCH }

/** Where a search or a way description is opened. */
enum class SearchPlace { WEB, IMAGES, MAP, ROUTE, YOUTUBE }

/** What is wanted from the app store. */
enum class StoreDeed { INSTALL, UPDATE }

/** What can be put back to how it was before the assistant changed it. */
enum class Restorable { BRIGHTNESS, TEXT_SIZE, SOUND }

/**
 * Everyday jobs done on the phone without the internet (final plan, B2). They are [Action]s like the
 * others: the risk classifier rates them, the coordinator reads the Medium ones back first.
 * toString never prints numbers, names, labels or queries.
 */
sealed interface DailyAction : Action {

    /** [weekday]: 1 = Monday .. 7 = Sunday; non-empty = repeats every week on these days. */
    data class SetAlarm(val hour: Int, val minute: Int, val label: String? = null, val weekdays: Set<Int> = emptySet()) : DailyAction {
        init {
            require(hour in 0..23 && minute in 0..59 && weekdays.all { it in 1..7 }) { "invalid alarm" }
        }

        override val spokenName get() = "alarm"
        override fun toString() = "SetAlarm($hour:$minute, repeat=${weekdays.size})"
    }

    data object ShowAlarms : DailyAction {
        override val spokenName get() = "alarmlar"
    }

    /**
     * Turns an alarm off (it stays in the clock app's list, switched off). [hour] null = the one ringing now, or
     * the list when none rings; [all] = every alarm.
     */
    data class CancelAlarm(val hour: Int? = null, val minute: Int = 0, val all: Boolean = false) : DailyAction {
        init {
            require(hour == null || (hour in 0..23 && minute in 0..59 && !all)) { "invalid alarm" }
        }

        override val spokenName get() = "alarm"
    }

    /** The alarm or timer that rings now: stopped (null) or put off by [snooze] minutes (0 = as the clock does it). */
    data class Ringing(val snooze: Int?) : DailyAction {
        override val spokenName get() = "çalan alarm"
    }

    data object CancelTimer : DailyAction {
        override val spokenName get() = "zamanlayıcı"
    }

    /** Counts to the second. [label] = what it is for ("ilacımı"). */
    data class StartTimer(val seconds: Int, val label: String? = null) : DailyAction {
        init {
            require(seconds in 1..MAX_SECONDS) { "invalid timer" }
        }

        override val spokenName get() = "zamanlayıcı"

        companion object {
            /** AlarmClock.EXTRA_LENGTH allows 24 hours. */
            const val MAX_SECONDS = 24 * 3600
        }

        override fun toString() = "StartTimer($seconds, label=${label != null})"
    }

    /** The running timer gets [by] seconds more (or fewer); how much is left is known only when it is done. */
    data class ExtendTimer(val by: Int) : DailyAction {
        init {
            require(by != 0 && by in -StartTimer.MAX_SECONDS..StartTimer.MAX_SECONDS) { "invalid change" }
        }

        override val spokenName get() = "zamanlayıcı"
    }

    /** The alarm set as [from] rings at [to] instead; the old one is switched off. */
    data class MoveAlarm(val from: SetAlarm, val to: SetAlarm) : DailyAction {
        override val spokenName get() = "alarm"
    }

    /** The page in front moves on: [down] shows what is further down. */
    data class ScrollPage(val down: Boolean, val toEnd: Boolean = false) : DailyAction {
        override val spokenName get() = "sayfa"
    }

    /** A comment under what is open in front. It is public, so it is always read back first. */
    data class WriteComment(val text: String) : DailyAction {
        init {
            require(text.isNotBlank()) { "empty comment" }
        }

        override val spokenName get() = "yorum"
        override fun toString() = "WriteComment(<hidden>)"
    }

    data class Torch(val on: Boolean) : DailyAction {
        override val spokenName get() = "fener"
    }

    /**
     * Ringer off ([on]) or back to normal; [vibrate]: it buzzes instead of being fully silent. [guessed]: only
     * "sesi aç" was said and the ringer was off, so the other meaning (music louder) is mentioned at the end.
     */
    data class Silence(val on: Boolean, val vibrate: Boolean = false, val guessed: Boolean = false) : DailyAction {
        override val spokenName get() = "sessiz"
    }

    data class SetVolumeLevel(val percent: Int, val target: SoundTarget = SoundTarget.MEDIA) : DailyAction {
        init {
            require(percent in 0..100) { "invalid percent" }
        }

        override val spokenName get() = "ses"
    }

    data class SetSwitch(val toggle: PhoneToggle, val on: Boolean) : DailyAction {
        override val spokenName get() = toggle.name
    }

    data class CallNumber(val number: String) : DailyAction {
        override val spokenName get() = "numara"
        override fun toString() = "CallNumber(<hidden>)"
    }

    /** The "new contact" form with these fields filled in; the user saves it. */
    data class AddContact(val name: String?, val number: String?) : DailyAction {
        override val spokenName get() = "kişi"
        override fun toString() = "AddContact(<hidden>)"
    }

    /** The "new event" form of the calendar with these fields filled in; the user saves it. [start] null = no time was said. */
    data class AddEvent(val title: String?, val start: java.time.LocalDateTime?, val allDay: Boolean) : DailyAction {
        override val spokenName get() = "randevu"
        override fun toString() = "AddEvent(<hidden>)"
    }

    /** The phone's own call list (no call-log permission). */
    data object ShowCalls : DailyAction {
        override val spokenName get() = "aramalar"
    }

    data class Move(val move: PhoneMove) : DailyAction {
        override val spokenName get() = move.name
    }

    data class OpenCamera(val video: Boolean = false) : DailyAction {
        override val spokenName get() = "kamera"
    }

    /** The gallery; [latest] = the newest picture is asked for; [album] = one of its folders every phone has. */
    data class ShowPhotos(val latest: Boolean, val album: PhotoAlbum? = null) : DailyAction {
        override val spokenName get() = "fotoğraflar"
    }

    data class Search(val place: SearchPlace, val query: String) : DailyAction {
        override val spokenName get() = "arama"
        override fun toString() = "Search($place)"
    }

    /** A song, singer or video: searched in YouTube and the first fitting result is played. */
    data class Play(val query: String, val watch: Boolean = false, /** The page of the channel called so, not a video. */ val channel: Boolean = false) : DailyAction {
        override val spokenName get() = "video"
        override fun toString() = "Play(watch=$watch)"
    }

    /** "Şarkıyı durdur", "sıradakine geç": pressed like the key of a headset, whatever app is playing. */
    data class PressMedia(val key: MediaKey, /** For [MediaKey.FORWARD] and [MediaKey.BACK]. */ val seconds: Int = 10) : DailyAction {
        override val spokenName get() = "oynatma"
    }

    /** "İkinci videoyu aç": one of the videos on the page in front, counted from 0. */
    data class OpenNth(val index: Int, val kind: NthKind = NthKind.VIDEO) : DailyAction {
        override val spokenName get() = "video"
    }

    /** How the video in front plays: [speed] in percent of its own, or a [sharper] or lighter picture. */
    data class SetPlayer(val speed: Int? = null, val sharper: Boolean? = null) : DailyAction {
        override val spokenName get() = "video"
    }

    /** An app is fetched or renewed from the phone's own store; only free ones, nothing is ever bought. */
    data class StoreJob(val deed: StoreDeed, val name: String) : DailyAction {
        init {
            require(name.isNotBlank()) { "no app named" }
        }

        override val spokenName get() = name
        override fun toString() = "StoreJob($deed)"
    }

    /** An app is taken off the phone, with what it kept: always asked first. */
    data class RemoveApp(val app: InstalledApp) : DailyAction {
        override val spokenName get() = app.label
    }

    /** Today's pharmacy on duty in [place] (a district). [remember]: the user has just said that they live there. */
    data class FindPharmacy(val place: String, val remember: Boolean = false) : DailyAction {
        override val spokenName get() = "eczane"
        override fun toString() = "FindPharmacy(remember=$remember)"
    }

    /** Back to the level it had before the last change. */
    data class Restore(val what: Restorable) : DailyAction {
        override val spokenName get() = what.name
    }

    /** One of the phone's own pages; [app] = that app's page. */
    data class OpenPage(val page: PhonePage, val app: InstalledApp? = null) : DailyAction {
        override val spokenName get() = page.name
        override fun toString() = "OpenPage($page)"
    }

    /** Presses a button of the app in front. */
    data class Press(val deed: ScreenDeed) : DailyAction {
        override val spokenName get() = deed.name
    }

    data class OpenThing(val thing: PhoneThing) : DailyAction {
        override val spokenName get() = thing.name
    }

    /** A site in the user's own browser. */
    data class OpenSite(val name: String, val url: String) : DailyAction {
        override val spokenName get() = name
        override fun toString() = "OpenSite"
    }

    /** What stands on the page in front is read aloud; nothing of it leaves the phone. */
    data class ReadScreen(/** The notifications are opened first. */ val notifications: Boolean = false, /** On from where the reading was left. */ val more: Boolean = false) : DailyAction {
        override val spokenName get() = "sayfa"
    }

    /** A question whose answer changes by the day: searched in the browser, and the answer is said. */
    data class LookUp(val question: String) : DailyAction {
        override val spokenName get() = "arama"
        override fun toString() = "LookUp"
    }

    /** The way home. The address is kept on the phone only; [remember]: it was just said. */
    data class GoHome(val address: String, val remember: Boolean = false) : DailyAction {
        override val spokenName get() = "ev"
        override fun toString() = "GoHome(remember=$remember)"
    }

    /** The home address is written down anew, or forgotten (null). */
    data class SetHome(val address: String?) : DailyAction {
        override val spokenName get() = "ev adresi"
        override fun toString() = "SetHome(${if (address == null) "forget" else "new"})"
    }

    /** The user's notes or shopping list, kept by the assistant on the phone. */
    data class Note(val deed: Deed, val shopping: Boolean, val items: List<String> = emptyList()) : DailyAction {
        enum class Deed { ADD, READ, REMOVE, CLEAR, /** The note about one thing: "gözlüğüm nerede". */ FIND }

        override val spokenName get() = if (shopping) "alışveriş listesi" else "not"
        override fun toString() = "Note($deed, shopping=$shopping, items=${items.size})"
    }

    /** [deed] with a saved person; [other] = whose number is passed on. */
    data class WithPerson(
        val deed: PersonDeed,
        val contact: tr.yasliasistan.core.contacts.ContactName,
        val channel: MessageChannel? = null,
        val other: tr.yasliasistan.core.contacts.ContactName? = null,
    ) : DailyAction {
        override val spokenName get() = contact.displayName
        override fun toString() = "WithPerson($deed)"
    }

    /** The phone's "İndirilenler" folder. */
    data object ShowDownloads : DailyAction {
        override val spokenName get() = "indirilenler"
    }

    /** Emergency screen with one large 112 button; never calls by itself. */
    data object Emergency : DailyAction {
        override val spokenName get() = "112"
    }

    /**
     * "Öğret": shown step by step; the user does it (B3). One of: [task] = a job the assistant can do
     * itself, [topic] = a general lesson, [goal] = the user's own words (only a route question can help).
     */
    data class Teach(val task: Action? = null, val topic: TeachTopic? = null, val goal: String? = null) : DailyAction {
        init {
            require(listOfNotNull(task, topic, goal).size == 1) { "one thing to teach" }
        }

        override val spokenName get() = task?.spokenName ?: "öğretme"
        override fun toString() = "Teach(task=$task, topic=$topic, goal=${goal != null})"
    }
}
