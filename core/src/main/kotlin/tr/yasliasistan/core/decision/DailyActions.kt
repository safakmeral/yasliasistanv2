package tr.yasliasistan.core.decision

/** Phone switches the assistant can bring to a wanted state (B2). */
enum class PhoneToggle { WIFI, BLUETOOTH, DARK_MODE, AIRPLANE, LOCATION, MOBILE_DATA, ROTATION, DO_NOT_DISTURB }

/** Accessibility global actions a user can ask for. */
enum class PhoneMove { HOME, BACK, NOTIFICATIONS, SCREENSHOT }

/** Lessons that need no person, number or query. */
enum class TeachTopic { CALL, MESSAGE, WHATSAPP, WHATSAPP_CALL, WEB_SEARCH, YOUTUBE_SEARCH, MAP_SEARCH }

/** Where a search or a way description is opened. */
enum class SearchPlace { WEB, MAP, ROUTE, YOUTUBE }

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

    data class StartTimer(val seconds: Int) : DailyAction {
        init {
            require(seconds in 1..MAX_SECONDS) { "invalid timer" }
        }

        override val spokenName get() = "zamanlayıcı"

        companion object {
            /** AlarmClock.EXTRA_LENGTH allows 24 hours. */
            const val MAX_SECONDS = 24 * 3600
        }
    }

    data class Torch(val on: Boolean) : DailyAction {
        override val spokenName get() = "fener"
    }

    /** Ringer off ([on]) or back to normal. */
    data class Silence(val on: Boolean) : DailyAction {
        override val spokenName get() = "sessiz"
    }

    data class SetVolumeLevel(val percent: Int) : DailyAction {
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

    /** The gallery; [latest] = the newest picture is asked for. */
    data class ShowPhotos(val latest: Boolean) : DailyAction {
        override val spokenName get() = "fotoğraflar"
    }

    data class Search(val place: SearchPlace, val query: String) : DailyAction {
        override val spokenName get() = "arama"
        override fun toString() = "Search($place)"
    }

    /** A song, singer or video: searched in YouTube and the first fitting result is played. */
    data class Play(val query: String, val watch: Boolean = false) : DailyAction {
        override val spokenName get() = "video"
        override fun toString() = "Play(watch=$watch)"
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
