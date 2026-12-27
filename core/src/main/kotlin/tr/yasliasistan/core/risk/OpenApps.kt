package tr.yasliasistan.core.risk

/**
 * Everyday apps in which nothing of another person and nothing private is at stake: video, music, clock,
 * calculator, weather (user's decision, 26.12.2026). In them the assistant works without asking about each
 * button. The texts of the video and music apps ([isPublic]) may also be read by the cloud, or it cannot find
 * the wanted video; not those of the clock, whose alarms carry the user's own words ("ilacımı").
 *
 * Still asked everywhere: sending, sharing, publishing, paying, deleting, passwords. Messages, photos,
 * contacts, mail, notes, files and maps are never on this list.
 */
object OpenApps {
    private val PACKAGES = setOf(
        "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.google.android.youtube.tv", "com.spotify.music",
        "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock", "com.coloros.alarmclock", "com.oneplus.deskclock",
        "com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.miui.calculator", "com.coloros.calculator",
        "com.sec.android.daemonapp", "com.sec.android.app.fm", "com.netflix.mediaclient",
        // The phone's own photo picker: choosing hands nothing out, the last "Gönder" is still asked about twice.
        "com.google.android.photopicker", "com.android.photopicker", "com.google.android.providers.media.module", "com.android.providers.media.module",
    )

    /** Apps whose texts are published for everybody (video titles, singers). */
    private val PUBLIC = setOf(
        "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.google.android.youtube.tv", "com.spotify.music", "com.netflix.mediaclient",
        "com.android.vending",
    )

    fun isPublic(packageName: String?): Boolean = packageName in PUBLIC

    fun contains(packageName: String?): Boolean = packageName in PACKAGES

    /** Button words that are harmless in these apps ("Ekle", "Kaydet", "Ara"); all others keep their question. */
    internal fun isHarmless(word: String) = HARMLESS.any(word::startsWith)
    private val HARMLESS = listOf("kaydet", "ekle", "ara", "indir")

    /** "Müslüm Gürses, 3 Mn abone": a number of followers, not the "Abone ol" button. */
    internal fun isFollowerCount(words: List<String>) =
        words.any { it.startsWith("abone") } && words.any { w -> w.any(Char::isDigit) } && words.none { it == "ol" || it == "olun" }
}
