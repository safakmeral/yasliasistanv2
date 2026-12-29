package tr.yasliasistan.core.brain

import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.text.TurkishText

/**
 * The phone's settings pages by the names the phone itself gives them, so that a page is opened at once and not
 * looked for in the menus. The names come from the phone: every maker's pages, in the user's language.
 */
object SettingPages {
    /** Pages whose names share words with [text], the nearest first. */
    fun like(text: String, pages: List<InstalledApp>): List<InstalledApp> {
        val said = words(text)
        return pages.mapNotNull { page ->
            val name = words(page.label)
            val hits = name.count { n -> said.any { same(it, n) } }
            if (hits == 0 || hits * 2 < name.size && hits < said.size || hits * 4 < said.size) null else Triple(page, hits.toDouble() / name.size, hits)
        }.sortedWith(compareByDescending<Triple<InstalledApp, Double, Int>> { it.second }.thenByDescending { it.third }).take(MOST).map { it.first }
    }

    /** The page called [name]; null when there is none, or several and none of them exactly. */
    fun named(name: String, pages: List<InstalledApp>): InstalledApp? {
        val key = TurkishText.normalize(name)
        return pages.firstOrNull { TurkishText.normalize(it.label) == key } ?: like(name, pages).singleOrNull()
    }

    /** One of [labels], buttons of the app in front, is what [text] speaks of; the phone itself or its settings are not named. */
    fun shown(text: String, labels: List<String>): Boolean {
        if (TurkishText.tokens(text).any { w -> PHONE.any(w::startsWith) }) return false
        val said = words(text)
        return labels.any { l -> words(l.substringBefore(',')).let { name -> name.isNotEmpty() && name.size <= LONGEST_NAME && name.all { n -> said.any { same(it, n) } } } }
    }

    /** The words that say what [text] is about. */
    internal fun words(text: String) = TurkishText.tokens(text).filter { w -> w.length > 2 && EVERYWHERE.none(w::startsWith) }.toSet()

    /** "boyutunu", "boyutu", "boyut": endings differ, the beginnings do not. */
    private fun same(a: String, b: String): Boolean {
        val short = minOf(a.length, b.length)
        if (short < 4) return TurkishText.isStemWithSuffix(a, b) || TurkishText.isStemWithSuffix(b, a)
        return a.take(minOf(short, STEM)) == b.take(minOf(short, STEM)) && kotlin.math.abs(a.length - b.length) <= ENDING
    }

    private const val MOST = 6
    private const val LONGEST_NAME = 4
    private val PHONE = listOf("telefon", "ayar", "sistem", "yazilim", "android")
    private const val STEM = 5
    private const val ENDING = 5
    private val EVERYWHERE = listOf("ayar", "sayfa", "goster", "telefon", "icin", "uygulama", "bul", "nasil")
}
